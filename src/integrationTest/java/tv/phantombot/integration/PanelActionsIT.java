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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks the panel socket's requests on a throwaway bot: which database panel users each request answers and which it refuses, the
 * replies, the read-only token, the order of the keys in a frame and the two kinds of error notice
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PanelActionsIT {

    private static final Duration REPLY = Duration.ofSeconds(10);
    private static final Duration SILENCE = Duration.ofMillis(1500);
    private static final String LANG_PATH = "english/it-actions.json";

    /**
     * The database panel users, by name: the section each has besides dashboard read, and its permission
     */
    private static final Map<String, String[]> USERS = new LinkedHashMap<>();

    static {
        USERS.put("itnone", new String[0]);
        USERS.put("itsettingsr", new String[]{"settings", PanelUsersIT.READ});
        USERS.put("itsettingsw", new String[]{"settings", PanelUsersIT.FULL});
        USERS.put("itaudior", new String[]{"audio", PanelUsersIT.READ});
        USERS.put("itaudiow", new String[]{"audio", PanelUsersIT.FULL});
        USERS.put("itconsoler", new String[]{"consolecommands", PanelUsersIT.READ});
        USERS.put("itconsolew", new String[]{"consolecommands", PanelUsersIT.FULL});
        USERS.put("itdiscordr", new String[]{"discord", PanelUsersIT.READ});
        USERS.put("itloyaltyr", new String[]{"loyalty", PanelUsersIT.READ});
        USERS.put("itcommandsr", new String[]{"commands", PanelUsersIT.READ});
        USERS.put("itcommandsw", new String[]{"commands", PanelUsersIT.FULL});
    }

    /**
     * The section a user who manages panel users has besides dashboard read: the bot gives such a user settings read
     */
    private static final String[] MANAGER = new String[]{"settings", PanelUsersIT.READ};

    private ThrowawayBot bot;
    private PanelSocket admin;
    private final Map<String, PanelSocket> users = new LinkedHashMap<>();
    private int next;

    @BeforeAll
    void startBot() throws IOException, InterruptedException {
        this.bot = ThrowawayBot.start(Map.of("debugon", "true", "wsdebug", "true"));
        this.admin = PanelSocket.open(this.bot, ThrowawayBot.WEBAUTH);
        for (Map.Entry<String, String[]> user : USERS.entrySet()) {
            this.users.put(user.getKey(), this.signIn(user.getKey(), false, user.getValue()));
        }
        this.users.put("itmanager", this.signIn("itmanager", true, new String[0]));
    }

    @AfterAll
    void stopBot() throws IOException, InterruptedException {
        for (PanelSocket user : this.users.values()) {
            user.close();
        }
        if (this.admin != null) {
            this.admin.close();
        }
        if (this.bot != null) {
            this.bot.close();
        }
    }

    /**
     * Adds a database panel user with dashboard read and the given section, and signs it in with its handshake
     */
    private PanelSocket signIn(String name, boolean canManageUsers, String[] section) throws IOException, InterruptedException {
        String[] pairs = section.length == 0 ? new String[]{"dashboard", PanelUsersIT.READ}
                : new String[]{"dashboard", PanelUsersIT.READ, section[0], section[1]};
        JSONObject added = PanelUsersIT.add(this.admin, name, true, canManageUsers, PanelUsersIT.permissions(pairs));
        String digest = ThrowawayBot.sha256(added.getString("success"));
        return PanelSocket.open(this.bot, "", Map.of("Authorization", PanelUsersIT.basic(name, digest)));
    }

    /**
     * A request to try with every user
     *
     * @param name the name shown in the test report
     * @param section the section it needs, or {@code null} for none
     * @param write whether it needs write access to the section
     * @param frame builds the frame from a unique ID
     * @param reply whether a message is the reply to the frame with that ID
     * @param answered checks the reply of an allowed request; {@code null} for a request that may not be answered on a bot without
     * Twitch and Discord
     */
    record Probe(String name, String section, boolean write, Function<String, JSONObject> frame, Predicate<JSONObject> answered) {

        @Override
        public String toString() {
            return this.name;
        }
    }

    private static JSONObject remote(String id, String query, JSONObject params) {
        JSONObject frame = new JSONObject().put("remote", true).put("id", id).put("query", query);
        return params == null ? frame : frame.put("params", params);
    }

    private static boolean ack(JSONObject reply) {
        return reply.length() == 1 && reply.has("query_id");
    }

    private static boolean results(JSONObject reply) {
        return reply.has("results");
    }

    private static Stream<Probe> probes() {
        return Stream.of(
                new Probe("version", null, false, id -> new JSONObject().put("version", id), r -> r.has("version-data")),
                new Probe("remote sslSettings", null, false, id -> remote(id, "sslSettings", null), r -> r.has("sslEnabled")),
                new Probe("remote sha256", null, false, id -> remote(id, "sha256", new JSONObject().put("message", "abc")), PanelActionsIT::results),
                new Probe("remote loadLang", "settings", false, id -> remote(id, "loadLang", new JSONObject().put("lang-path", LANG_PATH)),
                        PanelActionsIT::results),
                new Probe("remote getLangList", "settings", false, id -> remote(id, "getLangList", null), PanelActionsIT::results),
                new Probe("remote saveLang", "settings", true, id -> remote(id, "saveLang", new JSONObject().put("lang-path", LANG_PATH)
                        .put("content", new JSONArray().put(new JSONObject().put("id", "it.key").put("response", "it value")).toString())),
                        PanelActionsIT::results),
                new Probe("remote uploadAudioHook", "audio", true, id -> remote(id, "uploadAudioHook", new JSONObject().put("name", id + ".mp3")
                        .put("offset", 0).put("data", "AAAA").put("final", true)), PanelActionsIT::results),
                new Probe("console_command", "consolecommands", true, id -> new JSONObject().put("console_command", id).put("message", "botinfo"),
                        PanelActionsIT::ack),
                new Probe("command", "commands", true, id -> new JSONObject().put("command", "!itcommand").put("query_id", id)
                        .put("section", "commands"), PanelActionsIT::ack),
                new Probe("command, read-only", "audio", false, id -> new JSONObject().put("command", "reloadaudiopanelhooks").put("query_id", id)
                        .put("section", "audio"), PanelActionsIT::ack),
                new Probe("socket_event", "commands", true, id -> new JSONObject().put("socket_event", id).put("script", "./commands/customCommands.js")
                        .put("args", new JSONObject().put("args", new JSONArray().put("itarg")).put("arguments", "itarg")).put("section", "commands"),
                        PanelActionsIT::ack),
                new Probe("socket_event, dashboard", "dashboard", false, id -> new JSONObject().put("socket_event", id)
                        .put("script", "./core/panelHandler.js").put("args", new JSONObject().put("args", new JSONArray()).put("arguments", ""))
                        .put("section", "dashboard"), PanelActionsIT::ack),
                new Probe("dbupdate", "commands", true, id -> new JSONObject().put("dbupdate", id)
                        .put("update", new JSONObject().put("table", "command").put("key", id).put("value", "x")), PanelActionsIT::ack),
                new Probe("dbquery", "commands", false, id -> new JSONObject().put("dbquery", id)
                        .put("query", new JSONObject().put("table", "pricecom").put("key", "x")), PanelActionsIT::results),
                new Probe("discordchannellist", "discord", false, id -> new JSONObject().put("discordchannellist", id), null),
                new Probe("channelpointslist", "loyalty", false, id -> new JSONObject().put("channelpointslist", id), null),
                new Probe("powerupslist", "loyalty", false, id -> new JSONObject().put("powerupslist", id), null),
                new Probe("channelpointslisttest", "loyalty", false, id -> new JSONObject().put("channelpointslisttest", id), PanelActionsIT::results),
                new Probe("powerupslisttest", "loyalty", false, id -> new JSONObject().put("powerupslisttest", id), PanelActionsIT::results));
    }

    private String id() {
        return "it" + (++this.next);
    }

    private static boolean isReply(JSONObject message, String id) {
        return id.equals(message.optString("query_id")) || id.equals(message.optString("versionresult")) || "notification".equals(message.optString("query_id"));
    }

    private static boolean allows(String[] section, Probe probe) {
        if (probe.section() == null || probe.section().equals("dashboard") && !probe.write()) {
            return true;
        }
        if (section.length == 0 || !section[0].equals(probe.section())) {
            return false;
        }
        return !probe.write() || section[1].equals(PanelUsersIT.FULL);
    }

    static void assertDenied(JSONObject answer, String who) {
        assertJson(who, "{\"query_id\":\"notification\",\"results\":{\"type\":\"permission\",\"message\":\"You are missing the required permissions to "
                + "complete this operation!\",\"title\":\"Permissions error\",\"timeout\":null,\"extendedTimeout\":null,\"progressBar\":null}}", answer);
    }

    /**
     * Checks a reply against the expected JSON, in any key order
     *
     * @param expected the expected JSON object or array
     * @param actual the reply
     */
    static void assertJson(String expected, Object actual) {
        assertJson("", expected, actual);
    }

    /**
     * Checks a reply against the expected JSON, in any key order
     *
     * @param who who sent the request, for the failure message
     * @param expected the expected JSON object or array
     * @param actual the reply
     */
    static void assertJson(String who, String expected, Object actual) {
        assertNotNull(actual, who + ": no answer, expected " + expected);
        if (actual instanceof String text) {
            actual = text.startsWith("[") ? new JSONArray(text) : new JSONObject(text);
        }
        Object want = expected.startsWith("[") ? new JSONArray(expected) : new JSONObject(expected);
        boolean same = want instanceof JSONArray array ? array.similar(actual) : ((JSONObject) want).similar(actual);
        assertTrue(same, who + ": expected: " + expected + " but was: " + actual);
    }

    private void assertAllowed(PanelSocket socket, Probe probe, String who) throws IOException, InterruptedException {
        String id = this.id();
        socket.post(probe.frame().apply(id));
        JSONObject answer = socket.waitFor(m -> isReply(m, id), probe.answered() == null ? SILENCE : REPLY);
        if (probe.answered() == null) {
            assertTrue(answer == null || !"notification".equals(answer.optString("query_id"))
                    || !"permission".equals(answer.getJSONObject("results").getString("type"))
                    || !"Permissions error".equals(answer.getJSONObject("results").optString("title")), who + ": " + answer);
        } else {
            assertNotNull(answer, who + ": no reply");
            assertTrue(probe.answered().test(answer), who + ": " + answer);
        }
    }

    /**
     * Each request answers the users with the section it needs and the read/write token, and refuses the others with the
     * permission notice and nothing else
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("probes")
    void appliesSections(Probe probe) throws IOException, InterruptedException {
        this.assertAllowed(this.admin, probe, "token");
        for (Map.Entry<String, PanelSocket> user : this.users.entrySet()) {
            String[] section = USERS.getOrDefault(user.getKey(), MANAGER);
            if (allows(section, probe)) {
                this.assertAllowed(user.getValue(), probe, user.getKey());
            } else {
                String id = this.id();
                user.getValue().post(probe.frame().apply(id));
                JSONObject answer = user.getValue().waitFor(m -> isReply(m, id), REPLY);
                assertDenied(answer, user.getKey());
                assertNull(user.getValue().waitFor(m -> isReply(m, id), Duration.ofMillis(300)), user.getKey() + ": answered after the refusal");
            }
        }
    }

    /**
     * The read-only token gets no answer to any of the requests
     */
    @Test
    void ignoresTheReadOnlyToken() throws IOException, InterruptedException {
        try (PanelSocket readOnly = PanelSocket.open(this.bot, ThrowawayBot.WEBAUTHRO)) {
            for (Probe probe : probes().toList()) {
                String id = this.id();
                readOnly.post(probe.frame().apply(id));
                assertNull(readOnly.waitFor(m -> isReply(m, id), SILENCE), probe.name());
            }
        }
    }

    private JSONObject ask(PanelSocket socket, JSONObject frame, String id) throws IOException, InterruptedException {
        socket.post(frame);
        JSONObject answer = socket.waitFor(m -> isReply(m, id), REPLY);
        assertNotNull(answer, "No reply to " + frame);
        return answer;
    }

    /**
     * The remote queries' replies
     */
    @Test
    void answersRemoteQueries() throws IOException, InterruptedException {
        assertJson("{\"id\":\"s\",\"query_id\":\"s\",\"sslEnabled\":false,\"autoSSL\":false}",
                this.ask(this.admin, remote("s", "sslSettings", null), "s").toString());
        assertJson("{\"id\":\"h\",\"query_id\":\"h\",\"results\":[{\"sha256\":\"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad\"}]}",
                this.ask(this.admin, remote("h", "sha256", new JSONObject().put("message", "abc")), "h").toString());
        assertJson("{\"id\":\"u\",\"query_id\":\"u\"}", this.ask(this.admin, remote("u", "nosuchquery", null), "u").toString());
        assertJson("{\"id\":\"g\",\"query_id\":\"g\",\"results\":{\"results\":[],\"pagination\":{\"more\":false}}}",
                this.ask(this.admin, remote("g", "games", new JSONObject()), "g").toString());
        assertJson("{\"id\":\"p\",\"query_id\":\"p\",\"error\":\"Bot setup not completed, please go back to <a href=\\\"/setup/\\\" "
                + "style=\\\"color: blue\\\">Bot Setup</a>, set and save the channel name, then click the link for OAuth setup\"}",
                this.ask(this.admin, remote("p", "panelSettings", null), "p"));
        JSONObject error = this.ask(this.admin, remote("l", "userLogo", null), "l").getJSONArray("results").getJSONObject(0)
                .getJSONArray("errors").getJSONObject(0);
        assertEquals("500 Internal Server Error IOException: ./web/panel/img/logo.jpeg", error.getString("status") + " " + error.getString("title") + " "
                + error.getString("detail").replace('\\', '/'));
    }

    /**
     * A language file saved from the panel is read back and listed
     */
    @Test
    void savesLanguageFiles() throws IOException, InterruptedException {
        String path = "english/it-roundtrip.json";
        String content = new JSONArray().put(new JSONObject().put("id", "it.round").put("response", "trip")).toString();
        assertJson("{\"id\":\"s\",\"query_id\":\"s\",\"results\":[{\"success\":true}]}", this.ask(this.admin, remote("s", "saveLang",
                new JSONObject().put("lang-path", path).put("content", content)), "s").toString());
        assertJson("{\"id\":\"l\",\"query_id\":\"l\",\"results\":[{\"langFile\":\"[{\\\"id\\\":\\\"it.round\\\",\\\"response\\\":\\\"trip\\\"}]\"}]}",
                this.ask(this.admin, remote("l", "loadLang", new JSONObject().put("lang-path", path)), "l"));
        JSONArray list = this.ask(this.admin, remote("g", "getLangList", null), "g").getJSONArray("results");
        assertTrue(list.toList().stream().anyMatch(name -> String.valueOf(name).replace('\\', '/').equals("core/core-lang.json")), list.toString());
        assertJson("{\"id\":\"o\",\"query_id\":\"o\",\"results\":[{\"errors\":[{\"detail\":\"Outside acceptable path\",\"title\":\"Forbidden\",\"status\":\"403\"}]},"
                + "{\"errors\":[{\"detail\":\"IOException: ./scripts/lang/custom/../../it-outside.json: Outside acceptable path\","
                + "\"title\":\"Internal Server Error\",\"status\":\"500\"}]},{\"success\":false}]}",
                this.ask(this.admin, remote("o", "saveLang", new JSONObject().put("lang-path", "../../it-outside.json").put("content", content)), "o"));
    }

    /**
     * A language file saved through the API answers with the reason when it can not be saved
     */
    @Test
    void answersLanguageFileErrorsOnTheApi() throws IOException, InterruptedException {
        String content = new JSONArray().put(new JSONObject().put("id", "it.api").put("response", "saved")).toString();
        HttpResponse<String> saved = this.putLang("english/it-api.json", content);
        assertEquals(200, saved.statusCode());
        assertEquals("File Updated.", saved.body());
        HttpResponse<String> outside = this.putLang("../../it-api-outside.json", content);
        assertEquals(500, outside.statusCode());
        assertEquals("500 Internal Server Error<br /><br />Outside acceptable path", outside.body());
    }

    private HttpResponse<String> putLang(String path, String content) throws IOException, InterruptedException {
        return this.bot.client().send(HttpRequest.newBuilder(this.bot.uri("/lang")).timeout(Duration.ofSeconds(10)).header("webauth", ThrowawayBot.WEBAUTH)
                .header("lang-path", path).PUT(HttpRequest.BodyPublishers.ofString(content)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private JSONObject upload(String id, String name, long offset, String data, boolean last, boolean overwrite) throws IOException, InterruptedException {
        return this.ask(this.admin, remote(id, "uploadAudioHook", new JSONObject().put("name", name).put("offset", offset).put("data", data)
                .put("final", last).put("overwrite", overwrite)), id);
    }

    private static void assertUploadError(String status, String title, String detail, JSONObject answer) {
        String id = answer.getString("query_id");
        assertJson("{\"id\":\"" + id + "\",\"query_id\":\"" + id + "\",\"results\":[{\"errors\":[{\"detail\":\"" + detail + "\",\"title\":\"" + title
                + "\",\"status\":\"" + status + "\"}]}]}", answer);
    }

    /**
     * Audio hook uploads: two chunks, then the refusals; a space in the name becomes an underscore
     */
    @Test
    void uploadsAudioHooks() throws IOException, InterruptedException {
        assertJson("{\"id\":\"a\",\"query_id\":\"a\",\"results\":[]}", this.upload("a", "it hook.mp3", 0, "AAAA", false, false).toString());
        assertJson("{\"id\":\"b\",\"query_id\":\"b\",\"results\":[]}", this.upload("b", "it hook.mp3", 3, "AAAA", true, false).toString());
        assertUploadError("409", "Conflict", "File already exists", this.upload("c", "it_hook.mp3", 0, "AAAA", true, false));
        assertUploadError("415", "Unsupported Media Type", "Allowed file types: mp3, aac, ogg, wav, m4a", this.upload("d", "it.exe", 0, "AAAA", true, false));
        assertUploadError("400", "Bad Request", "Invalid file name", this.upload("e", "../it.mp3", 0, "AAAA", true, false));
        assertUploadError("400", "Bad Request", "Invalid file name", this.upload("f", ".it.mp3", 0, "AAAA", true, false));
        assertUploadError("400", "Bad Request", "Invalid file data", this.upload("g", "it2.mp3", 0, "not base64!", true, false));
        assertUploadError("400", "Bad Request", "Unexpected offset, please retry the upload", this.upload("h", "it3.mp3", 5, "AAAA", true, false));
    }

    /**
     * A frame with keys of both tiers runs one of each; within a tier the first key in the fixed order wins
     */
    @Test
    void runsOneKeyPerTier() throws IOException, InterruptedException {
        this.admin.post(new JSONObject().put("version", "v").put("dbquery", "q").put("query", new JSONObject().put("table", "itorder").put("key", "a")));
        assertNotNull(this.admin.waitFor(m -> "v".equals(m.optString("versionresult")), REPLY), "No version reply");
        assertNotNull(this.admin.waitFor("q", REPLY), "No query reply");

        this.admin.post(new JSONObject().put("dbincr", "i").put("dbupdate", "u")
                .put("update", new JSONObject().put("table", "itorder").put("key", "t").put("value", "7"))
                .put("incr", new JSONObject().put("table", "itorder").put("key", "t").put("value", "1")));
        assertNotNull(this.admin.waitFor("u", REPLY), "dbupdate did not run");
        assertNull(this.admin.waitFor("i", SILENCE), "dbincr ran too");

        this.admin.post(new JSONObject().put("dbkeys", "k").put("dbquery", "q2").put("query", new JSONObject().put("table", "itorder").put("key", "t")));
        assertEquals("7", this.admin.waitFor("q2", REPLY).getJSONObject("results").getString("value"));
        assertNull(this.admin.waitFor("k", SILENCE), "dbkeys ran too");
    }

    private static String processingError(String type) {
        return "{\"query_id\":\"notification\",\"results\":{\"type\":\"" + type + "\",\"message\":\"An exception was thrown while attempting to handle "
                + "the request. See the core-error log for details\",\"title\":\"Processing Error\",\"timeout\":null,\"extendedTimeout\":null,\"progressBar\":null}}";
    }

    /**
     * An exception in a request is reported with the error notice of its tier
     */
    @Test
    void reportsExceptions() throws IOException, InterruptedException {
        this.admin.post(new JSONObject().put("dbincr", "i").put("incr", new JSONObject().put("table", "itorder").put("key", "n").put("value", "x")));
        assertJson(processingError("error"), this.admin.waitFor("notification", REPLY));
        this.admin.post(new JSONObject().put("dbquery", "q"));
        assertJson(processingError("permission"), this.admin.waitFor("notification", REPLY));
    }

    /**
     * A database panel user's own requests: its user, another user, the permission names, the sections and an unknown request
     */
    @Test
    void answersOwnUserRequests() throws IOException, InterruptedException {
        PanelSocket user = this.users.get("itnone");
        assertJson("{\"hasSetPassword\":false,\"passwordless\":false,\"canManageUsers\":false,\"isEnabled\":true,\"canRestartBot\":false,"
                + "\"permission\":[{\"section\":\"dashboard\",\"permission\":\"Read Only\"}],\"userType\":\"DATABASE\",\"username\":\"itnone\"}",
                user.query("panelUserRO", new JSONObject().put("get", "itnone")));
        assertJson("{\"error\":\"You are not allowed to manage other panel users!\"}",
                user.query("panelUserRO", new JSONObject().put("get", "itsettingsr")));
        assertJson("[{\"permission\":\"Full Access\",\"id\":1},{\"permission\":\"Read Only\",\"id\":2}]",
                user.query("panelUserRO", new JSONObject().put("permission", true)));
        assertJson("[\"alerts\",\"audio\",\"commands\",\"consolecommands\",\"dashboard\",\"extra\",\"games\",\"giveaways\",\"history\","
                + "\"keywords & emotes\",\"loyalty\",\"moderation\",\"permissions\",\"quotes\",\"ranking\",\"settings\",\"stream overlay\",\"timers\","
                + "\"youtube player\"]", user.query("panelUserRO", new JSONObject().put("sections", true)));
        assertJson("{\"error\":\"Unknown\"}", user.query("panelUserRO", new JSONObject().put("nosuchkey", true)));
    }

    /**
     * Only a user who manages panel users can list them
     */
    @Test
    void managesUsersOnlyWithThePermission() throws IOException, InterruptedException {
        assertJson("{\"error\":\"You are not allowed to manage other panel users!\"}",
                String.valueOf(this.users.get("itnone").query("panelUser", new JSONObject().put("getAll", true))));
        Object all = this.users.get("itmanager").query("panelUser", new JSONObject().put("getAll", true));
        assertTrue(all instanceof JSONArray array && array.toList().stream().anyMatch(u -> "itnone".equals(((Map<?, ?>) u).get("username"))),
                String.valueOf(all));
    }

    /**
     * A script event that asks for the script's own reply gets no acknowledgment from the socket
     */
    @Test
    void leavesTheReplyToTheScript() throws IOException, InterruptedException {
        this.admin.post(new JSONObject().put("socket_event", "r").put("script", "./core/panelHandler.js").put("requiresReply", true)
                .put("args", new JSONObject().put("args", new JSONArray()).put("arguments", "")));
        assertNull(this.admin.waitFor("r", SILENCE), "Acknowledged");
        this.admin.post(new JSONObject().put("socket_event", "a").put("script", "./core/panelHandler.js").put("requiresReply", false)
                .put("args", new JSONObject().put("args", new JSONArray()).put("arguments", "")));
        assertJson("{\"query_id\":\"a\"}", this.admin.waitFor("a", REPLY));
    }

    /**
     * The panel's restart check is answered for a user without the restart permission and without any section
     */
    @Test
    void answersTheRestartCheck() throws IOException, InterruptedException {
        PanelSocket user = this.users.get("itnone");
        user.post(new JSONObject().put("socket_event", "restart-bot-check").put("script", "RestartRunner")
                .put("args", new JSONObject().put("args", new JSONArray()).put("arguments", "")).put("section", "dashboard"));
        assertEquals("{\"query_id\":\"restart-bot-check\"}", String.valueOf(user.waitFor("restart-bot-check", REPLY)));
        assertNotNull(user.waitFor("restart-bot-result", REPLY), "No restart check result");
    }

    /**
     * With {@code wsdebug} on, the debug log shows the frames without passwords, passkey fields or values written to blocked tables
     */
    @Test
    void hidesSecretsInTheDebugLog() throws IOException, InterruptedException {
        PanelSocket user = this.users.get("itnone");
        user.post(new JSONObject().put("panelUserRO", "c").put("changePassword", new JSONObject().put("username", "itnone")
                .put("currentPassword", "itSecretOld1").put("newPassword", "itSecretNew1")));
        user.post(new JSONObject().put("panelUserRO", "p").put("passkey", new JSONObject().put("action", "setPassword").put("password", "itSecretPk1")
                .put("response", new JSONObject().put("hash", "itSecretHash1"))));
        this.admin.post(new JSONObject().put("dbupdate", "b").put("update", new JSONObject().put("table", "phantombot_APISecrets").put("key", "k")
                .put("value", "itSecretApi1")));
        this.admin.post(new JSONObject().put("dbupdate", "v").put("update", new JSONObject().put("table", "itdebug").put("key", "k")
                .put("value", "itVisible1")));
        assertNotNull(this.admin.waitFor("v", REPLY), "No reply to the last write");

        String logs = "";
        long deadline = System.nanoTime() + REPLY.toNanos();
        while (!logs.contains("itVisible1") && System.nanoTime() < deadline) {
            Thread.sleep(250);
            logs = this.logs();
        }
        assertTrue(logs.contains("itVisible1"), "The debug log has no panel frames");
        for (String secret : List.of("itSecretOld1", "itSecretNew1", "itSecretPk1", "itSecretHash1", "itSecretApi1")) {
            assertTrue(!logs.contains(secret), secret + " is in the logs");
        }
        assertTrue(logs.contains("\"currentPassword\":\"[hidden]\"") && logs.contains("\"hash\":\"[hidden]\"")
                && logs.contains("\"value\":\"[hidden]\""), "The frames are not in the debug log");
    }

    /**
     * Returns the text of every log file and the console output of the bot
     */
    private String logs() throws IOException {
        StringBuilder text = new StringBuilder(Files.readString(this.bot.folder().resolve("console.txt")));
        try (Stream<Path> files = Files.walk(this.bot.folder().resolve("logs"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                text.append(Files.readString(file));
            }
        }
        return text.toString();
    }

    /**
     * The restart check's ID does not open other scripts to a user without their section
     */
    @Test
    void checksScriptsSentWithTheRestartCheckId() throws IOException, InterruptedException {
        PanelSocket user = this.users.get("itnone");
        user.post(new JSONObject().put("socket_event", "restart-bot-check").put("script", "./commands/customCommands.js")
                .put("args", new JSONObject().put("args", new JSONArray().put("itarg")).put("arguments", "itarg")).put("section", "commands"));
        assertDenied(user.waitFor(m -> isReply(m, "restart-bot-check"), REPLY), "itnone");
    }
}
