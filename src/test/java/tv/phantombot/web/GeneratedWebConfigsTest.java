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
package tv.phantombot.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.web.security.CredentialsService;

/**
 * Checks the text of the script files that tell the Song Requests player, the playlist page and the alerts pages the port, the channel
 * and their token
 *
 * @author mcawful
 */
class GeneratedWebConfigsTest {

    private static final String[] FILES = { "web/ytplayer/js/playerConfig.js", "web/playlist/js/playerConfig.js", "web/common/js/wsConfig.js" };
    private static final CredentialsService.Snapshot TOKENS = new CredentialsService.Snapshot("madeUpRw1", "madeUpRo1", "madeUpYt1",
            "madeUpYtRo1", "admin", "digest", null);

    @AfterEach
    void removeSettings() throws IOException {
        CaselessProperties.instance().remove("baseport");
        CaselessProperties.instance().remove("usehttps");
        for (String file : FILES) {
            Files.deleteIfExists(Paths.get(file));
        }
    }

    /**
     * Writes the files
     *
     * @param channel the channel name
     */
    private static void write(String channel) {
        BotIdentity botIdentity = mock(BotIdentity.class);
        when(botIdentity.getChannelName()).thenReturn(channel);
        new GeneratedWebConfigs(botIdentity, CaselessProperties.instance()).write(TOKENS);
    }

    private static String read(String file) throws IOException {
        return new String(Files.readAllBytes(Path.of(file)), StandardCharsets.UTF_8);
    }

    /**
     * Each file names the port, the channel, its token and the scheme, with Windows line ends
     */
    @Test
    void filesHoldThePortChannelAndToken() throws IOException {
        CaselessProperties.instance().setProperty("baseport", "25123");
        CaselessProperties.instance().setProperty("usehttps", "false");
        write("madeupchannel");

        assertEquals(WebConfigTexts.player(25123, "madeupchannel", "madeUpYt1", "http://"), read(FILES[0]));
        assertEquals(WebConfigTexts.playlist(25123, "madeupchannel", "madeUpYtRo1", "http://"), read(FILES[1]));
        assertEquals(WebConfigTexts.wsConfig(25123, "madeupchannel", "madeUpRo1", "http://"), read(FILES[2]));
    }

    /**
     * Without the settings the files name port 25000 and HTTPS
     */
    @Test
    void defaultsArePort25000AndHttps() throws IOException {
        write("other");

        assertEquals(WebConfigTexts.player(25000, "other", "madeUpYt1", "https://"), read(FILES[0]));
        assertEquals(WebConfigTexts.playlist(25000, "other", "madeUpYtRo1", "https://"), read(FILES[1]));
        assertEquals(WebConfigTexts.wsConfig(25000, "other", "madeUpRo1", "https://"), read(FILES[2]));
    }
}
