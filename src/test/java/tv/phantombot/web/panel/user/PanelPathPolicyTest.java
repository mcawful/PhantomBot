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
package tv.phantombot.web.panel.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks {@link PanelPathPolicy}: Bot Setup and OAuth only for a login from botlogin.txt that can manage users, the Song
 * Requests player only with full access to its section, in any letter case and with dots or spaces after the folder name
 *
 * @author mcawful
 */
class PanelPathPolicyTest {

    private static PanelUser databaseUser(PanelPermission player) {
        PanelUser user = mock(PanelUser.class);
        when(user.isConfigUser()).thenReturn(false);
        when(user.canManageUsers()).thenReturn(true);
        when(user.getPermission()).thenReturn(player == null ? Map.of() : Map.of("youtube player", player));
        return user;
    }

    private static PanelUser mainLogin() {
        PanelUser user = mock(PanelUser.class);
        when(user.isConfigUser()).thenReturn(true);
        when(user.canManageUsers()).thenReturn(true);
        when(user.getPermission()).thenReturn(Map.of("youtube player", PanelPermission.READ_WRITE));
        return user;
    }

    private static Stream<Arguments> paths() {
        return Stream.of(
                Arguments.of("/panel/index.html", true, true, true),
                Arguments.of("/setup/index.html", true, false, false),
                Arguments.of("/Setup./index.html", true, false, false),
                Arguments.of("/SETUP/", true, false, false),
                Arguments.of("/oauth/", true, false, false),
                Arguments.of("/OAuth. /index.html", true, false, false),
                Arguments.of("/%6Fauth./", true, false, false),
                Arguments.of("/ytplayer/index.html", true, false, true),
                Arguments.of("/ytplayer", true, false, true),
                Arguments.of("/YTPLAYER./js/playerConfig.js", true, false, true),
                Arguments.of("/ytplayer ./index.html", true, false, true),
                Arguments.of("/%79tplayer./index.html", true, false, true),
                Arguments.of("/ytplayerX/index.html", true, true, true),
                Arguments.of("/panel/setup.html", true, true, true)
        );
    }

    /**
     * Each path is allowed or refused as expected for the main login, a database user without the Song Requests player and
     * one with full access to it
     *
     * @param uri the requested uri
     * @param main whether the main login may open it
     * @param noPlayer whether a database user without the player may open it
     * @param player whether a database user with full access to the player may open it
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("paths")
    void allowsOnlyPermittedPaths(String uri, boolean main, boolean noPlayer, boolean player) {
        assertEquals(main, PanelPathPolicy.isAllowed(mainLogin(), uri), "main login");
        assertEquals(noPlayer, PanelPathPolicy.isAllowed(databaseUser(PanelPermission.READ_ONLY), uri), "no player");
        assertEquals(player, PanelPathPolicy.isAllowed(databaseUser(PanelPermission.READ_WRITE), uri), "player");
    }
}
