/*
 * Copyright (C) 2016-2026 phantombot.github.io/PhantomBot
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package tv.phantombot.integrations.social;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.scheduling.TaskScheduler;

import tv.phantombot.app.StopCoordinator;
import tv.phantombot.app.StopCoordinator.Step;
import tv.phantombot.datastore.DataStore;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.social.SocialActivityEvent;
import tv.phantombot.event.social.SocialRepostersEvent;

/**
 * Checks how {@link SocialPoller} polls a platform: the first poll, a poll after a long pause and a poll after an account change only
 * record where to start; later polls announce at most three items, oldest first; reposts feed the rewards; and failures are counted until
 * a poll works again
 *
 * @author mcawful
 */
class SocialPollerTest {

    private static final SocialPollType MENTIONS = new SocialPollType("mentions", 30, 60, false);
    private static final SocialPollType REPOSTS = new SocialPollType("reposts", 30, 60, true);

    private final Map<String, String> stored = new HashMap<>();
    private final DataStore dataStore = mock(DataStore.class);
    private final EventBus eventBus = mock(EventBus.class);
    private final SocialPlatform platform = mock(SocialPlatform.class);
    private SocialPoller poller;

    @BeforeEach
    void setUp() throws Exception {
        when(this.dataStore.GetBoolean(anyString(), anyString(), anyString())).thenAnswer(i -> "true".equals(this.get(i.getArgument(0), i.getArgument(2))));
        when(this.dataStore.GetLong(anyString(), anyString(), anyString(), anyLong())).thenAnswer(i -> {
            String value = this.get(i.getArgument(0), i.getArgument(2));
            return value == null ? i.getArgument(3) : Long.valueOf(value);
        });
        when(this.dataStore.GetString(anyString(), anyString(), anyString())).thenAnswer(i -> this.get(i.getArgument(0), i.getArgument(2)));
        when(this.dataStore.GetString(anyString(), anyString(), anyString(), anyString())).thenAnswer(i -> {
            String value = this.get(i.getArgument(0), i.getArgument(2));
            return value == null ? i.getArgument(3) : value;
        });
        doAnswer(i -> this.set(i.getArgument(0), i.getArgument(2), Long.toString(i.getArgument(3)))).when(this.dataStore)
                .SetLong(anyString(), anyString(), anyString(), anyLong());
        doAnswer(i -> this.set(i.getArgument(0), i.getArgument(2), i.getArgument(3))).when(this.dataStore)
                .SetString(anyString(), anyString(), anyString(), anyString());

        when(this.platform.getId()).thenReturn("madeup");
        when(this.platform.getDisplayName()).thenReturn("Made Up");
        when(this.platform.getModuleScript()).thenReturn("./handlers/madeupHandler.js");
        when(this.platform.getDiscordModuleScript()).thenReturn("./discord/handlers/madeupHandler.js");
        when(this.platform.isConfigured()).thenReturn(true);
        when(this.platform.getAccountName()).thenReturn("Bot.Made-Up.Test");
        when(this.platform.getPollTypes()).thenReturn(List.of(MENTIONS));
        this.set("modules", "./handlers/madeupHandler.js", "true");
        this.set("madeup", "poll_mentions", "true");

        SocialPlatformRegistry registry = mock(SocialPlatformRegistry.class);
        when(registry.getPlatforms()).thenReturn(List.of(this.platform));
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("socialPlatformRegistry", registry);

        // Not started, so it has no timer of its own; the tests run its polls
        this.poller = new SocialPoller(this.eventBus, this.dataStore, beans.getBeanProvider(SocialPlatformRegistry.class), null, null);
    }

    private String get(String table, String key) {
        return this.stored.get(table + "|" + key);
    }

    private Object set(String table, String key, String value) {
        this.stored.put(table + "|" + key, value);
        return null;
    }

    /**
     * Runs one round of polls, as the poller's timer does
     *
     */
    private void poll() {
        this.poller.run();
    }

