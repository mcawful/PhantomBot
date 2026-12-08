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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/**
 * Sends every path in {@code routes/paths.txt} with every method and every kind of credentials, and compares the answers with
 * {@code routes/expected.tsv}, which was recorded from the bot before the web pages were rewritten
 * <p>
 * Each line of the table is one method and path, the kinds of credentials that got the same answer, and that answer: the status, the
 * response headers (dates and file times left out) and the body's length, digest and start. Tokens, the port and dates are replaced by
 * names, and line breaks in a body made {@code \n}, before anything is compared. The answers of this run are always written to
 * {@code build/routes/actual.tsv}; to record the table again, copy that file over
 * {@code src/integrationTest/resources/routes/expected.tsv}
 *
 * @author mcawful
 */
class RoutesParityIT {

    private static final List<String> METHODS = List.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS");
    /**
     * The origin every request is sent with, so the table also shows where the bot allows other origins
     */
    private static final String ORIGIN = "http://origin.test";
    /**
     * A made-up API password; the bot has no chat login, so it accepts none
     */
    private static final String API_PASSWORD = "madeUpApiPass123";
    /**
     * Headers whose values change from run to run, recorded only as present
     */
    private static final List<String> PRESENT_ONLY = List.of("date", "expires", "last-modified", "etag");
    private static final Pattern SETUP_TOKEN = Pattern.compile("Password for Setup Login: (\\S+)");
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final Pattern LANG_LIST = Pattern.compile("^/(get-)?lang");
    private static final Pattern CHALLENGE = Pattern.compile("\"challenge\":\"[^\"]*\"");
    private static final int TIMEOUT_MILLIS = 15000;

    private ThrowawayBot bot;
    private final Map<String, String> secrets = new LinkedHashMap<>();
    private String setupToken;
    private int setupTokens;
    private String broadcasterToken;
    private String dashboardDigest;
    private String playerDigest;

    /**
     * Runs every request and compares the table
     *
     * @throws IOException if the bot does not start or a request fails
     * @throws InterruptedException if interrupted
     */
    @Test
    void answersAsRecorded() throws IOException, InterruptedException {
        List<String> paths = Files.readAllLines(Paths.get("src", "integrationTest", "resources", "routes", "paths.txt"), StandardCharsets.UTF_8)
                .stream().filter(line -> line.startsWith("/")).toList();
        List<String> expected = Files.readAllLines(Paths.get("src", "integrationTest", "resources", "routes", "expected.tsv"),
                StandardCharsets.UTF_8);
        List<String> actual = new ArrayList<>();

        try (ThrowawayBot started = ThrowawayBot.start(Map.of())) {
            this.bot = started;
            this.prepare();
            for (String path : paths) {
                for (String method : METHODS) {
                    Map<String, List<String>> answers = new LinkedHashMap<>();
                    for (String kind : this.kinds()) {
                        answers.computeIfAbsent(this.send(method, path, kind), k -> new ArrayList<>()).add(kind);
                    }
                    answers.forEach((answer, kinds) -> actual.add(method + " " + path + "\t" + String.join(",", kinds) + "\t" + answer));
                }
            }
        }

        Path out = Paths.get("build", "routes", "actual.tsv");
        Files.createDirectories(out.getParent());
        Files.writeString(out, String.join("\n", actual) + "\n", StandardCharsets.UTF_8);

        List<String> differences = new ArrayList<>();
        for (String line : actual) {
            if (!expected.contains(line)) {
                differences.add("+ " + line);
            }
        }
        for (String line : expected) {
            if (!actual.contains(line)) {
                differences.add("- " + line);
            }
        }
        assertTrue(differences.isEmpty(), differences.size() + " lines differ from routes/expected.tsv (this run is in " + out
                + "):\n" + String.join("\n", differences.subList(0, Math.min(differences.size(), 60))));
        assertEquals(expected.size(), actual.size(), "Lines");
    }

