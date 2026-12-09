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
package tv.phantombot.twitch.tmi;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import reactor.core.publisher.Mono;
import tv.phantombot.twitch.cache.Viewer;
import tv.phantombot.twitch.cache.ViewerCache;
import tv.phantombot.twitch.helix.Helix;

/**
 * Checks that {@link TMISlashCommands} as a bean runs the commands on the services it is given
 *
 * @author mcawful
 */
class TMISlashCommandsTest {

    private final Helix helix = mock(Helix.class);
    private final ViewerCache viewerCache = mock(ViewerCache.class);
    private final TwitchSession session = mock(TwitchSession.class);
    private TMISlashCommands commands;

    @BeforeEach
    void createCommands() {
        ChatConnectionService chat = mock(ChatConnectionService.class);
        when(chat.getSession()).thenReturn(this.session);
        Viewer broadcaster = viewer("1001");
        Viewer target = viewer("2002");
        when(this.viewerCache.broadcaster()).thenReturn(broadcaster);
        when(this.viewerCache.getByLogin("someone")).thenReturn(target);
        when(this.helix.banUserAsync(anyString(), anyString(), any(), anyInt())).thenReturn(Mono.just(new JSONObject("{\"_http\":200}")));
        this.commands = new TMISlashCommands(Providers.of(chat), Providers.of(this.helix), Providers.of(this.viewerCache));
    }

    @Test
    void aMessageThatIsNoCommandIsLeftForChat() {
        assertFalse(this.commands.checkAndProcessCommands("channel", "/notacommand hello"));
        assertFalse(this.commands.checkAndProcessCommands("channel", "hello"));
        verifyNoInteractions(this.helix, this.session);
    }

    @Test
    void modsRunsTheSessionsModerationCheck() {
        assertTrue(this.commands.checkAndProcessCommands("channel", "/mods"));
        verify(this.session).getModerationStatus();
    }

    @Test
    void timeoutBansForTheGivenTimeThroughHelix() {
        assertTrue(this.commands.checkAndProcessCommands("channel", "/timeout someone 30 spam"));
        verify(this.helix).banUserAsync("1001", "2002", "spam", 30);
    }

    @Test
    void timeoutWithoutATimeUsesTenMinutes() {
        assertTrue(this.commands.checkAndProcessCommands("channel", ".timeout someone"));
        verify(this.helix).banUserAsync(eq("1001"), eq("2002"), isNull(), eq(600));
    }

    @Test
    void timeoutOfAnUnknownUserCallsNothing() {
        assertTrue(this.commands.checkAndProcessCommands("channel", "/timeout nobody 30"));
        verify(this.helix, never()).banUserAsync(anyString(), anyString(), any(), anyInt());
    }

    private static Viewer viewer(String id) {
        Viewer viewer = mock(Viewer.class);
        when(viewer.id()).thenReturn(id);
        return viewer;
    }
}