    /**
     * Making the poller schedules nothing; {@code start()} polls every 15 seconds and registers the step that stops it
     */
    @Test
    void pollsOnlyOnceStarted() {
        TaskScheduler taskScheduler = mock(TaskScheduler.class);
        StopCoordinator stopCoordinator = mock(StopCoordinator.class);
        SocialPoller poller = new SocialPoller(this.eventBus, this.dataStore, new StaticListableBeanFactory().getBeanProvider(
                SocialPlatformRegistry.class), taskScheduler, stopCoordinator);
        verifyNoInteractions(taskScheduler, stopCoordinator);

        poller.start();

        verify(taskScheduler).scheduleAtFixedRate(any(Runnable.class), any(Instant.class), eq(Duration.ofSeconds(15)));
        verify(stopCoordinator).register(eq(Step.SOCIAL_POLLER), anyString(), anyString(), any(Runnable.class));
    }

    /**
     * Makes the next poll due, as if the last one was the given number of seconds ago
     *
     * @param secondsAgo seconds since the last poll
     */
    private void lastPolled(long secondsAgo) {
        this.set("madeup", "lastpoll_mentions", Long.toString(Instant.now().getEpochSecond() - secondsAgo));
    }

    private static SocialItem item(String id, String author) {
        return new SocialItem("mention", id, "did:" + author, author, author, "text " + id, "https://made-up.test/" + id, "2026-12-10T00:00:00Z");
    }

    /**
     * The events posted to the scripts' event bus, in order
     *
     * @return the item ids
     */
    private List<String> announced() {
        ArgumentCaptor<SocialActivityEvent> events = ArgumentCaptor.forClass(SocialActivityEvent.class);
        verify(this.eventBus, atLeast(0)).post(events.capture());
        List<String> ids = new ArrayList<>();
        events.getAllValues().forEach(e -> ids.add(e.getId()));
        return ids;
    }

    /**
     * The first poll only records the watermark and the account, and announces nothing
     *
     * @throws Exception if the poll can not be run
     */
    @Test
    void firstPollOnlyPrimes() throws Exception {
        when(this.platform.fetch(MENTIONS, null)).thenReturn(new SocialFetchResult(List.of(item("p1", "ann")), "mark1"));

        this.poll();

        assertEquals(List.of(), this.announced());
        assertEquals("mark1", this.get("madeup", "watermark_mentions"));
        assertEquals("bot.made-up.test", this.get("madeup", "watermarkaccount_mentions"));
    }

    /**
     * A due poll announces the three oldest of the newest items, oldest first, and keeps the newest as the last one
     *
     * @throws Exception if the poll can not be run
     */
    @Test
    void announcesAtMostThreeOldestFirst() throws Exception {
        this.set("madeup", "watermark_mentions", "mark1");
        this.set("madeup", "watermarkaccount_mentions", "bot.made-up.test");
        this.lastPolled(120);
        List<SocialItem> newestFirst = List.of(item("p5", "a"), item("p4", "b"), item("p3", "c"), item("p2", "d"), item("p1", "e"));
        when(this.platform.fetch(MENTIONS, "mark1")).thenReturn(new SocialFetchResult(newestFirst, "mark5"));

        this.poll();

        assertEquals(List.of("p3", "p4", "p5"), this.announced());
        assertEquals(item("p5", "a").toJSON(), this.get("madeup", "last_mentions"));
        assertEquals("mark5", this.get("madeup", "watermark_mentions"));
    }

    /**
     * A poll that is not due yet does not ask the platform
     *
     * @throws Exception if the poll can not be run
     */
    @Test
    void waitsForTheDelay() throws Exception {
        this.set("madeup", "watermark_mentions", "mark1");
        this.lastPolled(10);

        this.poll();

        verify(this.platform, never()).fetch(any(), any());
    }

