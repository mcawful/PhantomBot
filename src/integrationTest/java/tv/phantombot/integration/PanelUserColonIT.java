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
package tv.phantombot.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * Checks that a bot whose panel username has a colon starts, and saves the name without it
 *
 * @author mcawful
 */
class PanelUserColonIT {

    /**
     * The bot starts and warns, {@code botlogin.txt} then has the name without the colon, and the panel signs that name in
     *
     * @throws IOException if the bot does not start or stop
     * @throws InterruptedException if interrupted
     */
    @Test
    void startsAndRemovesTheColon() throws IOException, InterruptedException {
        try (ThrowawayBot bot = ThrowawayBot.start(Map.of("paneluser", "ad:min"))) {
            assertTrue(bot.console().contains("Found a colon in panel username..."), bot.consoleTail());
            assertFalse(bot.console().contains("Exception"), bot.consoleTail());
            String login = Files.readString(bot.folder().resolve("config").resolve("botlogin.txt"), StandardCharsets.UTF_8);
            assertTrue(login.contains("paneluser=admin"), login.replaceAll("(?m)^(?!paneluser).*$", ""));

            String basic = PanelUsersIT.basic("admin", ThrowawayBot.sha256(ThrowawayBot.PANEL_PASSWORD));
            HttpResponse<Void> panel = bot.client().send(HttpRequest.newBuilder(bot.uri("/panel/")).timeout(Duration.ofSeconds(10))
                    .header("Authorization", basic).build(), HttpResponse.BodyHandlers.discarding());
            assertEquals(200, panel.statusCode());
            assertEquals(0, bot.stop(), "Exit status");
        }
    }
}
