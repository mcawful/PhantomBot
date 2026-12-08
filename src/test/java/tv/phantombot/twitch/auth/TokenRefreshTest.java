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
package tv.phantombot.twitch.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.Instant;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.scheduling.TaskScheduler;

import tv.phantombot.config.CaselessProperties;

/**
 * Checks the refresh of the bot and app tokens with Twitch's answers made up: the timers run every 15 minutes on the Spring scheduler, only
 * once the Client ID and Secret are set, and a token is not asked for again within 15 minutes unless they changed
 *
 * @author mcawful
 */
class TokenRefreshTest {

    private static final String[] KEYS = { "clientid", "clientsecret", "oauth", "refresh", "oauthexpires", "appoauth", "appexpires" };

    private TwitchTokenEndpoint tokenEndpoint;
    private TaskScheduler taskScheduler;
    private TwitchValidate twitchValidate;
    private StaticListableBeanFactory beans;

    @BeforeEach
    void makeMocks() throws IOException {
        Files.createDirectories(Paths.get("config"));
        this.tokenEndpoint = mock(TwitchTokenEndpoint.class);
        this.taskScheduler = mock(TaskScheduler.class);
        this.twitchValidate = mock(TwitchValidate.class);
        this.beans = new StaticListableBeanFactory();
        this.beans.addBean("twitchValidate", this.twitchValidate);
        CaselessProperties.instance().setProperty("clientid", "madeUpId1");
        CaselessProperties.instance().setProperty("clientsecret", "madeUpSecret1");
    }

    @AfterEach
    void removeSettings() {
        for (String key : KEYS) {
            CaselessProperties.instance().remove(key);
        }
    }

    private TwitchAuthorizationCodeFlow authFlow() {
        return new TwitchAuthorizationCodeFlow(CaselessProperties.instance(), this.tokenEndpoint, this.taskScheduler,
                this.beans.getBeanProvider(TwitchValidate.class));
    }

    private TwitchClientCredentialsFlow appFlow() {
        return new TwitchClientCredentialsFlow(CaselessProperties.instance(), this.tokenEndpoint, this.taskScheduler,
                this.beans.getBeanProvider(TwitchValidate.class));
    }

    /**
     * The user token timer starts once, 15 minutes from now, and only with the Client ID and Secret
     */
    @Test
    void userTokenTimerStartsOnce() {
        TwitchAuthorizationCodeFlow flow = this.authFlow();
        flow.start("madeUpId1", " ");
        flow.start(null, "madeUpSecret1");
        verifyNoInteractions(this.taskScheduler);

        Instant before = Instant.now();
        flow.start("madeUpId1", "madeUpSecret1");
        flow.start("madeUpId1", "madeUpSecret1");

        verify(this.taskScheduler, times(1)).scheduleAtFixedRate(any(Runnable.class),
                org.mockito.ArgumentMatchers.<Instant>argThat(at -> !at.isBefore(before.plus(Duration.ofMinutes(15)))), eq(Duration.ofMinutes(15)));
        verifyNoInteractions(this.tokenEndpoint);
    }

    /**
     * A refreshed bot token is stored and given to the validator; another refresh within 15 minutes does not ask Twitch
     */
    @Test
    void botTokenIsRefreshedOnceIn15Minutes() {
        CaselessProperties.instance().setProperty("refresh", "madeUpRefresh0");
        when(this.tokenEndpoint.refreshToken("madeUpId1", "madeUpSecret1", "madeUpRefresh0"))
                .thenReturn(new JSONObject("{\"access_token\":\"madeUpAccess1\",\"refresh_token\":\"madeUpRefresh1\",\"expires_in\":14000}"));
        TwitchAuthorizationCodeFlow flow = this.authFlow();

        assertTrue(flow.refresh(true, false));
        assertEquals("oauth:madeUpAccess1", CaselessProperties.instance().getProperty("oauth"));
        assertEquals("madeUpRefresh1", CaselessProperties.instance().getProperty("refresh"));
        verify(this.twitchValidate).updateChatToken("oauth:madeUpAccess1");

        assertFalse(flow.refresh(true, false));
        verify(this.tokenEndpoint, times(1)).refreshToken(any(), any(), any());
    }

    /**
     * An answer without both tokens changes nothing
     */
    @Test
    void incompleteAnswerChangesNothing() {
        CaselessProperties.instance().setProperty("refresh", "madeUpRefresh0");
        when(this.tokenEndpoint.refreshToken(any(), any(), any())).thenReturn(new JSONObject().put("access_token", "madeUpAccess1"));

        assertFalse(this.authFlow().refresh(true, false));
        assertEquals("madeUpRefresh0", CaselessProperties.instance().getProperty("refresh"));
        verifyNoInteractions(this.twitchValidate);
    }

    /**
     * The app token timer starts once; starting it again asks for a new token at once, as saving a new Client ID and Secret does
     */
    @Test
    void appTokenTimerStartsOnceThenRefreshes() {
        when(this.tokenEndpoint.clientCredentials("madeUpId1", "madeUpSecret1"))
                .thenReturn(new JSONObject("{\"access_token\":\"madeUpApp1\",\"expires_in\":14000}"));
        TwitchClientCredentialsFlow flow = this.appFlow();

        flow.start("madeUpId1", "madeUpSecret1");
        verify(this.taskScheduler, times(1)).scheduleAtFixedRate(any(Runnable.class), any(Instant.class), eq(Duration.ofMinutes(15)));
        verifyNoInteractions(this.tokenEndpoint);

        flow.start("madeUpId1", "madeUpSecret1");
        verify(this.taskScheduler, times(1)).scheduleAtFixedRate(any(Runnable.class), any(Instant.class), eq(Duration.ofMinutes(15)));
        assertEquals("oauth:madeUpApp1", CaselessProperties.instance().getProperty("appoauth"));
        verify(this.twitchValidate).updateAppToken("oauth:madeUpApp1");
    }

    /**
     * Within 15 minutes of a refresh, the app token is not asked for again with the same Client ID and Secret, but is with new ones
     */
    @Test
    void newCredentialsRefreshTheAppTokenAtOnce() {
        when(this.tokenEndpoint.clientCredentials("madeUpId1", "madeUpSecret1"))
                .thenReturn(new JSONObject("{\"access_token\":\"madeUpApp1\",\"expires_in\":14000}"));
        when(this.tokenEndpoint.clientCredentials("madeUpId2", "madeUpSecret2"))
                .thenReturn(new JSONObject("{\"access_token\":\"madeUpApp2\",\"expires_in\":14000}"));
        TwitchClientCredentialsFlow flow = this.appFlow();

        assertTrue(flow.checkAndRefreshToken(true));
        assertFalse(flow.checkAndRefreshToken(true));
        verify(this.tokenEndpoint, times(1)).clientCredentials(any(), any());

        CaselessProperties.instance().setProperty("clientid", "madeUpId2");
        CaselessProperties.instance().setProperty("clientsecret", "madeUpSecret2");
        assertTrue(flow.checkAndRefreshToken(true));
        assertEquals("oauth:madeUpApp2", CaselessProperties.instance().getProperty("appoauth"));
        verify(this.twitchValidate).updateAppToken("oauth:madeUpApp2");
    }
}
