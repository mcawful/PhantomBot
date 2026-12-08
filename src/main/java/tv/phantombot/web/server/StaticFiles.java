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
package tv.phantombot.web.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import io.netty.handler.codec.http.HttpResponseStatus;
import reactor.core.publisher.Mono;
import tv.phantombot.util.PathValidator;
import tv.phantombot.util.Reflect;
import tv.phantombot.util.crypto.Digest;
import tv.phantombot.web.WebConfigScripts;

/**
 * Finds and checks the files the web pages serve
 * <p>
 * The open pages serve files from {@code ./web} and a few folders of the bot, but never the panel, the Song Requests player, Bot Setup or
 * OAuth files, which are only served behind their sign-in. Those folders are compared without regard to letter case, since on Windows and
 * macOS another spelling of a folder names the same files
 * <p>
 * The generated config scripts ({@link WebConfigScripts}) are found like files, but made in memory
 *
 * @author mcawful
 */
@Component
public final class StaticFiles {

    /**
     * The folder the pages are served from
     */
    public static final String WEB = "./web/";
    /**
     * The paths the open pages serve from the bot's folder instead of {@link #WEB}
     */
    private static final List<String> BOT_FOLDER_PATHS = List.of("/config/audio-hooks", "/config/gif-alerts", "/addons", "/config/clips",
            "/config/emotes");
    /**
     * The folders, under the bot's folder, the open pages may serve from
     */
    private static final List<String> OPEN_ROOTS = List.of("web", "addons", "config/audio-hooks", "config/clips", "config/emotes",
            "config/gif-alerts");
    /**
     * The folders, under the bot's folder, the open pages never serve from
     */
    private static final List<String> SIGNED_IN_ROOTS = List.of("web/panel", "web/ytplayer", "web/setup", "web/oauth");
    /**
     * The folders under {@code web/panel} the open pages do serve from: the login page and what it loads
     */
    private static final List<String> OPEN_PANEL_ROOTS = List.of("web/panel/vendors", "web/panel/css", "web/panel/login");

    /**
     * Makes the generated config scripts
     */
    private final WebConfigScripts webConfigScripts;

    /**
     * Constructor
     *
     * @param webConfigScripts makes the generated config scripts
     */
    public StaticFiles(WebConfigScripts webConfigScripts) {
        this.webConfigScripts = webConfigScripts;
    }

    /**
     * Finds the file a decoded path names under a folder; a path ending in {@code /} or naming a folder gets the folder's
     * {@code index.html}
     *
     * @param folder The folder, such as {@link #WEB}
     * @param decodedPath The decoded path of the request
     * @return The file, not checked
     */
    public Path resolve(String folder, String decodedPath) {
        Path p = Paths.get(folder, decodedPath);

        if (decodedPath.endsWith("/") || Files.isDirectory(p)) {
            p = Paths.get(folder, decodedPath + "/index.html");
        }

        return p;
    }

    /**
     * Finds the file an open page names: under the bot's folder for the audio hooks, gif alerts, clips, emotes and addons, otherwise
     * under {@link #WEB}
     *
     * @param decodedPath The decoded path of the request
     * @return The file, not checked
     */
    public Path resolveOpen(String decodedPath) {
        return this.resolve(BOT_FOLDER_PATHS.stream().anyMatch(decodedPath::startsWith) ? "." : WEB, decodedPath);
    }

    /**
     * Checks a file for an open page
     *
     * @param exchange The exchange
     * @param p The file, from {@link #resolveOpen(String)}
     * @return {@code null} if it may be sent; otherwise a {@link Mono} that fails with a {@link PbHttpException} for {@code 403 FORBIDDEN}
     * or {@code 404 NOT FOUND}
     */
    public Mono<Void> checkOpen(ServerWebExchange exchange, Path p) {
        if (!PathValidator.isValidPathWeb(p.toString()) || !isOpenFile(Paths.get(Reflect.GetExecutionPath()), p)) {
            return Mono.error(new PbHttpException(HttpResponseStatus.FORBIDDEN));
        }

        return this.checkFile(exchange, p);
    }

    /**
     * Checks a file under {@link #WEB} for a page behind a sign-in
     *
     * @param exchange The exchange
     * @param p The file, from {@link #resolve(String, String)}
     * @return {@code null} if it may be sent; otherwise a {@link Mono} that fails with a {@link PbHttpException} for {@code 403 FORBIDDEN}
     * or {@code 404 NOT FOUND}
     */
    public Mono<Void> checkSignedIn(ServerWebExchange exchange, Path p) {
        if (!PathValidator.isValidPathWebAuth(p.toString()) || !PathValidator.isPathUnderExecutionOrDockerWeb(p.toAbsolutePath().normalize())) {
            return Mono.error(new PbHttpException(HttpResponseStatus.FORBIDDEN));
        }

        return this.checkFile(exchange, p);
    }

