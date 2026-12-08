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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

/**
 * Checks panel users stored in the database on a throwaway bot: signing in on the pages, the panel socket and the remote
 * login, the path rule, and the replies to adding, editing, resetting and deleting users
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PanelUsersIT {

    static final String FULL = "Full Access";
    static final String READ = "Read Only";
    private static final String CAN_NOT_MANAGE = "You are not allowed to manage other panel users!";

    private ThrowawayBot bot;
    private PanelSocket admin;

    @BeforeAll
    void startBot() throws IOException, InterruptedException {
        this.bot = ThrowawayBot.start(Map.of());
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
     * Returns the {@code Authorization} value for a user name and password digest
     *
     * @param user the user name
     * @param digest the SHA-256 digest of the password, as the login page sends it
     * @return the header value
     */
    static String basic(String user, String digest) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + digest).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Builds the permissions value of an add or edit request
     *
     * @param pairs section, permission, section, permission...
     * @return the JSON array, as text
     */
    static String permissions(String... pairs) {
        JSONArray array = new JSONArray();
        for (int i = 0; i < pairs.length; i += 2) {
            array.put(new JSONObject().put("section", pairs[i]).put("permission", pairs[i + 1]));
        }
        return array.toString();
    }

    /**
     * Adds a panel user through the panel socket
     *
     * @param panel a connection that can manage users
     * @param name the user name
     * @param enabled whether the user is enabled
     * @param canManageUsers whether the user can manage users
     * @param permissions the permissions, from {@link #permissions(String...)}
     * @return the reply's {@code results}
     */
    static JSONObject add(PanelSocket panel, String name, boolean enabled, boolean canManageUsers, String permissions)
            throws IOException, InterruptedException {
        return (JSONObject) panel.query("panelUser", new JSONObject().put("add", new JSONObject().put("username", name)
                .put("permission", permissions).put("enabled", enabled).put("canManageUsers", canManageUsers).put("canRestartBot", false)));
    }

    /**
     * Adds an enabled panel user and returns its password digest
     *
     * @param name the user name
     * @param permissions the permissions
     * @return the SHA-256 digest of the temporary password
     */
    private String addUser(String name, String permissions) throws IOException, InterruptedException {
        JSONObject res = add(this.admin, name, true, false, permissions);
        assertTrue(res.has("success"), res.toString());
        assertEquals(10, res.getString("success").length(), "a temporary password");
        return ThrowawayBot.sha256(res.getString("success"));
    }

    /**
     * Edits a panel user, with no permissions, user management or restart rights
     *
     * @param panel a connection that can manage users
     * @param current the current user name
     * @param newName the new user name
     * @param enabled whether the user is enabled
     * @return the reply
     */
    static JSONObject edit(PanelSocket panel, String current, String newName, boolean enabled) throws IOException, InterruptedException {
        return (JSONObject) panel.query("panelUser", new JSONObject().put("edit", new JSONObject().put("currentUsername", current)
                .put("newUsername", newName).put("permission", "[]").put("enabled", enabled).put("canManageUsers", false)
                .put("canRestartBot", false)));
    }

    /**
     * Sends a GET request and returns its status
     *
     * @param path the path
     * @param headers request headers, name then value
     * @return the status code
     */
    int get(String path, String... headers) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(this.bot.uri(path)).timeout(Duration.ofSeconds(10));
        for (int i = 0; i < headers.length; i += 2) {
            request.header(headers[i], headers[i + 1]);
        }
        return this.bot.client().send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private JSONObject remoteLogin(String user, String digest) throws InterruptedException {
        List<String> got = WsConversation.converse(this.bot, "/ws/panel/login", Duration.ofMillis(1500),
                new JSONObject().put("remote", true).put("query", "login").put("params", new JSONObject().put("type", "Auth")
                        .put("user", user).put("pass", digest)).toString());
        return new JSONObject(got.get(1));
    }

    private long lastLogin(String name) throws IOException, InterruptedException {
        for (Object o : (JSONArray) this.admin.query("panelUser", new JSONObject().put("getAll", true))) {
            JSONObject user = (JSONObject) o;
            if (user.getString("username").equals(name)) {
                return user.getLong("lastLogin");
            }
        }
        throw new AssertionError(name + " is not listed");
    }

    /**
     * A database user signs in on the pages with Basic and the cookie, and its sign-in is recorded; a wrong password is refused
     */
    @Test
    void signsInOnPages() throws IOException, InterruptedException {
        String digest = this.addUser("viewer", permissions("dashboard", READ));
        assertEquals(0L, this.lastLogin("viewer"));
        assertEquals(200, this.get("/panel/", "Authorization", basic("viewer", digest)));
        assertTrue(this.lastLogin("viewer") > 0L, "lastLogin set");
        assertEquals(200, this.get("/panel/", "Cookie", "panellogin=" + basic("viewer", digest).substring(6)));
        assertEquals(303, this.get("/panel/", "Authorization", basic("viewer", ThrowawayBot.sha256("nope"))));
        assertEquals(303, this.get("/panel/", "Authorization", basic("viewer", "!")));
        assertEquals(303, this.get("/panel/", "Authorization", basic("nobody", digest)));
    }

    /**
     * The Song Requests player needs write access to its section; Bot Setup and OAuth are not opened by a database user, whatever the
     * spelling of the path
     */
    @Test
    void appliesPathRule() throws IOException, InterruptedException {
        String viewer = basic("pathviewer", this.addUser("pathviewer", permissions("dashboard", READ)));
        String player = basic("player", this.addUser("player", permissions("youtube player", FULL)));
        String listener = basic("listener", this.addUser("listener", permissions("youtube player", READ)));
        String manager = basic("pathmanager", ThrowawayBot.sha256(add(this.admin, "pathmanager", true, true, permissions()).getString("success")));

        assertEquals(200, this.get("/ytplayer/", "Authorization", player));
        assertEquals(303, this.get("/ytplayer/", "Authorization", listener));
        assertEquals(303, this.get("/ytplayer/", "Authorization", viewer));
        assertEquals(200, this.get("/ytplayer", "Authorization", player));
        assertEquals(303, this.get("/ytplayer", "Authorization", listener));
        assertEquals(303, this.get("/%79tplayer", "Authorization", viewer));
        assertEquals(303, this.get("/%79tplayer/js/playerConfig.js", "Authorization", viewer));
        assertEquals(303, this.get("/%79tplayer/", "Authorization", listener));
        assertEquals(400, this.get("/./ytplayer/js/playerConfig.js", "Authorization", viewer));
        assertEquals(303, this.get("/panel/setup/x", "Authorization", viewer));
        assertEquals(303, this.get("/panel/oauth/x", "Authorization", manager));
        assertNotEquals(303, this.get("/panel/setup/x", "Authorization", basic(ThrowawayBot.PANEL_USER, ThrowawayBot.panelPasswordDigest())));
        assertEquals(303, this.get("/setup/", "Authorization", manager));
        assertEquals(303, this.get("/oauth/", "Authorization", manager));
    }

    /**
     * Kept as it is for now: the three token-only logins from botlogin.txt also sign in with the main password, on the pages, the panel
     * socket handshake and the remote login
     */
    @Test
    void tokenOnlyConfigLoginsTakeTheMainPassword() throws IOException, InterruptedException {
        String digest = ThrowawayBot.panelPasswordDigest();
        String ro = basic(ThrowawayBot.PANEL_USER + "_RO", digest);
        assertEquals(200, this.get("/panel/", "Authorization", ro));
        assertEquals(200, this.get("/panel/", "Authorization", basic(ThrowawayBot.PANEL_USER + "_YT", digest)));
        assertEquals(200, this.get("/ytplayer/", "Authorization", basic(ThrowawayBot.PANEL_USER + "_YT", digest)));
        assertEquals(303, this.get("/ytplayer/", "Authorization", basic(ThrowawayBot.PANEL_USER + "_YT_RO", digest)));
        assertEquals(ThrowawayBot.WEBAUTHRO, this.remoteLogin(ThrowawayBot.PANEL_USER + "_RO", digest).getString("authtoken"));
        try (PanelSocket panel = PanelSocket.open(this.bot, "", Map.of("Authorization", ro))) {
            assertInstanceOf(JSONArray.class, panel.query("panelUser", new JSONObject().put("getAll", true)));
        }
    }

    /**
     * A database user signs in on the panel socket by its handshake (Basic or the cookie) and by the remote login's token, and can
     * read itself but not manage users
     */
    @Test
    void signsInOnPanelSocket() throws IOException, InterruptedException {
        String digest = this.addUser("socketuser", permissions("dashboard", READ));
        for (Map<String, String> headers : List.of(Map.of("Authorization", basic("socketuser", digest)),
                Map.of("Cookie", "panellogin=" + basic("socketuser", digest).substring(6)))) {
            try (PanelSocket panel = PanelSocket.open(this.bot, "", headers)) {
                JSONObject self = (JSONObject) panel.query("panelUserRO", new JSONObject().put("get", "socketuser"));
                assertEquals("socketuser", self.getString("username"));
                assertEquals("DATABASE", self.getString("userType"));
                assertFalse(self.getBoolean("passwordless"));
                assertEquals(CAN_NOT_MANAGE, ((JSONObject) panel.query("panelUserRO", new JSONObject().put("get", "admin"))).getString("error"));
                assertEquals(CAN_NOT_MANAGE, ((JSONObject) panel.query("panelUser", new JSONObject().put("getAll", true))).getString("error"));
            }
        }

        try (PanelSocket panel = PanelSocket.connect(this.bot, Map.of("Authorization", basic("socketuser", ThrowawayBot.sha256("nope"))))) {
            assertEquals("false", panel.authenticate("").getString("authresult"));
        }

        String token = this.remoteLogin("socketuser", digest).getString("authtoken");
        assertEquals(30, token.length());
        try (PanelSocket panel = PanelSocket.open(this.bot, token)) {
            assertEquals(CAN_NOT_MANAGE, ((JSONObject) panel.query("panelUser", new JSONObject().put("getAll", true))).getString("error"));
        }
        assertTrue(this.remoteLogin("socketuser", "nope").has("errors"));
    }

    /**
     * A database user that can manage users lists and adds users on its own connection
     */
    @Test
    void managerManagesUsers() throws IOException, InterruptedException {
        String digest = ThrowawayBot.sha256(add(this.admin, "manager", true, true, permissions()).getString("success"));
        try (PanelSocket panel = PanelSocket.open(this.bot, "", Map.of("Authorization", basic("manager", digest)))) {
            assertInstanceOf(JSONArray.class, panel.query("panelUser", new JSONObject().put("getAll", true)));
            assertTrue(add(panel, "managed", true, false, permissions()).has("success"));
        }
    }

    /**
     * A disabled user is refused everywhere
     */
    @Test
    void refusesDisabledUser() throws IOException, InterruptedException {
        String digest = this.addUser("disabled", permissions("dashboard", READ));
        assertEquals("User successfully edited", edit(this.admin, "disabled", "disabled", false).getString("success"));
        assertEquals(303, this.get("/panel/", "Authorization", basic("disabled", digest)));
        assertTrue(this.remoteLogin("disabled", digest).has("errors"));
        try (PanelSocket panel = PanelSocket.connect(this.bot, Map.of("Authorization", basic("disabled", digest)))) {
            assertEquals("false", panel.authenticate("").getString("authresult"));
        }
    }

    /**
     * Renames move the sign-in to the new name; taken names, including a change of case only, and the config login are refused
     */
    @Test
    void editsUsers() throws IOException, InterruptedException {
        String digest = this.addUser("renamed", permissions("dashboard", READ));
        this.addUser("taken", permissions("dashboard", READ));
        assertEquals("User already exists!", edit(this.admin, "renamed", "taken", true).getString("error"));
        assertEquals("User already exists!", edit(this.admin, "renamed", "RENAMED", true).getString("error"));
        assertEquals("User successfully edited", edit(this.admin, "renamed", "renamed2", true).getString("success"));
        assertEquals(303, this.get("/panel/", "Authorization", basic("renamed", digest)));
        assertEquals(200, this.get("/panel/", "Authorization", basic("renamed2", digest)));
        assertEquals("The config user cannot be edited or removed!", edit(this.admin, ThrowawayBot.PANEL_USER, "x", true).getString("error"));
        assertEquals("User does not exist!", edit(this.admin, "nobody", "x", true).getString("error"));
        assertEquals("User already exists!", add(this.admin, "renamed2", true, false, permissions()).getString("error"));
    }

    /**
     * A reset gives a new temporary password and refuses the old one; a delete removes the user
     */
    @Test
    void resetsAndDeletesUsers() throws IOException, InterruptedException {
        String digest = this.addUser("resetme", permissions("dashboard", READ));
        JSONObject reset = (JSONObject) this.admin.query("panelUser", new JSONObject().put("resetPassword", "resetme"));
        assertEquals(10, reset.getString("success").length(), reset.toString());
        assertEquals(303, this.get("/panel/", "Authorization", basic("resetme", digest)));
        assertEquals(200, this.get("/panel/", "Authorization", basic("resetme", ThrowawayBot.sha256(reset.getString("success")))));
        assertEquals("The config user cannot be edited or removed!",
                ((JSONObject) this.admin.query("panelUser", new JSONObject().put("resetPassword", ThrowawayBot.PANEL_USER))).getString("error"));

        assertEquals("User successfully deleted", ((JSONObject) this.admin.query("panelUser", new JSONObject().put("delete", "resetme")))
                .getString("success"));
        assertEquals(303, this.get("/panel/", "Authorization", basic("resetme", ThrowawayBot.sha256(reset.getString("success")))));
        assertEquals("User does not exist!", ((JSONObject) this.admin.query("panelUser", new JSONObject().put("delete", "resetme")))
                .getString("error"));
    }

    /**
     * A user changes its own password with the current one, and only its own
     */
    @Test
    void changesPassword() throws IOException, InterruptedException {
        String digest = this.addUser("changer", permissions("dashboard", READ));
        String newDigest = ThrowawayBot.sha256("madeUpNewPass1");
        try (PanelSocket panel = PanelSocket.open(this.bot, "", Map.of("Authorization", basic("changer", digest)))) {
            assertEquals("Invalid password!", change(panel, "changer", ThrowawayBot.sha256("nope"), newDigest).getString("error"));
            assertEquals(CAN_NOT_MANAGE, change(panel, "admin", digest, newDigest).getString("error"));
            assertEquals("Password changed successfully", change(panel, "changer", digest, newDigest).getString("success"));
        }
        assertEquals(303, this.get("/panel/", "Authorization", basic("changer", digest)));
        assertEquals(200, this.get("/panel/", "Authorization", basic("changer", newDigest)));
    }

    @Test
    void keepsTheDefaultReplies() throws IOException, InterruptedException {
        String digest = this.addUser("replier", permissions("dashboard", READ));
        try (PanelSocket panel = PanelSocket.open(this.bot, "", Map.of("Authorization", basic("replier", digest)))) {
            assertEquals("Invalid password!", change(panel, "replier", ThrowawayBot.sha256("nope"), digest).getString("error"));
            assertEquals("Unknown", ((JSONObject) panel.query("panelUserRO", new JSONObject())).getString("error"),
                    "a failed password change must not change the reply to an unknown request");
        }
        assertEquals("Unknown", ((JSONObject) this.admin.query("panelUser", new JSONObject())).getString("error"));
    }

    /**
     * Changes a user's password on its own connection
     *
     * @param panel the user's connection
     * @param user the user name sent
     * @param current the current password digest
     * @param newDigest the new password digest
     * @return the reply's {@code results}
     */
    static JSONObject change(PanelSocket panel, String user, String current, String newDigest) throws IOException, InterruptedException {
        return (JSONObject) panel.query("panelUserRO", new JSONObject().put("changePassword", new JSONObject().put("username", user)
                .put("currentPassword", current).put("newPassword", newDigest)));
    }
}