    /**
     * Makes the credentials: a setup token, a broadcaster token, and two database panel users, one with only the dashboard and one with
     * the Song Requests player
     */
    private void prepare() throws IOException, InterruptedException {
        this.secret(ThrowawayBot.PANEL_PASSWORD, "panelpassword");
        this.secret(ThrowawayBot.panelPasswordDigest(), "panelpassword-sha256");
        this.secret(Base64.getEncoder().encodeToString((ThrowawayBot.PANEL_USER + ":" + ThrowawayBot.panelPasswordDigest())
                .getBytes(StandardCharsets.UTF_8)), "panellogin");
        this.secret(ThrowawayBot.WEBAUTH, "webauth");
        this.secret(ThrowawayBot.WEBAUTHRO, "webauthro");
        this.secret(ThrowawayBot.YTAUTH, "ytauth");
        this.secret(ThrowawayBot.YTAUTHRO, "ytauthro");
        this.secret(API_PASSWORD, "apipassword");
        this.secret(this.bot.folder().toAbsolutePath().toString(), "folder");
        this.secret(this.bot.folder().toAbsolutePath().toString().replace('\\', '/'), "folder");

        try (PanelSocket admin = PanelSocket.open(this.bot, ThrowawayBot.WEBAUTH)) {
            this.dashboardDigest = this.addUser(admin, "dbdashboard", PanelUsersIT.permissions("dashboard", PanelUsersIT.READ));
            this.playerDigest = this.addUser(admin, "dbplayer", PanelUsersIT.permissions("youtube player", PanelUsersIT.FULL));
        }
        this.broadcasterToken = this.secret(this.rotateBroadcasterToken(), "broadcastertoken");
        this.refreshSetupToken();
        if (this.setupToken == null) {
            this.send("GET", "/setup/", "none");
            this.refreshSetupToken();
        }
    }

    private String addUser(PanelSocket admin, String name, String permissions) throws IOException, InterruptedException {
        JSONObject result = PanelUsersIT.add(admin, name, true, false, permissions);
        assertTrue(result.has("success"), result.toString());
        String password = this.secret(result.getString("success"), "userpassword");
        return this.secret(ThrowawayBot.sha256(password), "userpassword-sha256");
    }

    private String rotateBroadcasterToken() throws IOException {
        Response response = this.request("GET", "/oauth/resetbroadcastertoken", Map.of("Authorization", PanelUsersIT.basic(
                ThrowawayBot.PANEL_USER, ThrowawayBot.panelPasswordDigest())));
        assertEquals(200, response.status, "Broadcaster token");
        return new String(response.body, StandardCharsets.UTF_8);
    }

    /**
     * Reads the newest setup token from the console; a refused Bot Setup request prints a new one before it answers
     */
    private void refreshSetupToken() {
        Matcher matcher = SETUP_TOKEN.matcher(this.bot.console());
        int count = 0;
        String token = null;
        while (matcher.find()) {
            count++;
            token = matcher.group(1);
        }
        if (count != this.setupTokens) {
            this.setupTokens = count;
            this.setupToken = token;
            this.secret(token, "setuptoken");
            this.secret(ThrowawayBot.sha256(token), "setuptoken-sha256");
        }
    }

    private List<String> kinds() {
        return List.of("none", "basic", "cookie", "webauth", "webauthquery", "webauthro", "password", "setuptoken", "broadcastertoken",
                "dbdashboard", "dbplayer");
    }

