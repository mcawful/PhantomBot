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

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * A bot started from the built {@code PhantomBot.jar} in a temporary folder, with made-up credentials and no Twitch login. It
 * serves its web pages and websockets, but never joins a channel
 *
 * @author mcawful
 */
final class ThrowawayBot implements AutoCloseable {

    /**
     * The panel login name
     */
    static final String PANEL_USER = "admin";
    /**
     * The panel password, made up for the tests
     */
    static final String PANEL_PASSWORD = "madeUpPass123";
    /**
     * The read/write websocket and API token, made up for the tests
     */
    static final String WEBAUTH = "madeUpRwTok123";
    /**
     * The read-only websocket token, made up for the tests
     */
    static final String WEBAUTHRO = "madeUpRoTok123";
    /**
     * The Song Requests player token, made up for the tests
     */
    static final String YTAUTH = "madeUpYtTok123";
    /**
     * The read-only Song Requests player token, made up for the tests
     */
    static final String YTAUTHRO = "madeUpYtRoTok123";

    private static final Duration START_TIMEOUT = Duration.ofSeconds(90);
    private static final Duration STOP_TIMEOUT = Duration.ofSeconds(60);
    private static final Duration CONSOLE_TIMEOUT = Duration.ofSeconds(20);
    /**
     * The console line a bot with no channel prints once its web server has started, or would have
     */
    private static final String NO_CHANNEL_LINE = "Channel to join is not set";

    private final Path folder;
    private final int port;
    private final boolean https;
    private final boolean web;
    private final Map<String, String> environment = new LinkedHashMap<>();
    private final HttpClient client;
    private Process process;

    private ThrowawayBot(Path folder, int port, boolean https, boolean web) {
        this.folder = folder;
        this.port = port;
        this.https = https;
        this.web = web;
        this.client = httpClient();
    }

    /**
     * Builds a bot folder and starts the bot in it
     *
     * @param properties extra lines for {@code botlogin.txt}, such as {@code usehttps} or {@code datastore}
     * @return the running bot
     * @throws IOException if the folder can not be built or the bot does not start
     * @throws InterruptedException if interrupted while waiting for the bot
     */
    static ThrowawayBot start(Map<String, String> properties) throws IOException, InterruptedException {
        return start(properties, Map.of());
    }

    /**
     * Builds a bot folder and starts the bot in it with environment variables
     *
     * @param properties extra lines for {@code botlogin.txt}, such as {@code usehttps} or {@code datastore}
     * @param environment environment variables for the bot, such as {@code PHANTOMBOT_LOGTIMEZONE}
     * @return the running bot
     * @throws IOException if the folder can not be built or the bot does not start
     * @throws InterruptedException if interrupted while waiting for the bot
     */
    static ThrowawayBot start(Map<String, String> properties, Map<String, String> environment) throws IOException, InterruptedException {
        ThrowawayBot bot = prepare(properties);
        bot.environment.putAll(environment);
        try {
            bot.start();
        } catch (IOException | InterruptedException | RuntimeException ex) {
            bot.close();
            throw ex;
        }
        return bot;
    }

    /**
     * Builds a bot folder without starting the bot, for a test that starts it with {@link #launch()}
     *
     * @param properties extra lines for {@code botlogin.txt}, such as {@code usehttps} or {@code datastore}
     * @return the bot, not started; close it to delete its folder
     * @throws IOException if the folder can not be built
     */
    static ThrowawayBot prepare(Map<String, String> properties) throws IOException {
        Path folder = Files.createTempDirectory("phantombot-it-");
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }

