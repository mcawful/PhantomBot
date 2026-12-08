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
package tv.phantombot.web.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks which files the open pages may serve: those under the open folders, but none of the panel, the Song Requests player, Bot Setup
 * or OAuth, in any letter case, after dot segments and with dots or spaces after a folder name, except the login page and what it
 * loads
 *
 * @author mcawful
 */
class StaticFilesTest {

    @TempDir
    static Path root;

    private static Stream<Arguments> files() {
        return Stream.of(
                Arguments.of("web/index.html", true),
                Arguments.of("web/common/js/wsConfig.js", true),
                Arguments.of("web/playlist/js/playerConfig.js", true),
                Arguments.of("addons/ignorebots.txt", true),
                Arguments.of("config/audio-hooks/airhorn.mp3", true),
                Arguments.of("config/gif-alerts/a.gif", true),
                Arguments.of("config/clips/a.mp4", true),
                Arguments.of("config/emotes/a.png", true),
                Arguments.of("web/panel/login/index.html", true),
                Arguments.of("web/panel/vendors/PACE/pace.min.js", true),
                Arguments.of("web/panel/css/style.css", true),
                Arguments.of("web/PANEL/LOGIN/index.html", true),
                Arguments.of("web/panel/index.html", false),
                Arguments.of("web/panel/loginX/index.html", false),
                Arguments.of("web/Panel/index.html", false),
                Arguments.of("web/ytplayer/js/playerConfig.js", false),
                Arguments.of("web/YTPLAYER/js/playerConfig.js", false),
                Arguments.of("web/setup/index.html", false),
                Arguments.of("web/SETUP/index.html", false),
                Arguments.of("web/oauth/index.html", false),
                Arguments.of("web/OAuth/scopes.json", false),
                Arguments.of("web/Setup./index.html", false),
                Arguments.of("web/oauth../index.html", false),
                Arguments.of("web/Panel./js/utils/helpers.js", false),
                Arguments.of("web/YTPLAYER./index.html", false),
                Arguments.of("web/common./js/wsConfig.js", false),
                Arguments.of("web/setup /index.html", false),
                Arguments.of("web/panel/login/index.html.", false),
                Arguments.of("web/panel/login/../index.html", false),
                Arguments.of("web/common/../../config/botlogin.txt", false),
                Arguments.of("config/botlogin.txt", false),
                Arguments.of("logs/core/a.txt", false),
                Arguments.of("PhantomBot.jar", false)
        );
    }

    /**
     * Each file is served or refused as expected
     *
     * @param file the file, under the bot's folder
     * @param open whether the open pages may serve it
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("files")
    void servesOnlyOpenFiles(String file, boolean open) {
        Path p;

        try {
            p = root.resolve(file);
        } catch (InvalidPathException ex) {
            // Windows can not even make a path with a name ending in a space, so such a file is never reached
            assertEquals(false, open, file);
            return;
        }

        assertEquals(open, StaticFiles.isOpenFile(root, p), file);
    }
}