    /**
     * Sends one request with one kind of credentials and returns its answer as a table line
     */
    private String send(String method, String path, String kind) throws IOException {
        Map<String, String> headers = new LinkedHashMap<>();
        String target = path;
        switch (kind) {
            case "basic" -> headers.put("Authorization", PanelUsersIT.basic(ThrowawayBot.PANEL_USER, ThrowawayBot.panelPasswordDigest()));
            case "cookie" -> headers.put("Cookie", "panellogin=" + Base64.getEncoder().encodeToString(
                    (ThrowawayBot.PANEL_USER + ":" + ThrowawayBot.panelPasswordDigest()).getBytes(StandardCharsets.UTF_8)));
            case "webauth" -> headers.put("webauth", ThrowawayBot.WEBAUTH);
            case "webauthquery" -> target = path + (path.contains("?") ? "&" : "?") + "webauth=" + ThrowawayBot.WEBAUTH;
            case "webauthro" -> headers.put("webauth", ThrowawayBot.WEBAUTHRO);
            case "password" -> headers.put("password", API_PASSWORD);
            case "setuptoken" -> {
                this.refreshSetupToken();
                headers.put("Authorization", PanelUsersIT.basic("Token", ThrowawayBot.sha256(this.setupToken)));
            }
            case "broadcastertoken" -> headers.put("Authorization", PanelUsersIT.basic("broadcaster", ThrowawayBot.sha256(this.broadcasterToken)));
            case "dbdashboard" -> headers.put("Authorization", PanelUsersIT.basic("dbdashboard", this.dashboardDigest));
            case "dbplayer" -> headers.put("Authorization", PanelUsersIT.basic("dbplayer", this.playerDigest));
            default -> {
            }
        }

        Response response = this.request(method, target, headers);
        if (path.startsWith("/oauth/resetbroadcastertoken") && response.status == 200 && "GET".equals(method)) {
            // The answer is the new broadcaster token
            this.broadcasterToken = this.secret(new String(response.body, StandardCharsets.UTF_8), "broadcastertoken");
        }
        return this.describe(path, response);
    }

    /**
     * Turns an answer into the part of a table line after the kinds
     */
    private String describe(String path, Response response) {
        Map<String, String> headers = new TreeMap<>();
        response.headers.forEach((name, values) -> {
            if (PRESENT_ONLY.contains(name)) {
                headers.put(name, "*");
            } else if (name.equals("set-cookie")) {
                List<String> cookies = new ArrayList<>();
                for (String cookie : values) {
                    int eq = cookie.indexOf('=');
                    int semi = cookie.indexOf(';');
                    String value = cookie.substring(eq + 1, semi < 0 ? cookie.length() : semi);
                    cookies.add(cookie.substring(0, eq + 1) + (value.isEmpty() ? "" : "<value>") + (semi < 0 ? "" : cookie.substring(semi)));
                }
                headers.put(name, String.join(" | ", cookies));
            } else if (!name.equals("content-length")) {
                headers.put(name, this.mask(String.join(" | ", values)));
            }
        });
        StringBuilder text = new StringBuilder();
        headers.forEach((name, value) -> text.append(text.length() == 0 ? "" : "; ").append(name).append('=').append(value));

        String body;
        if (path.startsWith("/logs")) {
            // The log files and their listing change with what the bot logged
            body = "(log)";
        } else {
            // Text files are checked out with CRLF on Windows and LF elsewhere
            String masked = this.mask(new String(response.body, StandardCharsets.UTF_8)).replace("\r\n", "\n");
            if (LANG_LIST.matcher(path).find()) {
                // The language file list comes in the file system's order
                masked = String.join("\n", masked.lines().sorted().toList());
            }
            String start = masked.length() > 60 ? masked.substring(0, 60) : masked;
            // Without spaces at the end of the line, as for an empty body
            body = (masked.length() + " " + ThrowawayBot.sha256(masked).substring(0, 12) + " "
                    + start.replace("\\", "\\\\").replace("\t", "\\t").replace("\r", "\\r").replace("\n", "\\n")).stripTrailing();
        }
        return response.status + "\t" + text + "\t" + body;
    }

    /**
     * Replaces the tokens, the port, the folder and dates in a text by names
     */
    private String mask(String text) {
        String masked = text.replace(Integer.toString(this.bot.port()), "{port}");
        for (Map.Entry<String, String> secret : this.secrets.entrySet()) {
            masked = masked.replace(secret.getKey(), "{" + secret.getValue() + "}");
        }
        masked = masked.replace("\\\\", "/").replace('\\', '/');
        masked = DATE.matcher(masked).replaceAll("{date}");
        return CHALLENGE.matcher(masked).replaceAll("\"challenge\":\"{challenge}\"");
    }