    /**
     * After an account change, or a pause much longer than the delay, the poll records the new watermark without announcing old items
     *
     * @throws Exception if the poll can not be run
     */
    @Test
    void primesAgainAfterAnAccountChangeOrALongPause() throws Exception {
        when(this.platform.fetch(MENTIONS, "mark1")).thenReturn(new SocialFetchResult(List.of(item("p2", "a")), "mark2"));

        this.set("madeup", "watermark_mentions", "mark1");
        this.set("madeup", "watermarkaccount_mentions", "other.made-up.test");
        this.lastPolled(120);
        this.poll();
        assertEquals(List.of(), this.announced());
        assertEquals("bot.made-up.test", this.get("madeup", "watermarkaccount_mentions"));

        this.set("madeup", "watermark_mentions", "mark1");
        this.lastPolled(7200);
        this.poll();
        assertEquals(List.of(), this.announced());
        assertEquals("mark2", this.get("madeup", "watermark_mentions"));
    }

    /**
     * Reposts feed the rewards with each account once, even when nothing is announced
     *
     * @throws Exception if the poll can not be run
     */
    @Test
    void reportsRepostersForRewards() throws Exception {
        when(this.platform.getPollTypes()).thenReturn(List.of(REPOSTS));
        this.set("madeup", "reward_toggle", "true");
        this.set("madeup", "watermark_reposts", "mark1");
        this.set("madeup", "watermarkaccount_reposts", "bot.made-up.test");
        this.set("madeup", "lastpoll_reposts", Long.toString(Instant.now().getEpochSecond() - 120));
        when(this.platform.fetch(REPOSTS, "mark1")).thenReturn(new SocialFetchResult(List.of(item("r3", "ann"), item("r2", "bo"), item("r1", "ann")), "mark3"));

        this.poll();

        verify(this.eventBus, never()).post(any());
        ArgumentCaptor<SocialRepostersEvent> event = ArgumentCaptor.forClass(SocialRepostersEvent.class);
        verify(this.eventBus).postAsync(event.capture());
        assertArrayEquals(new String[] { "did:ann", "did:bo" }, event.getValue().getAccountIds());
        assertArrayEquals(new String[] { "ann", "bo" }, event.getValue().getAccountNames());
    }

    /**
     * Failures in a row are counted, and a poll that works again clears the count; a failed poll keeps the watermark
     *
     * @throws Exception if the poll can not be run
     */
    @Test
    void countsFailuresUntilAPollWorks() throws Exception {
        this.set("madeup", "watermark_mentions", "mark1");
        when(this.platform.fetch(MENTIONS, "mark1")).thenThrow(new IllegalStateException("Made-up outage"))
                .thenThrow(new IllegalStateException("Made-up outage"))
                .thenThrow(new IllegalStateException("Made-up outage"))
                .thenReturn(new SocialFetchResult(List.of(), "mark2"));

        for (int i = 1; i <= 3; i++) {
            this.lastPolled(120);
            this.poll();
            assertEquals(Integer.valueOf(i), this.failures().get("madeup.mentions"));
            assertEquals("mark1", this.get("madeup", "watermark_mentions"));
        }

        this.lastPolled(120);
        this.poll();
        assertNull(this.failures().get("madeup.mentions"));
        assertEquals("mark2", this.get("madeup", "watermark_mentions"));
        verify(this.platform, times(4)).fetch(MENTIONS, "mark1");
    }

    /**
     * A platform that is not set up is not polled, and with both chat and Discord off a poll asks nothing
     *
     * @throws Exception if the poll can not be run
     */
    @Test
    void skipsWhatIsOff() throws Exception {
        when(this.platform.isConfigured()).thenReturn(false);
        this.poll();
        when(this.platform.isConfigured()).thenReturn(true);
        this.set("madeup", "poll_mentions", "false");
        this.poll();

        verify(this.platform, never()).fetch(any(), any());
        assertFalse(this.stored.containsKey("madeup|lastpoll_mentions"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Integer> failures() throws Exception {
        Field field = SocialPoller.class.getDeclaredField("failures");
        field.setAccessible(true);
        return (Map<String, Integer>) field.get(this.poller);
    }
}
