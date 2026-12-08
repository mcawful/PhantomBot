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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tv.phantombot.integration.PanelUsersIT.basic;
import static tv.phantombot.integration.PanelUsersIT.permissions;
import static tv.phantombot.integration.PasskeyClient.action;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import tv.phantombot.integration.PasskeyClient.Answer;
import tv.phantombot.web.passkeys.SimulatedAuthenticator;

/**
 * Checks passkeys of database users and of the main login on a throwaway bot that has a panel password: setup links, sign-in,
 * the panel's passkey actions, turning the password off and on, and what deleting, resetting, renaming and disabling a user do
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PasskeysIT {

    private static final String JSON = "application/json";

    private ThrowawayBot bot;
    private PasskeyClient client;
    private PanelSocket admin;
    private String startConsole;

    @BeforeAll
    void startBot() throws IOException, InterruptedException {
        this.bot = ThrowawayBot.start(Map.of());
        this.startConsole = this.bot.console();
        this.client = new PasskeyClient(this.bot);
        this.admin = PanelSocket.open(this.bot, ThrowawayBot.WEBAUTH);
    }

    @AfterAll
    void stopBot() throws IOException, InterruptedException {
        if (this.admin != null) {
            this.admin.close();
        }
        if (this.bot != null) {
            this.bot.close();
        }
    }

    /**
     * Adds a panel user and returns its temporary password
     *
     * @param name the user name
     * @param enabled whether it is enabled
     * @param canManageUsers whether it can manage users
     * @return the temporary password
     */
    private String addUser(String name, boolean enabled, boolean canManageUsers) throws IOException, InterruptedException {
        JSONObject res = PanelUsersIT.add(this.admin, name, enabled, canManageUsers, permissions("dashboard", PanelUsersIT.READ));
        assertTrue(res.has("success"), res.toString());
        return res.getString("success");
    }

    private JSONObject panelUser(String key, Object value) throws IOException, InterruptedException {
        return (JSONObject) this.admin.query("panelUser", new JSONObject().put(key, value));
    }

    private JSONObject edit(String current, String newName, boolean enabled) throws IOException, InterruptedException {
        return this.panelUser("edit", new JSONObject().put("currentUsername", current).put("newUsername", newName).put("permission", "[]")
                .put("enabled", enabled).put("canManageUsers", false).put("canRestartBot", false));
    }

    private int get(String path, String header, String value) throws IOException, InterruptedException {
        return this.bot.client().send(HttpRequest.newBuilder(this.bot.uri(path)).timeout(Duration.ofSeconds(10)).header(header, value).build(),
                HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private String panelLink(String user) throws IOException, InterruptedException {
        try (PanelSocket panel = this.client.socket("Authorization", basic(ThrowawayBot.PANEL_USER, ThrowawayBot.panelPasswordDigest()))) {
            return action(panel, new JSONObject().put("action", "setupLink").put("username", user)).getString("token");
        }
    }

    /**
     * A bot with a panel password prints no setup link when it starts
     */
    @Test
    void printsNoLinkAtStart() {
        assertNull(PasskeyClient.lastToken(this.startConsole));
    }

    /**
     * The console makes links for database users and the main login, but not for unknown users or the token-only logins
     */
    @Test
    void makesConsoleLinks() throws IOException, InterruptedException {
        assertTrue(this.bot.consoleCommand("paneluser setuplink nobody", "User does not exist!").contains("User does not exist!"));
        assertTrue(this.bot.consoleCommand("paneluser setuplink " + ThrowawayBot.PANEL_USER + "_RO", "Passkeys are not available")
                .contains("Passkeys are not available for this login"));
        String out = this.bot.consoleCommand("paneluser setuplink " + ThrowawayBot.PANEL_USER, "Using this link turns panelpasswordless on");
        assertEquals(40, PasskeyClient.lastToken(out).length());
    }

    /**
     * The setup options refuse wrong requests with the reason; a disabled user's link says so; the user handle depends on the origin
     */
    @Test
    void answersSetupOptions() throws IOException, InterruptedException {
        this.addUser("optuser", false, false);
        String token = this.client.consoleLink("optuser");
        Answer a = this.client.setupOptions(token, this.client.origin());
        assertEquals(400, a.status());
        assertTrue(a.body().getString("error").contains("disabled"), a.body().toString());
        assertEquals("User successfully edited", this.edit("optuser", "optuser", true).getString("success"));

        assertEquals("Wrong content type", this.client.post("setup/options", "text/plain", this.client.origin(),
                new JSONObject().put("token", token).toString(), null).body().getString("error"));
        assertTrue(this.client.setupOptions("not-a-token", this.client.origin()).body().getString("error").contains("expired"));
        a = this.client.setupOptions(token, null);
        assertEquals(400, a.status());
        assertTrue(a.body().getString("error").contains("Origin"));
        assertEquals("Bad request", this.client.post("setup/options", JSON, this.client.origin(), "{bad", null).body().getString("error"));

        a = this.client.setupOptions(token, this.client.origin());
        assertEquals(200, a.status(), a.body().toString());
        assertEquals("optuser", a.body().getJSONObject("user").getString("name"));
        assertFalse(a.body().has("allowCredentials"));
        assertEquals("required", a.body().getJSONObject("authenticatorSelection").getString("residentKey"));
        Answer other = this.client.setupOptions(token, "http://localhost:1");
        assertNotEquals(a.body().getJSONObject("user").getString("id"), other.body().getJSONObject("user").getString("id"));
    }

    /**
     * A link adds the passkey, signs the user in and removes its temporary password; it works once, a newer one replaces it, and a
     * broken or mismatched response does not use it up
     */
    @Test
    void usesSetupLink() throws IOException, InterruptedException, GeneralSecurityException {
        String temp = this.addUser("linkuser", true, false);
        String first = this.client.consoleLink("linkuser");
        String token = this.client.consoleLink("linkuser");
        assertEquals(400, this.client.setupOptions(first, this.client.origin()).status(), "the newer link replaces the older");

        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        assertEquals(400, this.client.post("setup/verify", JSON, this.client.origin(),
                new JSONObject().put("token", token).put("clientDataJSON", "AAAA").toString(), null).status());
        assertEquals(400, this.client.useLink(token, auth, "http://localhost:1", "24").status());
        assertEquals(200, this.client.setupOptions(token, this.client.origin()).status(), "still usable");

        Answer a = this.client.useLink(token, auth);
        assertEquals(200, a.status(), a.body().toString());
        assertEquals("linkuser", a.body().getString("username"));
        assertEquals("pbpanelsession=", a.cookie().substring(0, 15));
        assertTrue(a.cookie().endsWith("; Path=/; HttpOnly; SameSite=Lax; Max-Age=86400"), a.cookie());
        assertEquals(400, this.client.setupOptions(token, this.client.origin()).status(), "used up");

        assertEquals(303, this.get("/panel/", "Authorization", basic("linkuser", ThrowawayBot.sha256(temp))));
        assertEquals(303, this.get("/panel/", "Authorization", basic("linkuser", "!")));
        JSONObject self = (JSONObject) this.admin.query("panelUserRO", new JSONObject().put("get", "linkuser"));
        assertTrue(self.getBoolean("passwordless"));

        assertEquals(200, this.get("/panel/", "Cookie", a.session()));
        assertEquals(303, this.get("/setup/", "Cookie", a.session()), "a panel user's session does not open Bot Setup");
        assertEquals(303, this.get("/oauth/", "Cookie", a.session()));
        assertEquals("linkuser", this.client.session(a.session()).getString("username"));
        try (PanelSocket panel = this.client.socket("Cookie", a.session())) {
            assertEquals(1, PasskeyClient.list(panel).size());
        }
        Answer again = this.client.signIn(auth);
        assertEquals(200, again.status());
        assertNotEquals(a.session(), again.session());
    }

    /**
     * A user who keeps their own password still has it after using a link
     */
    @Test
    void keepsOwnPassword() throws IOException, InterruptedException {
        String temp = this.addUser("keeper", true, false);
        String own = ThrowawayBot.sha256("madeUpOwnPass1");
        try (PanelSocket panel = PanelSocket.open(this.bot, "", Map.of("Authorization", basic("keeper", ThrowawayBot.sha256(temp))))) {
            assertTrue(PanelUsersIT.change(panel, "keeper", ThrowawayBot.sha256(temp), own).has("success"));
        }
        assertEquals(200, this.client.useLink(this.client.consoleLink("keeper"), newAuthenticator()).status());
        assertEquals(200, this.get("/panel/", "Authorization", basic("keeper", own)));
    }

    private static SimulatedAuthenticator newAuthenticator() {
        try {
            return new SimulatedAuthenticator();
        } catch (GeneralSecurityException ex) {
            throw new AssertionError(ex);
        }
    }

    /**
     * Sign-in needs the passkey's origin, JSON, a known passkey and a fresh challenge; one wrong answer is given for every refusal
     */
    @Test
    void refusesBadSignIns() throws IOException, InterruptedException, GeneralSecurityException {
        this.addUser("signer", true, false);
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        assertEquals(200, this.client.useLink(this.client.consoleLink("signer"), auth).status());

        Answer wrongOrigin = this.client.signIn(auth, "http://localhost:1", "24");
        assertEquals(401, wrongOrigin.status());
        assertEquals("{\"error\":\"Passkey sign-in failed\"}", wrongOrigin.body().toString());
        assertEquals(401, this.client.signIn(new SimulatedAuthenticator()).status(), "unknown passkey");
        Answer options = this.client.post("options", null, this.client.origin(), "", null);
        JSONObject credential = auth.get(options.body().getString("challenge"), this.client.origin()).put("remember", "24");
        assertEquals(401, this.client.post("verify", "text/plain", this.client.origin(), credential.toString(), null).status());
        assertEquals(200, this.client.post("verify", JSON, this.client.origin(), credential.toString(), null).status());
        assertEquals(401, this.client.post("verify", JSON, this.client.origin(), credential.toString(), null).status(), "challenge used");
        assertEquals("Passkey sign-in failed", this.client.post("verify", JSON, this.client.origin(), "{bad", null).body().getString("error"));
    }

    /**
     * Of two sign-ins sent at once with the same counter, as a cloned authenticator would send them, only one is accepted
     */
    @Test
    void acceptsACounterOnce() throws IOException, InterruptedException, GeneralSecurityException, ExecutionException {
        this.addUser("counted", true, false);
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        auth.counter = 1;
        assertEquals(200, this.client.useLink(this.client.consoleLink("counted"), auth).status());
        for (int i = 0; i < 20; i++) {
            auth.counter = 10 + i;
            List<CompletableFuture<Integer>> sent = new ArrayList<>();
            for (int k = 0; k < 2; k++) {
                String credential = auth.get(this.client.post("options", null, this.client.origin(), "", null).body().getString("challenge"),
                        this.client.origin()).put("remember", "24").toString();
                sent.add(CompletableFuture.supplyAsync(() -> {
                    try {
                        return this.client.post("verify", JSON, this.client.origin(), credential, null).status();
                    } catch (IOException | InterruptedException ex) {
                        throw new IllegalStateException(ex);
                    }
                }));
            }
            assertEquals(List.of(200, 401), List.of(sent.get(0).get(), sent.get(1).get()).stream().sorted().toList(), "counter " + auth.counter);
        }
    }

    /**
     * How long the session cookie lasts, and signing out, which needs the session's origin
     */
    @Test
    void keepsAndEndsSessions() throws IOException, InterruptedException, GeneralSecurityException {
        this.addUser("sessions", true, false);
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        assertEquals(200, this.client.useLink(this.client.consoleLink("sessions"), auth, this.client.origin(), "tab").status());
        assertFalse(this.client.signIn(auth, this.client.origin(), "tab").cookie().contains("Max-Age"));
        assertTrue(this.client.signIn(auth, this.client.origin(), "forever").cookie().endsWith("Max-Age=2592000"));
        Answer a = this.client.signIn(auth);

        Answer wrong = this.client.post("logout", null, "http://localhost:1", "", a.session());
        assertEquals(204, wrong.status());
        assertNull(wrong.cookie());
        assertTrue(this.client.session(a.session()).getBoolean("authenticated"));
        Answer out = this.client.post("logout", null, this.client.origin(), "", a.session());
        assertEquals(204, out.status());
        assertEquals("pbpanelsession=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0", out.cookie());
        assertFalse(this.client.session(a.session()).getBoolean("authenticated"));
        assertEquals(303, this.get("/panel/", "Cookie", a.session()));
    }

    /**
     * A session signs in the panel socket only from the page it was started on
     */
    @Test
    void pinsSessionOrigin() throws IOException, InterruptedException, GeneralSecurityException {
        this.addUser("pinned", true, false);
        Answer a = this.client.useLink(this.client.consoleLink("pinned"), new SimulatedAuthenticator());
        try (PanelSocket panel = PanelSocket.connect(this.bot, Map.of("Cookie", a.session(), "Origin", "http://localhost:1"))) {
            assertEquals("false", panel.authenticate("").getString("authresult"));
        }
    }

    /**
     * The password is turned off only on a connection signed in with a passkey; that retires the password, the socket token and
     * connections opened with the password, and the last passkey is then kept until a password is set again
     */
    @Test
    void turnsPasswordOffAndOn() throws IOException, InterruptedException, GeneralSecurityException {
        String temp = this.addUser("switcher", true, false);
        String own = ThrowawayBot.sha256("madeUpOwnPass2");
        String basicOwn = basic("switcher", own);
        try (PanelSocket panel = PanelSocket.open(this.bot, "", Map.of("Authorization", basic("switcher", ThrowawayBot.sha256(temp))))) {
            assertTrue(PanelUsersIT.change(panel, "switcher", ThrowawayBot.sha256(temp), own).has("success"));
        }
        Answer a = this.client.useLink(this.client.consoleLink("switcher"), new SimulatedAuthenticator());
        String token = PasskeyClient.remoteLogin(this.bot, "switcher", own).getString("authtoken");

        try (PanelSocket byPassword = this.client.socket("Authorization", basicOwn);
                PanelSocket byToken = this.client.socket(Map.of(), token);
                PanelSocket bySession = this.client.socket("Cookie", a.session())) {
            assertTrue(action(byPassword, "passwordOff").getString("error").contains("Sign in with a passkey"));
            assertTrue(action(byToken, "passwordOff").getString("error").contains("not available"));
            assertTrue(action(bySession, "passwordOff").getString("success").contains("turned off"));

            assertEquals(303, this.get("/panel/", "Authorization", basicOwn));
            assertTrue(PasskeyClient.remoteLogin(this.bot, "switcher", own).has("errors"));
            assertTrue(action(byPassword, "list").getString("error").contains("not available"), "opened with the old password");
            try (PanelSocket stale = PanelSocket.connect(this.bot, Map.of("Origin", this.client.origin()))) {
                assertEquals("false", stale.authenticate(token).getString("authresult"), "the socket token is retired");
            }
        }

        try (PanelSocket bySession = this.client.socket("Cookie", a.session())) {
            List<String> ids = PasskeyClient.list(bySession);
            assertTrue(action(bySession, new JSONObject().put("action", "delete").put("id", ids.get(0))).getString("error")
                    .contains("passkeys only. Set a password"));
            assertTrue(action(bySession, new JSONObject().put("action", "setPassword").put("password", "short")).has("error"));
            String newDigest = ThrowawayBot.sha256("madeUpNewPass3");
            assertEquals("Password set", action(bySession, new JSONObject().put("action", "setPassword").put("password", newDigest))
                    .getString("success"));
            assertEquals(200, this.get("/panel/", "Authorization", basic("switcher", newDigest)));
        }
        try (PanelSocket bySession = this.client.socket("Cookie", a.session())) {
            assertTrue(action(bySession, new JSONObject().put("action", "setPassword").put("password", ThrowawayBot.sha256("x"))).has("error"),
                    "a password exists");
            List<String> ids = PasskeyClient.list(bySession);
            assertTrue(action(bySession, new JSONObject().put("action", "delete").put("id", ids.get(0))).has("success"));
            assertEquals("false", bySession.authenticate("").getString("authresult"), "the connection signed in with it is signed out");
        }
        assertFalse(this.client.session(a.session()).getBoolean("authenticated"), "deleting the passkey ends its session");
    }

    /**
     * The panel's link action is for users who manage users, on a connection signed in by its handshake, for database users only
     */
    @Test
    void makesPanelLinks() throws IOException, InterruptedException {
        this.addUser("target", true, false);
        assertEquals(40, this.panelLink("target").length());
        try (PanelSocket panel = this.client.socket("Authorization", basic(ThrowawayBot.PANEL_USER, ThrowawayBot.panelPasswordDigest()))) {
            assertTrue(action(panel, new JSONObject().put("action", "setupLink").put("username", ThrowawayBot.PANEL_USER)).has("error"));
            assertEquals("User does not exist!", action(panel, new JSONObject().put("action", "setupLink").put("username", "nobody"))
                    .getString("error"));
        }
        try (PanelSocket panel = this.client.socket(Map.of(), ThrowawayBot.WEBAUTH)) {
            assertTrue(action(panel, new JSONObject().put("action", "setupLink").put("username", "target")).getString("error")
                    .contains("not available"));
        }
        String plain = this.addUser("plain", true, false);
        try (PanelSocket panel = this.client.socket("Authorization", basic("plain", ThrowawayBot.sha256(plain)))) {
            assertEquals("You are not allowed to manage other panel users!",
                    action(panel, new JSONObject().put("action", "setupLink").put("username", "target")).getString("error"));
        }
    }

    /**
     * The main login of a bot with a password registers a passkey from the panel; its session opens Bot Setup and OAuth
     */
    @Test
    void mainLoginRegistersPasskey() throws IOException, InterruptedException, GeneralSecurityException {
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        try (PanelSocket panel = this.client.socket("Authorization", basic(ThrowawayBot.PANEL_USER, ThrowawayBot.panelPasswordDigest()))) {
            assertEquals("Passkey added", this.client.register(panel, auth).getString("success"));
            assertTrue(this.client.register(panel, auth).getString("error").contains("already registered"));
        }
        try (PanelSocket panel = this.client.socket(Map.of(), ThrowawayBot.WEBAUTH)) {
            assertTrue(action(panel, "options").getString("error").contains("not available"), "a token connection can not register");
        }
        Answer a = this.client.signIn(auth);
        assertEquals(200, a.status());
        assertEquals(200, this.get("/setup/", "Cookie", a.session()));
        assertEquals(200, this.get("/oauth/", "Cookie", a.session()));
        assertEquals(200, this.get("/panel/", "Authorization", basic(ThrowawayBot.PANEL_USER, ThrowawayBot.panelPasswordDigest())),
                "the password still works");
    }

    /**
     * Resetting, renaming, disabling and deleting a user end its sessions and remove its links; resetting and deleting also remove its
     * passkeys
     */
    @Test
    void cleansUpWithUser() throws IOException, InterruptedException, GeneralSecurityException {
        this.addUser("cleaned", true, false);
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        Answer a = this.client.useLink(this.client.consoleLink("cleaned"), auth);
        String link = this.client.consoleLink("cleaned");
        JSONObject reset = this.panelUser("resetPassword", "cleaned");
        assertEquals(400, this.client.setupOptions(link, this.client.origin()).status());
        assertFalse(this.client.session(a.session()).getBoolean("authenticated"));
        assertEquals(401, this.client.signIn(auth).status(), "the reset removed the passkey");
        assertEquals(200, this.get("/panel/", "Authorization", basic("cleaned", ThrowawayBot.sha256(reset.getString("success")))));

        a = this.client.useLink(this.client.consoleLink("cleaned"), auth);
        link = this.client.consoleLink("cleaned");
        assertEquals("User successfully edited", this.edit("cleaned", "cleaned2", true).getString("success"));
        assertEquals(400, this.client.setupOptions(link, this.client.origin()).status());
        assertFalse(this.client.session(a.session()).getBoolean("authenticated"));
        Answer renamed = this.client.signIn(auth);
        assertEquals("cleaned2", renamed.body().getString("username"), "the passkey moved with the user");

        assertEquals("User successfully edited", this.edit("cleaned2", "cleaned2", false).getString("success"));
        assertFalse(this.client.session(renamed.session()).getBoolean("authenticated"));
        assertEquals(401, this.client.signIn(auth).status());
        assertEquals("User successfully edited", this.edit("cleaned2", "cleaned2", true).getString("success"));

        Answer last = this.client.signIn(auth);
        link = this.client.consoleLink("cleaned2");
        assertEquals("User successfully deleted", this.panelUser("delete", "cleaned2").getString("success"));
        assertEquals(400, this.client.setupOptions(link, this.client.origin()).status());
        assertFalse(this.client.session(last.session()).getBoolean("authenticated"));
        assertEquals(401, this.client.signIn(auth).status());

        this.addUser("cleaned2", true, false);
        assertEquals(401, this.client.signIn(auth).status(), "a new user with the name has no passkey");
        assertNotNull(reset);
    }
}