        Path jar = Paths.get(System.getProperty("phantombot.jar"));
        Files.copy(jar, folder.resolve("PhantomBot.jar"));
        Path lib = Files.createDirectory(folder.resolve("lib"));
        for (String library : System.getProperty("phantombot.lib").split(File.pathSeparator)) {
            Path from = Paths.get(library);
            linkOrCopy(from, lib.resolve(from.getFileName()));
        }
        // The older H2 versions that upgrade an old database, named as in the built bot
        Path libExtra = Files.createDirectory(folder.resolve("lib.extra"));
        for (String library : System.getProperty("phantombot.libextra").split(File.pathSeparator)) {
            Path from = Paths.get(library);
            linkOrCopy(from, libExtra.resolve(from.getFileName()));
        }
        Files.copy(Paths.get("resources", "java.opt"), folder.resolve("java.opt"));
        copyFolder(Paths.get("resources", "web"), folder.resolve("web"));
        copyFolder(Paths.get("resources", "addons"), folder.resolve("addons"));
        // Stored with LF; a Windows checkout has CRLF, which changes the pages that cut the text, such as ?marquee
        toLf(folder.resolve("addons"));
        copyFolder(Paths.get("resources", "config"), folder.resolve("config"));
        copyFolder(Paths.get("javascript-source"), folder.resolve("scripts"));

        Map<String, String> login = new LinkedHashMap<>();
        login.put("baseport", Integer.toString(port));
        login.put("usehttps", "false");
        login.put("paneluser", PANEL_USER);
        login.put("panelpassword", PANEL_PASSWORD);
        login.put("webauth", WEBAUTH);
        login.put("webauthro", WEBAUTHRO);
        login.put("ytauth", YTAUTH);
        login.put("ytauthro", YTAUTHRO);
        login.putAll(properties);
        StringBuilder text = new StringBuilder();
        login.forEach((key, value) -> text.append(key).append('=').append(value).append('\n'));
        Files.writeString(folder.resolve("config").resolve("botlogin.txt"), text.toString(), StandardCharsets.UTF_8);

