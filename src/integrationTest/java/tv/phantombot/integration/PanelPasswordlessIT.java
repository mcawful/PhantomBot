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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tv.phantombot.integration.PanelUsersIT.basic;
import static tv.phantombot.integration.PasskeyClient.action;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import tv.phantombot.integration.PasskeyClient.Answer;
import tv.phantombot.web.passkeys.SimulatedAuthenticator;

/**
 * Checks a throwaway bot started with {@code panelpasswordless}: the logins from botlogin.txt take no password anywhere, a setup
 * link is printed at start, and the main login keeps its last passkey
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PanelPasswordlessIT {

    private static final List<String> LOGINS = List.of(ThrowawayBot.PANEL_USER, ThrowawayBot.PANEL_USER + "_RO",
            ThrowawayBot.PANEL_USER + "_YT", ThrowawayBot.PANEL_USER + "_YT_RO");

    private ThrowawayBot bot;
    private PasskeyClient client;

    @BeforeAll
    void startBot() throws IOException, InterruptedException {
        this.bot = ThrowawayBot.start(Map.of("panelpasswordless", "true"));
        this.client = new PasskeyClient(this.bot);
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

    /**
     * The four logins take neither panelpassword nor the passwordless marker on the pages, the cookie, the panel socket handshake
     * and the remote login
     */
    @Test
    void refusesPasswords() throws IOException, InterruptedException {
        for (String login : LOGINS) {
            for (String password : List.of(ThrowawayBot.panelPasswordDigest(), "!", "")) {
                String auth = basic(login, password);
                assertEquals(303, this.get("/panel/", "Authorization", auth), login + ":" + password);
                assertEquals(303, this.get("/panel/", "Cookie", "panellogin=" + auth.substring(6)), login);
                assertEquals(303, this.get("/setup/", "Authorization", auth), login);
                assertEquals(303, this.get("/oauth/", "Authorization", auth), login);
                assertTrue(PasskeyClient.remoteLogin(this.bot, login, password).has("errors"), login);
                try (PanelSocket panel = PanelSocket.connect(this.bot, Map.of("Authorization", auth))) {
                    assertEquals("false", panel.authenticate("").getString("authresult"), login);
                }
            }
        }
    }

    /**
     * The tokens from botlogin.txt still work
     */
    @Test
    void keepsTokens() throws IOException, InterruptedException {
        PanelSocket.open(this.bot, ThrowawayBot.WEBAUTH).close();
    }

    /**
     * The link printed at start adds the main login's passkey, whose session opens the panel, Bot Setup and OAuth; the main login
     * then keeps its last passkey and can not turn a password off
     */
    @Test
    void usesStartupLink() throws IOException, InterruptedException, GeneralSecurityException {
        assertTrue(this.bot.console().contains("signs in with passkeys only (panelpasswordless) and has no passkey yet"));
        String token = PasskeyClient.lastToken(this.bot.console());
        assertNotNull(token);
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        Answer a = this.client.useLink(token, auth);
        assertEquals(200, a.status(), a.body().toString());
        assertEquals(ThrowawayBot.PANEL_USER, a.body().getString("username"));
        assertEquals(200, this.get("/panel/", "Cookie", a.session()));
        assertEquals(200, this.get("/setup/", "Cookie", a.session()));
        assertEquals(200, this.get("/oauth/", "Cookie", a.session()));

        try (PanelSocket panel = this.client.socket("Cookie", a.session())) {
            JSONObject self = (JSONObject) panel.query("panelUserRO", new JSONObject().put("get", ThrowawayBot.PANEL_USER));
            assertTrue(self.getBoolean("passwordless"));
            List<String> ids = PasskeyClient.list(panel);
            assertEquals(1, ids.size());
            assertTrue(action(panel, new JSONObject().put("action", "delete").put("id", ids.get(0))).getString("error")
                    .contains("Turn off panelpasswordless"));
            assertTrue(action(panel, "passwordOff").has("error"));
        }
        assertEquals(200, this.client.signIn(auth).status());
        assertFalse(this.bot.console().contains("panelpassword="), "no password printed");
    }
}