    /**
     * Checks that a file can be read; a generated config script always can
     *
     * @param exchange The exchange
     * @param p The file
     * @return {@code null} if it may be sent; otherwise a {@link Mono} that fails with a {@link PbHttpException} for {@code 403 FORBIDDEN}
     * or {@code 404 NOT FOUND}
     */
    private Mono<Void> checkFile(ServerWebExchange exchange, Path p) {
        if (this.webConfigScripts.find(p) != null) {
            return null;
        }

        return HttpServerPageHandler.checkFilePermissions(exchange, p, false);
    }

    /**
     * Sends a generated config script, if the file names one. The script with the Song Requests player's token is not to be cached; the
     * others are revalidated on every request. Before the bot has its Twitch login they are not found
     *
     * @param exchange The exchange
     * @param p The file, already checked
     * @param extraHeaders Headers to add to the response of a script that may be cached; {@code null} for none
     * @return Completes when the script has been sent; {@code null} if the file is not a generated config script
     */
    public Mono<Void> sendGenerated(ServerWebExchange exchange, Path p, HttpHeaders extraHeaders) {
        WebConfigScripts.Script script = this.webConfigScripts.find(p);

        if (script == null) {
            return null;
        }

        String method = exchange.getRequest().getMethod().name();

        if (!this.webConfigScripts.isStarted()) {
            tv.phantombot.console.debug.println("404 " + method + ": " + p.toString() + " (not generated yet)");
            return Mono.error(new PbHttpException(HttpResponseStatus.NOT_FOUND));
        }

        tv.phantombot.console.debug.println("200 " + method + ": " + p.toString() + " (generated)");
        String text = this.webConfigScripts.text(script);
        byte[] data = text.getBytes(StandardCharsets.UTF_8);

        if (script == WebConfigScripts.Script.PLAYER) {
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, data, p.getFileName().toString());
        }

        if (extraHeaders != null) {
            exchange.getResponse().getHeaders().putAll(extraHeaders);
        }

        return HttpServerPageHandler.sendCachedBytes(exchange, data, p.getFileName().toString(), "\"" + Digest.sha256(text) + "\"");
    }

    /**
     * Sends a whole file, not to be cached, with the content type of its name
     *
     * @param exchange The exchange
     * @param p The file, already checked
     * @return Completes when the file has been sent
     * @throws IOException If the file can not be read
     */
    public Mono<Void> sendWhole(ServerWebExchange exchange, Path p) throws IOException {
        tv.phantombot.console.debug.println("200 " + exchange.getRequest().getMethod().name() + ": " + p.toString() + " (" + p.getFileName().toString()
                + " = " + HttpServerPageHandler.detectContentType(p.getFileName().toString()) + ")");
        byte[] data = Files.readAllBytes(p);
        return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, data, p.getFileName().toString());
    }

    /**
     * Checks whether an open page may serve a file: it must be under one of {@link #OPEN_ROOTS}, and not under one of
     * {@link #SIGNED_IN_ROOTS} unless it is under one of {@link #OPEN_PANEL_ROOTS}
     * <p>
     * The path is normalized first, so dot segments can not change which folder it is checked against. A name ending
     * in a dot or a space is refused, since Windows drops those characters when it opens the file
     *
     * @param root The bot's folder
     * @param p The file
     * @return {@code true} if it may be served
     */
    static boolean isOpenFile(Path root, Path p) {
        Path base = root.toAbsolutePath().normalize();
        Path abs = p.toAbsolutePath().normalize();

        if (OPEN_ROOTS.stream().noneMatch(folder -> abs.startsWith(base.resolve(folder)))) {
            return false;
        }

        for (Path name : base.relativize(abs)) {
            if (name.toString().endsWith(".") || name.toString().endsWith(" ")) {
                return false;
            }
        }

        return SIGNED_IN_ROOTS.stream().noneMatch(folder -> startsWithIgnoringCase(abs, base.resolve(folder)))
                || OPEN_PANEL_ROOTS.stream().anyMatch(folder -> startsWithIgnoringCase(abs, base.resolve(folder)));
    }

    /**
     * Checks whether a path starts with another, comparing each name without regard to letter case
     *
     * @param path The path
     * @param start The start
     * @return {@code true} if {@code path} starts with {@code start}
     */
    private static boolean startsWithIgnoringCase(Path path, Path start) {
        return Paths.get(path.toString().toLowerCase(Locale.ROOT)).startsWith(Paths.get(start.toString().toLowerCase(Locale.ROOT)));
    }
}