        return new ThrowawayBot(folder, port, Boolean.parseBoolean(login.get("usehttps")), !"false".equalsIgnoreCase(login.get("webenable")));
    }

    /**
     * Starts the bot in its folder, with the JVM options in {@code java.opt} as the launch scripts do, and waits until its web
     * server answers; with {@code webenable=false}, until it prints {@link #NO_CHANNEL_LINE}
     *
     * @throws IOException if the bot can not be started or does not answer in time
     * @throws InterruptedException if interrupted while waiting
     */
    void start() throws IOException, InterruptedException {
        this.launch();

        long deadline = System.nanoTime() + START_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            if (!this.process.isAlive()) {
                throw new IOException("The bot exited with " + this.process.exitValue() + " while starting\n" + this.consoleTail());
            }
            if (!this.web) {
                if (this.console().contains(NO_CHANNEL_LINE)) {
                    return;
                }
                Thread.sleep(250);
                continue;
            }
            try {
                HttpResponse<Void> response = this.client.send(HttpRequest.newBuilder(this.uri("/presence"))
                        .timeout(Duration.ofSeconds(2)).build(), HttpResponse.BodyHandlers.discarding());
                if (response.statusCode() == 200) {
                    return;
                }
            } catch (IOException ex) {
                // Not listening yet
            }
            Thread.sleep(250);
        }
        throw new IOException("The bot did not answer on /presence within " + START_TIMEOUT.toSeconds() + " seconds\n" + this.consoleTail());
    }

    /**
     * Starts the bot in its folder, with the JVM options in {@code java.opt} as the launch scripts do, without waiting for it
     *
     * @throws IOException if the bot can not be started
     */
    void launch() throws IOException {
        String java = ProcessHandle.current().info().command().orElse("java");
        ProcessBuilder builder = new ProcessBuilder(java, "@java.opt", "-Dinteractive", "-jar", "PhantomBot.jar")
                .directory(this.folder.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(this.folder.resolve("console.txt").toFile()));
        // Only the variables the test gives reach the bot's settings
        builder.environment().keySet().removeIf(key -> key.toUpperCase().startsWith("PHANTOMBOT_") || key.equalsIgnoreCase("P_SERVER_UUID"));
        builder.environment().putAll(this.environment);
        this.process = builder.start();
    }

    /**
     * Waits for the bot to exit by itself
     *
     * @param timeout how long to wait
     * @return the exit status
     * @throws IOException if the bot does not exit in time
     * @throws InterruptedException if interrupted while waiting
     */
    int waitForExit(Duration timeout) throws IOException, InterruptedException {
        if (!this.process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            throw new IOException("The bot did not exit within " + timeout.toSeconds() + " seconds\n" + this.consoleTail());
        }
        int status = this.process.exitValue();
        this.process = null;
        return status;
    }

    /**
     * Returns whether the bot's process is running
     *
     * @return {@code true} if it was launched and has not exited
     */
    boolean isRunning() {
        return this.process != null && this.process.isAlive();
    }

    /**
     * Types a line on the bot's console, as a person would, and waits until the output that follows contains a text
     *
     * @param line the line to type, without the line break
     * @param expected the text to wait for
     * @return the console output printed after the line was typed, up to the moment the text appeared
     * @throws IOException if the line can not be sent, or the text does not appear within {@link #CONSOLE_TIMEOUT}
     * @throws InterruptedException if interrupted while waiting
     */
    String consoleCommand(String line, String expected) throws IOException, InterruptedException {
        int start = this.console().length();
        OutputStream in = this.process.getOutputStream();
        in.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        in.flush();

        long deadline = System.nanoTime() + CONSOLE_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            String console = this.console();
            String after = console.length() > start ? console.substring(start) : "";
            if (after.contains(expected)) {
                return after;
            }
            Thread.sleep(100);
        }
        throw new IOException("\"" + expected + "\" did not appear within " + CONSOLE_TIMEOUT.toSeconds() + " seconds of typing \"" + line + "\"\n"
                + this.consoleTail());
    }

    /**
     * Stops the bot with the {@code exit} console command, as a person would, and waits for it to exit
     *
     * @return the exit status
     * @throws IOException if the command can not be sent
     * @throws InterruptedException if interrupted while waiting
     */
    int stop() throws IOException, InterruptedException {
        if (this.process == null) {
            return -1;
        }
        if (this.process.isAlive()) {
            try {
                OutputStream in = this.process.getOutputStream();
                in.write("exit\n".getBytes(StandardCharsets.UTF_8));
                in.flush();
            } catch (IOException ex) {
                // The bot already closed its console
            }
            if (!this.process.waitFor(STOP_TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                this.process.destroyForcibly().waitFor(STOP_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
                throw new IOException("The bot did not exit within " + STOP_TIMEOUT.toSeconds() + " seconds\n" + this.consoleTail());
            }
        }
        int status = this.process.exitValue();
        this.process = null;
        return status;
    }

    /**
     * Sets a line of {@code botlogin.txt} while the bot is stopped, for the next start
     *
     * @param key the setting
     * @param value its value; {@code null} to remove the line
     * @throws IOException if the file can not be read or written
     */
    void setProperty(String key, String value) throws IOException {
        Path botlogin = this.folder.resolve("config").resolve("botlogin.txt");
        StringBuilder text = new StringBuilder();
        for (String line : Files.readAllLines(botlogin, StandardCharsets.UTF_8)) {
            if (!line.toLowerCase().startsWith(key.toLowerCase() + "=")) {
                text.append(line).append('\n');
            }
        }
        if (value != null) {
            text.append(key).append('=').append(value).append('\n');
        }
        Files.writeString(botlogin, text.toString(), StandardCharsets.UTF_8);
    }

    /**
     * Stops the bot if it is running and deletes its folder
     */
    @Override
    public void close() throws IOException, InterruptedException {
        try {
            this.stop();
        } finally {
            if (this.process != null) {
                this.process.destroyForcibly().waitFor(STOP_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
            }
            deleteFolder(this.folder);
        }
    }

    /**
     * Returns the address of a path on the bot's web server
     *
     * @param path the path, starting with {@code /}
     * @return the address
     */
    URI uri(String path) {
        return URI.create((this.https ? "https" : "http") + "://127.0.0.1:" + this.port + path);
    }

    /**
     * Returns the address of a path on the bot's web server over plain HTTP, even when the bot uses HTTPS
     *
     * @param path the path, starting with {@code /}
     * @return the address
     */
    URI plainUri(String path) {
        return URI.create("http://127.0.0.1:" + this.port + path);
    }

    /**
     * Returns the address of a websocket path on the bot
     *
     * @param path the path, starting with {@code /ws/}
     * @return the address
     */
    URI wsUri(String path) {
        return URI.create((this.https ? "wss" : "ws") + "://127.0.0.1:" + this.port + path);
    }

    /**
     * Returns the port the bot listens on
     *
     * @return the port
     */
    int port() {
        return this.port;
    }

    /**
     * Returns the bot's folder
     *
     * @return the folder
     */
    Path folder() {
        return this.folder;
    }

    /**
     * Returns an HTTP client for the bot: HTTP/1.1 only, no redirects followed, and the bot's self-signed certificate accepted
     *
     * @return the client
     */
    HttpClient client() {
        return this.client;
    }

    /**
     * Returns the bot's console output
     *
     * @return the console output; empty if there is none yet
     */
    String console() {
        try {
            return Files.readString(this.folder.resolve("console.txt"), StandardCharsets.UTF_8);
        } catch (IOException | UncheckedIOException ex) {
            return "";
        }
    }

    /**
     * Returns the end of the bot's console output, for failure messages
     *
     * @return the last lines of the console output
     */
    String consoleTail() {
        try {
            List<String> lines = Files.readAllLines(this.folder.resolve("console.txt"), StandardCharsets.UTF_8);
            return String.join("\n", lines.subList(Math.max(0, lines.size() - 40), lines.size()));
        } catch (IOException | UncheckedIOException ex) {
            return "(no console output: " + ex.getMessage() + ")";
        }
    }

    /**
     * Returns the SHA-256 digest of the panel password in hex, which the login page and panel cookie send in place of the password
     *
     * @return the digest
     */
    static String panelPasswordDigest() {
        return sha256(PANEL_PASSWORD);
    }

    /**
     * Builds the frame that signs in on a panel socket with a token
     *
     * @param token the token
     * @return the frame
     */
    static String authenticate(String token) {
        return "{\"authenticate\":\"" + token + "\"}";
    }

    /**
     * Returns the SHA-256 digest of a text in hex
     *
     * @param text the text
     * @return the digest
     */
    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static HttpClient httpClient() {
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[] { new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            } }, null);
            return HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).followRedirects(HttpClient.Redirect.NEVER)
                    .connectTimeout(Duration.ofSeconds(5)).sslContext(context).build();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * Rewrites the text files in a folder with LF line endings, as git stores them
     *
     * @param folder the folder
     * @throws IOException if a file can not be read or written
     */
    private static void toLf(Path folder) throws IOException {
        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path file : paths.filter(path -> path.toString().endsWith(".txt")).toList()) {
                Files.writeString(file, Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n"), StandardCharsets.UTF_8);
            }
        }
    }

    /**
     * Links a library into a bot's folder, or copies it where a link can not be made, such as across file systems
     *
     * @param from the library
     * @param to where it goes
     * @throws IOException if it can be neither linked nor copied
     */
    private static void linkOrCopy(Path from, Path to) throws IOException {
        try {
            Files.createLink(to, from);
        } catch (IOException | UnsupportedOperationException ex) {
            Files.copy(from, to);
        }
    }

    private static void copyFolder(Path from, Path to) throws IOException {
        try (Stream<Path> paths = Files.walk(from)) {
            for (Path source : paths.toList()) {
                Path target = to.resolve(from.relativize(source).toString());
                if (Files.isDirectory(source)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void deleteFolder(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
