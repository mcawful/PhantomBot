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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tv.phantombot.integration.PanelUsersIT.basic;
import static tv.phantombot.integration.PasskeyClient.action;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import tv.phantombot.integration.PasskeyClient.Answer;
import tv.phantombot.web.passkeys.SimulatedAuthenticator;

/**
 * Checks a new throwaway bot without a panel password: it makes one and prints a setup link, and using the link turns
 * {@code panelpasswordless} on, removes the password and replaces {@code webauth} at once
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PanelSwitchIT {

    private static final Pattern PASSWORD = Pattern.compile("The panel password has been set to: (\\S+)");

    private ThrowawayBot bot;

    @BeforeAll
    void startBot() throws IOException, InterruptedException {
        this.bot = ThrowawayBot.start(Map.of("panelpassword", ""));
    }

    @AfterAll
    void stopBot() throws IOException, InterruptedException {
        if (this.bot != null) {
            this.bot.close();
        }
    }

    private int get(String path, String header, String value) throws IOException, InterruptedException {
        return this.bot.client().send(HttpRequest.newBuilder(this.bot.uri(path)).timeout(Duration.ofSeconds(10)).header(header, value).build(),
                HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private String botlogin() throws IOException {
        return Files.readString(this.bot.folder().resolve("config").resolve("botlogin.txt"), StandardCharsets.UTF_8);
    }

    /**
     * The printed link switches the main login to passkeys only: the password and the old {@code webauth} stop working at once,
     * also on connections opened before, and botlogin.txt is saved
     */
    @Test
    void switchesWithNewBotLink() throws Exception {
        String console = this.bot.console();
        Matcher m = PASSWORD.matcher(console);
        assertTrue(m.find(), "a password was made");
        String digest = ThrowawayBot.sha256(m.group(1));
        assertTrue(console.contains("Or open this link within 24 hours to add a passkey instead"));
        String token = PasskeyClient.lastToken(console);
        assertNotNull(token);

        String basic = basic(ThrowawayBot.PANEL_USER, digest);
        assertEquals(200, this.get("/panel/", "Authorization", basic));
        PasskeyClient client = new PasskeyClient(this.bot);
        SimulatedAuthenticator auth = new SimulatedAuthenticator();

        try (PanelSocket byPassword = client.socket("Authorization", basic)) {
            Answer a = client.useLink(token, auth);
            assertEquals(200, a.status(), a.body().toString());

            String file = this.botlogin();
            assertTrue(file.contains("panelpasswordless=true"), file.replaceAll("=.*", "=..."));
            assertFalse(file.contains("panelpassword="));
            Matcher webauth = Pattern.compile("(?m)^webauth=(\\S+)$").matcher(file);
            assertTrue(webauth.find());
            assertNotEquals(ThrowawayBot.WEBAUTH, webauth.group(1));

            assertEquals(303, this.get("/panel/", "Authorization", basic));
            assertEquals(303, this.get("/panel/", "Authorization", basic(ThrowawayBot.PANEL_USER + "_RO", digest)));
            assertTrue(action(byPassword, "list").getString("error").contains("not available"), "opened with the old password");
            try (PanelSocket old = PanelSocket.connect(this.bot, Map.of())) {
                assertEquals("false", old.authenticate(ThrowawayBot.WEBAUTH).getString("authresult"), "the old webauth");
            }
            PanelSocket.open(this.bot, webauth.group(1)).close();

            try (PanelSocket bySession = client.socket("Cookie", a.session())) {
                assertEquals(1, PasskeyClient.list(bySession).size());
            }
            assertEquals(200, this.get("/setup/", "Cookie", a.session()));
            assertEquals(200, client.signIn(auth).status());
            assertEquals(token, PasskeyClient.lastToken(this.bot.console()), "no new link once a passkey exists");
        }
    }
}
