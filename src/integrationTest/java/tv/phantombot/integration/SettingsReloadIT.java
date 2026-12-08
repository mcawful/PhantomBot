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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;

/**
 * Checks on a throwaway bot which settings saved on Bot Setup apply at once and which wait for a restart, and that a {@code PHANTOMBOT_}
 * environment variable fills a setting missing from {@code botlogin.txt}
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SettingsReloadIT {

    private static final String SETUP_LOGIN = "/panel/login/?message=A+login+for+the+Setup+page+is+available+in+the+console&kickback=%2Fsetup%2F";

    private ThrowawayBot bot;
    private final String basic = PanelUsersIT.basic(ThrowawayBot.PANEL_USER, ThrowawayBot.panelPasswordDigest());

    @BeforeAll
    void startBot() throws IOException, InterruptedException {
        this.bot = ThrowawayBot.start(Map.of());
    }

    @AfterAll
    void stopBot() throws IOException, InterruptedException {
        if (this.bot != null) {
            this.bot.close();
        }
    }

    /**
     * Sends a GET request signed in with the panel login
     *
     * @param bot the bot
     * @param uri the address
     * @return the response
     */
    private HttpResponse<String> get(ThrowawayBot bot, URI uri) throws IOException, InterruptedException {
        return bot.client().send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).header("Authorization", this.basic).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Saves settings on the Bot Setup page, signed in with the panel login
     *
     * @param settings the settings
     */
    private void save(Map<String, String> settings) throws IOException, InterruptedException {
        HttpRequest saving = HttpRequest.newBuilder(this.bot.uri("/setup/currentProperties.json")).timeout(Duration.ofSeconds(10))
                .header("Authorization", this.basic).header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(new JSONObject(settings).toString(), StandardCharsets.UTF_8)).build();
        HttpResponse<String> response = this.bot.client().send(saving, HttpResponse.BodyHandlers.ofString());
        assertEquals(204, response.statusCode(), "Saving " + settings.keySet() + ": " + response.body());
    }

    /**
     * Returns a value shown on the Bot Setup page
     *
     * @param key the setting
     * @return the value
     */
    private String shown(String key) throws IOException, InterruptedException {
        HttpResponse<String> response = this.get(this.bot, this.bot.uri("/setup/currentProperties.json"));
        assertEquals(200, response.statusCode());
        return new JSONObject(response.body()).getJSONObject("currentProperties").optString(key, null);
    }

    /**
     * Turning on {@code debugon} is saved, but prints no debug line until a restart
     */
    @Test
    @Order(1)
    void debugonWaitsForARestart() throws IOException, InterruptedException {
        int start = this.bot.console().length();
        this.save(Map.of("debugon", "true"));
        this.save(Map.of("logtimezone", "Etc/UTC"));
        assertEquals("true", this.shown("debugon"));
        String after = this.bot.console().substring(start);
        assertFalse(after.contains("[DEBUG]"), after);
        assertFalse(after.contains("Debug Mode Enabled"), after);
    }

    /**
     * The new setup indicator is not a setting, so it is not saved or shown on Bot Setup
     */
    @Test
    @Order(2)
    void newSetupIsNotASetting() throws IOException, InterruptedException {
        assertNull(this.shown("newsetup"));
    }

    /**
     * A new {@code baseport} is saved, while the web server stays on its port until a restart, and a setup link printed in the meantime
     * names the port in use
     */
    @Test
    @Order(3)
    void baseportWaitsForARestart() throws IOException, InterruptedException {
        int other;
        try (ServerSocket socket = new ServerSocket(0)) {
            other = socket.getLocalPort();
        }
        this.save(Map.of("baseport", Integer.toString(other)));
        assertEquals(Integer.toString(other), this.shown("baseport"));
        assertEquals(200, this.get(this.bot, this.bot.uri("/presence")).statusCode());
        assertThrows(IOException.class, () -> this.get(this.bot, URI.create("http://127.0.0.1:" + other + "/presence")));

        String printed = this.bot.consoleCommand("paneluser setuplink " + ThrowawayBot.PANEL_USER, "If the panel is opened on another address");
        assertTrue(printed.contains("http://localhost:" + this.bot.port() + "/panel/login/#setup="), printed);
    }

    /**
     * Turning off {@code allowpanelusertosetup} refuses the panel login on Bot Setup at once
     */
    @Test
    @Order(4)
    void allowpanelusertosetupAppliesAtOnce() throws IOException, InterruptedException {
        assertEquals(200, this.get(this.bot, this.bot.uri("/setup/")).statusCode());
        this.save(Map.of("allowpanelusertosetup", "false"));
        HttpResponse<String> refused = this.get(this.bot, this.bot.uri("/setup/"));
        assertEquals(303, refused.statusCode());
        assertEquals(SETUP_LOGIN, refused.headers().firstValue("Location").orElse(null));
    }

    /**
     * A {@code PHANTOMBOT_} variable fills a setting that {@code botlogin.txt} does not have
     */
    @Test
    @Order(5)
    void environmentFillsAMissingSetting() throws IOException, InterruptedException {
        try (ThrowawayBot other = ThrowawayBot.start(Map.of(), Map.of("PHANTOMBOT_ALLOWPANELUSERTOSETUP", "false"))) {
            HttpResponse<String> refused = this.get(other, other.uri("/setup/"));
            assertEquals(303, refused.statusCode());
            assertEquals(200, this.get(other, other.uri("/panel/")).statusCode());
        }
    }
}