    private String secret(String value, String name) {
        if (value != null && !value.isEmpty()) {
            this.secrets.put(value, name);
        }
        return value;
    }

    /**
     * Sends a request over a plain socket, as written, and reads the whole answer
     */
    private Response request(String method, String target, Map<String, String> headers) throws IOException {
        StringBuilder request = new StringBuilder();
        request.append(method).append(' ').append(target).append(" HTTP/1.1\r\n");
        request.append("Host: 127.0.0.1:").append(this.bot.port()).append("\r\n");
        request.append("Origin: ").append(ORIGIN).append("\r\n");
        request.append("Connection: close\r\n");
        headers.forEach((name, value) -> request.append(name).append(": ").append(value).append("\r\n"));
        if (List.of("POST", "PUT", "PATCH").contains(method)) {
            request.append("Content-Length: 0\r\n");
        }
        request.append("\r\n");

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", this.bot.port()), TIMEOUT_MILLIS);
            socket.setSoTimeout(TIMEOUT_MILLIS);
            OutputStream out = socket.getOutputStream();
            out.write(request.toString().getBytes(StandardCharsets.UTF_8));
            out.flush();
            InputStream in = socket.getInputStream();
            byte[] buffer = new byte[8192];
            try {
                int read;
                while ((read = in.read(buffer)) >= 0) {
                    bytes.write(buffer, 0, read);
                    if ("HEAD".equals(method) && headerEnd(bytes.toByteArray()) >= 0) {
                        break;
                    }
                }
            } catch (SocketTimeoutException ex) {
                if (headerEnd(bytes.toByteArray()) < 0) {
                    throw ex;
                }
            }
        }
        return Response.parse(bytes.toByteArray(), "HEAD".equals(method));
    }

    private static int headerEnd(byte[] data) {
        for (int i = 0; i + 3 < data.length; i++) {
            if (data[i] == '\r' && data[i + 1] == '\n' && data[i + 2] == '\r' && data[i + 3] == '\n') {
                return i;
            }
        }
        return -1;
    }

    /**
     * A parsed answer: the status, the headers by lowercase name, and the body with any chunked encoding removed
     */
    private record Response(int status, Map<String, List<String>> headers, byte[] body) {

        static Response parse(byte[] data, boolean head) throws IOException {
            int end = headerEnd(data);
            if (end < 0) {
                throw new IOException("No complete answer: " + new String(data, StandardCharsets.ISO_8859_1));
            }
            String[] lines = new String(data, 0, end, StandardCharsets.ISO_8859_1).split("\r\n");
            int status = Integer.parseInt(lines[0].split(" ")[1]);
            Map<String, List<String>> headers = new TreeMap<>();
            for (int i = 1; i < lines.length; i++) {
                int colon = lines[i].indexOf(':');
                headers.computeIfAbsent(lines[i].substring(0, colon).trim().toLowerCase(Locale.ROOT), k -> new ArrayList<>())
                        .add(lines[i].substring(colon + 1).trim());
            }
            byte[] body = head ? new byte[0] : java.util.Arrays.copyOfRange(data, end + 4, data.length);
            if (!head && headers.getOrDefault("transfer-encoding", List.of()).contains("chunked")) {
                body = dechunk(body);
            }
            return new Response(status, headers, body);
        }

        private static byte[] dechunk(byte[] data) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int i = 0;
            while (i < data.length) {
                int lineEnd = i;
                while (lineEnd + 1 < data.length && !(data[lineEnd] == '\r' && data[lineEnd + 1] == '\n')) {
                    lineEnd++;
                }
                String size = new String(data, i, lineEnd - i, StandardCharsets.ISO_8859_1).split(";")[0].trim();
                if (size.isEmpty()) {
                    break;
                }
                int length = Integer.parseInt(size, 16);
                if (length == 0) {
                    break;
                }
                out.write(data, lineEnd + 2, Math.min(length, data.length - lineEnd - 2));
                i = lineEnd + 2 + length + 2;
            }
            return out.toByteArray();
        }
    }
}
