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
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks the database reads and writes of the API ({@code /dbquery}, {@code /inistore}) and of the panel socket: their answers,
 * the tables they refuse, the read-only token, and a database panel user's sections
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DatabaseReadsIT {

    private static final String TABLE = "itorder";
    private static final Duration REPLY = Duration.ofSeconds(10);
    private static final Duration SILENCE = Duration.ofMillis(1500);

    private ThrowawayBot bot;
    private PanelSocket admin;

    @BeforeAll
    void startBot() throws IOException, InterruptedException {
        this.bot = ThrowawayBot.start(Map.of());
        this.admin = PanelSocket.open(this.bot, ThrowawayBot.WEBAUTH);
        this.update(TABLE, "a", "3");
        this.update(TABLE, "b", "10");
        this.update(TABLE, "c", "2");
        this.update("quotes", "0", "first");
        this.update("commandtoken", "!cmd", "made-up-token");
        this.update("apisecrets", "made", "made-up-secret");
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

    private void update(String table, String key, String value) throws IOException, InterruptedException {
        assertEquals("{\"query_id\":\"u\"}", this.admin.send(new JSONObject().put("dbupdate", "u")
                .put("update", new JSONObject().put("table", table).put("key", key).put("value", value)), REPLY).toString());
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return this.bot.client().send(HttpRequest.newBuilder(this.bot.uri(path)).header("webauth", ThrowawayBot.WEBAUTH)
                .timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static Stream<Arguments> dbQueries() {
        String t = "{\"table\":{\"table_name\":\"" + TABLE + "\",";
        return Stream.of(
                Arguments.of("/dbquery?getKeys=true", 400, "{\"error\":\"table not provided\"}"),
                Arguments.of("/dbquery?table=commandtoken&getKeys=true", 400, "{\"error\":\"table not allowed\"}"),
                Arguments.of("/dbquery?table=ApiSecrets&getAllRows=true", 400, "{\"error\":\"table not allowed\"}"),
                Arguments.of("/dbquery?table=phantombot_apisecrets&getAllRows=true", 400, "{\"error\":\"table not allowed\"}"),
                Arguments.of("/dbquery?table=PhantomBot_CommandToken&getKeys=true", 400, "{\"error\":\"table not allowed\"}"),
                Arguments.of("/dbquery?table=" + TABLE + "&tableExists=true", 200, t + "\"exists\":true}}"),
                Arguments.of("/dbquery?table=itnothing&tableExists=true", 200, "{\"table\":{\"table_name\":\"itnothing\",\"exists\":false}}"),
                Arguments.of("/dbquery?table=itnothing&getKeys=true", 400, "{\"error\":\"table does not exist\"}"),
                Arguments.of("/dbquery?table=" + TABLE + "&keyExists=", 400, "{\"error\":\"key not provided\"}"),
                Arguments.of("/dbquery?table=" + TABLE + "&keyExists=a", 200, t + "\"key\":\"a\",\"keyExists\":true}}"),
                Arguments.of("/dbquery?table=" + TABLE + "&keyExists=z", 200, t + "\"key\":\"z\",\"keyExists\":false}}"),
                Arguments.of("/dbquery?table=" + TABLE + "&getData=", 400, "{\"error\":\"key not provided\"}"),
                Arguments.of("/dbquery?table=" + TABLE + "&getData=b", 200, t + "\"key\":\"b\",\"value\":\"10\"}}"),
                Arguments.of("/dbquery?table=" + TABLE + "&getData=z", 200, t + "\"key\":\"z\",\"value\":null}}"),
                Arguments.of("/dbquery?table=" + TABLE + "&getSortedRows=true", 200, t + "\"results\":[{\"key\":\"c\",\"value\":\"2\"},"
                        + "{\"key\":\"b\",\"value\":\"10\"},{\"key\":\"a\",\"value\":\"3\"}]}}"),
                Arguments.of("/dbquery?table=" + TABLE + "&getSortedRows=true&order=ASC&limit=2&offset=1", 200, t
                        + "\"results\":[{\"key\":\"b\",\"value\":\"10\"},{\"key\":\"c\",\"value\":\"2\"}]}}"),
                Arguments.of("/dbquery?table=" + TABLE + "&getSortedRowsByValue=true", 200, t + "\"results\":[{\"key\":\"a\",\"value\":\"3\"},"
                        + "{\"key\":\"c\",\"value\":\"2\"},{\"key\":\"b\",\"value\":\"10\"}]}}"),
                Arguments.of("/dbquery?table=" + TABLE, 400, "{\"error\":\"malformed request\"}")
        );
    }

    /**
     * Sends a {@code /dbquery} request and checks the status and the whole body
     *
     * @param path the path and query
     * @param status the expected status
     * @param body the expected body
     * @throws IOException if the request fails
     * @throws InterruptedException if interrupted
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("dbQueries")
    void answersDbQuery(String path, int status, String body) throws IOException, InterruptedException {
        HttpResponse<String> response = this.get(path);
        assertEquals(status, response.statusCode(), path);
        assertEquals(body, response.body(), path);
    }

    /**
     * The key list and all rows hold every key, in the datastore's order
     */
    @Test
    void listsKeysAndRows() throws IOException, InterruptedException {
        JSONObject keys = new JSONObject(this.get("/dbquery?table=" + TABLE + "&getKeys=true").body()).getJSONObject("table");
        assertJson("[{\"key\":\"a\"},{\"key\":\"b\"},{\"key\":\"c\"}]", sorted(keys.getJSONArray("keylist")));
        JSONObject rows = new JSONObject(this.get("/dbquery?table=" + TABLE + "&getAllRows=true").body()).getJSONObject("table");
        assertJson("[{\"key\":\"a\",\"value\":\"3\"},{\"key\":\"b\",\"value\":\"10\"},{\"key\":\"c\",\"value\":\"2\"}]", sorted(rows.getJSONArray("results")));
    }

    /**
     * {@code /inistore} sends a table as lines of {@code key=value}
     */
    @Test
    void sendsIniStore() throws IOException, InterruptedException {
        HttpResponse<String> response = this.get("/inistore/" + TABLE + ".ini");
        assertEquals(200, response.statusCode());
        List<String> lines = new ArrayList<>(Arrays.asList(response.body().split("\r\n", -1)));
        assertEquals("", lines.remove(0), "The text starts with a line break");
        assertEquals("[a=3, b=10, c=2]", new TreeSet<>(lines).toString());
    }

    private static Stream<String> blockedIniStores() {
        return Stream.of("/inistore/apisecrets.ini", "/inistore/CommandToken.ini", "/inistore/phantombot_apisecrets.ini", "/inistore/api.inisecrets",
                "/inistore/commandtoken");
    }

    /**
     * {@code /inistore} answers a blocked table as {@code /dbquery} does, in any letter case, with or without the prefix or {@code .ini}
     *
     * @param path the path
     * @throws IOException if the request fails
     * @throws InterruptedException if interrupted
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("blockedIniStores")
    void refusesBlockedIniStores(String path) throws IOException, InterruptedException {
        HttpResponse<String> response = this.get(path);
        assertEquals(400, response.statusCode(), path);
        assertEquals("{\"error\":\"table not allowed\"}", response.body(), path);
    }

    private static JSONArray sorted(JSONArray array) {
        List<JSONObject> items = new ArrayList<>();
        array.forEach(o -> items.add((JSONObject) o));
        items.sort(Comparator.comparing(o -> o.getString("key")));
        return new JSONArray(items);
    }

    /**
     * Compares JSON by content, since the bot's JSON objects have no fixed key order
     *
     * @param expected the expected JSON text
     * @param actual the JSON object or array that was sent
     */
    private static void assertJson(String expected, Object actual) {
        Object want = expected.startsWith("[") ? new JSONArray(expected) : new JSONObject(expected);
        boolean same = want instanceof JSONArray array ? array.similar(actual) : ((JSONObject) want).similar(actual);
        assertTrue(same, "expected: " + expected + " but was: " + actual);
    }

    private static JSONObject query(String key, String id, Object query) {
        return new JSONObject().put(key, id).put("query", query);
    }

    private static JSONObject ordered(String table) {
        return new JSONObject().put("table", table).put("limit", "10").put("offset", "0").put("order", "DESC");
    }

    private JSONObject reply(PanelSocket panel, JSONObject frame) throws IOException, InterruptedException {
        JSONObject answer = panel.send(frame, REPLY);
        assertNotNull(answer, "No reply to " + frame);
        return answer;
    }

    /**
     * The panel's six query keys answer the read/write token with the rows; a blocked table and the empty entries of a list are
     * skipped
     */
    @Test
    void answersPanelQueries() throws IOException, InterruptedException {
        assertJson("{\"query_id\":\"q\",\"results\":{\"table\":\"" + TABLE + "\",\"a\":\"3\",\"value\":\"3\"}}",
                this.reply(this.admin, query("dbquery", "q", new JSONObject().put("table", TABLE).put("key", "a"))));
        assertJson("{\"query_id\":\"q\",\"results\":{\"table\":\"" + TABLE + "\",\"z\":null,\"value\":null}}",
                this.reply(this.admin, query("dbquery", "q", new JSONObject().put("table", TABLE).put("key", "z"))));

        JSONObject keys = this.reply(this.admin, query("dbkeys", "k", new JSONObject().put("table", TABLE)));
        assertEquals("k", keys.getString("query_id"));
        assertJson("[" + row("a", "3") + "," + row("b", "10") + "," + row("c", "2") + "]", sorted(keys.getJSONArray("results")));

        JSONObject list = this.reply(this.admin, query("dbkeyslist", "l", new JSONArray().put(new JSONObject().put("table", TABLE))
                .put(new JSONObject().put("table", "CommandToken")).put(new JSONObject().put("table", "apisecrets"))
                .put(new JSONObject().put("table", "phantombot_apisecrets")).put(new JSONObject().put("x", 1))));
        assertJson("[" + row("a", "3") + "," + row("b", "10") + "," + row("c", "2") + "]", sorted(list.getJSONArray("results")));

        assertJson("{\"query_id\":\"o\",\"results\":[" + row("c", "2") + "," + row("b", "10") + "," + row("a", "3") + "]}",
                this.reply(this.admin, query("dbkeysbyorder", "o", ordered(TABLE))));
        assertJson("{\"query_id\":\"v\",\"results\":[" + row("b", "10") + "," + row("a", "3") + "," + row("c", "2") + "]}",
                this.reply(this.admin, query("dbvaluesbyorder", "v", ordered(TABLE).put("number", "true"))));
        assertJson("{\"query_id\":\"v\",\"results\":[" + row("a", "3") + "," + row("c", "2") + "," + row("b", "10") + "]}",
                this.reply(this.admin, query("dbvaluesbyorder", "v", ordered(TABLE).put("number", "false"))));
        assertJson("{\"query_id\":\"s\",\"results\":[" + row("b", "10") + "]}",
                this.reply(this.admin, query("dbkeyssearch", "s", ordered(TABLE).put("key", "b"))));
    }

    private static String row(String key, String value) {
        return "{\"table\":\"" + TABLE + "\",\"key\":\"" + key + "\",\"value\":\"" + value + "\"}";
    }

    private static Stream<Arguments> blockedQueries() {
        return Stream.of("commandtoken", "CommandToken", "apisecrets", "APISECRETS", "phantombot_commandtoken", "PHANTOMBOT_ApiSecrets").flatMap(table -> Stream.of(
                Arguments.of(table, query("dbquery", "b", new JSONObject().put("table", table).put("key", "!cmd"))),
                Arguments.of(table, query("dbkeys", "b", new JSONObject().put("table", table))),
                Arguments.of(table, query("dbkeysbyorder", "b", ordered(table))),
                Arguments.of(table, query("dbvaluesbyorder", "b", ordered(table).put("number", "false"))),
                Arguments.of(table, query("dbkeyssearch", "b", ordered(table).put("key", "m")))));
    }

    /**
     * A blocked table gets no answer on any panel query key, in any letter case, with or without the datastore's prefix
     *
     * @param table the table name
     * @param frame the request
     */
    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("blockedQueries")
    void refusesBlockedTables(String table, JSONObject frame) throws IOException, InterruptedException {
        assertNull(this.admin.send(frame, SILENCE), "Answered " + frame);
    }

    private static Stream<JSONObject> allQueries() {
        return Stream.of(query("dbquery", "r", new JSONObject().put("table", TABLE).put("key", "a")),
                query("dbkeys", "r", new JSONObject().put("table", TABLE)),
                query("dbkeyslist", "r", new JSONArray().put(new JSONObject().put("table", TABLE))),
                query("dbkeysbyorder", "r", ordered(TABLE)),
                query("dbvaluesbyorder", "r", ordered(TABLE).put("number", "true")),
                query("dbkeyssearch", "r", ordered(TABLE).put("key", "a")));
    }

    /**
     * The read-only token gets no answer on the panel query keys, and an empty list from {@code dbkeyslist}
     *
     * @param frame the request
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("allQueries")
    void ignoresTheReadOnlyToken(JSONObject frame) throws IOException, InterruptedException {
        try (PanelSocket readOnly = PanelSocket.open(this.bot, ThrowawayBot.WEBAUTHRO)) {
            JSONObject answer = readOnly.send(frame, SILENCE);
            if (frame.has("dbkeyslist")) {
                assertJson("{\"query_id\":\"r\",\"results\":[]}", answer);
            } else {
                assertNull(answer, "Answered " + frame);
            }
        }
    }

    /**
     * The panel's write keys answer with the query ID and change the value
     */
    @Test
    void writes() throws IOException, InterruptedException {
        JSONObject incr = new JSONObject().put("table", TABLE).put("key", "w").put("value", "5");
        assertEquals("{\"query_id\":\"i\"}", this.reply(this.admin, new JSONObject().put("dbincr", "i").put("incr", incr)).toString());
        assertEquals("{\"query_id\":\"d\"}", this.reply(this.admin, new JSONObject().put("dbdecr", "d")
                .put("decr", new JSONObject().put("table", TABLE).put("key", "w").put("value", "2"))).toString());
        assertEquals("3", this.reply(this.admin, query("dbquery", "q", new JSONObject().put("table", TABLE).put("key", "w")))
                .getJSONObject("results").getString("value"));
        assertEquals("{\"query_id\":\"x\"}", this.reply(this.admin, new JSONObject().put("dbdelkey", "x")
                .put("delkey", new JSONObject().put("table", TABLE).put("key", "w"))).toString());
        assertJson("{\"query_id\":\"q\",\"results\":{\"table\":\"" + TABLE + "\",\"w\":null,\"value\":null}}",
                this.reply(this.admin, query("dbquery", "q", new JSONObject().put("table", TABLE).put("key", "w"))));
    }

    private static void assertDenied(JSONObject answer) {
        assertNotNull(answer, "No answer");
        assertEquals("notification", answer.getString("query_id"), answer.toString());
        assertEquals("permission", answer.getJSONObject("results").getString("type"), answer.toString());
        assertEquals("Permissions error", answer.getJSONObject("results").getString("title"), answer.toString());
    }

    /**
     * A database panel user reads the tables of its sections and is refused the others; a list stops at the first refused table
     */
    @Test
    void appliesPanelUserSections() throws IOException, InterruptedException {
        String quotes = ThrowawayBot.sha256(PanelUsersIT.add(this.admin, "quotereader", true, false,
                PanelUsersIT.permissions("quotes", PanelUsersIT.READ)).getString("success"));
        try (PanelSocket user = PanelSocket.open(this.bot, "", Map.of("Authorization", PanelUsersIT.basic("quotereader", quotes)))) {
            assertEquals("first", this.reply(user, query("dbquery", "q", new JSONObject().put("table", "quotes").put("key", "0")))
                    .getJSONObject("results").getString("value"));
            assertDenied(user.send(new JSONObject().put("dbupdate", "u")
                    .put("update", new JSONObject().put("table", "quotes").put("key", "1").put("value", "x")), REPLY));
            assertDenied(user.send(query("dbquery", "q", new JSONObject().put("table", TABLE).put("key", "a")), REPLY));
            JSONObject list = user.send(query("dbkeyslist", "l", new JSONArray().put(new JSONObject().put("table", "quotes"))
                    .put(new JSONObject().put("table", TABLE))), REPLY);
            assertDenied(list);
            assertNull(user.waitFor("l", SILENCE), "Rows were sent after the refusal");
        }
    }
}
