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
package tv.phantombot.web.pages;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.apache.commons.text.StringEscapeUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import tv.phantombot.util.Reflect;
import tv.phantombot.web.passkeys.PasskeyHttpEndpoint;
import tv.phantombot.web.server.HTTPWSServer;
import tv.phantombot.web.server.HttpServerPageHandler;
import tv.phantombot.web.server.PbHttpException;
import tv.phantombot.web.server.SignInChain;
import tv.phantombot.web.server.StaticFiles;
import tv.phantombot.web.server.WebController;
import tv.phantombot.web.server.WebRoute;

import io.netty.handler.codec.http.HttpResponseStatus;
import reactor.core.publisher.Mono;

/**
 * Serves the pages and files that need no sign-in, and the panel's sign-in form
 * <p>
 * The status paths ({@code /presence}, {@code /sslcheck}, {@code /passkeycheck}) are answered under {@code /} by their raw path, as before
 *
 * @author gmt2001
 */
@Component
public class OpenPagesController implements WebController {

    /**
     * The status path that tells the bot is running; like the other status paths, answered without blocking
     */
    private static final String PRESENCE = "/presence";
    /**
     * The status path that tells if the bot is reached over TLS
     */
    private static final String SSLCHECK = "/sslcheck";
    /**
     * The status path that tells if the login page may offer passkeys
     */
    private static final String PASSKEYCHECK = "/passkeycheck";

    /**
     * Answers the passkey requests of the login page
     */
    private final PasskeyHttpEndpoint passkeyEndpoint;
    /**
     * Finds and checks the files
     */
    private final StaticFiles staticFiles;
    /**
     * Tells if the server uses TLS
     */
    private final ObjectProvider<HTTPWSServer> serverProvider;

    /**
     * Constructor
     *
     * @param passkeyEndpoint answers the passkey requests of the login page
     * @param staticFiles finds and checks the files
     * @param serverProvider tells if the server uses TLS
     */
    public OpenPagesController(PasskeyHttpEndpoint passkeyEndpoint, StaticFiles staticFiles, ObjectProvider<HTTPWSServer> serverProvider) {
        this.passkeyEndpoint = passkeyEndpoint;
        this.staticFiles = staticFiles;
        this.serverProvider = serverProvider;
    }

    /**
     * Lists the open paths, which share one handler
     * <p>
     * The status paths under {@code /} are answered without blocking
     *
     * @return the paths, all behind {@link SignInChain#OPEN}
     */
    @Override
    public List<WebRoute> routes() {
        return List.of(
                new WebRoute("/", SignInChain.OPEN, this::handle, OpenPagesController::isStatusPath),
                new WebRoute("/panel/login", SignInChain.OPEN, this::handle),
                new WebRoute("/panel/vendors", SignInChain.OPEN, this::handle),
                new WebRoute("/panel/css", SignInChain.OPEN, this::handle));
    }

    /**
     * Tells if a request is for one of the status paths, which {@link #handle(ServerWebExchange, byte[])} answers before anything that
     * reads a file
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @return {@code true} for {@code /presence}, {@code /sslcheck} and {@code /passkeycheck}
     */
    private static boolean isStatusPath(ServerWebExchange exchange) {
        String uri = HttpServerPageHandler.rawUri(exchange);
        return uri.startsWith(PRESENCE) || uri.startsWith(SSLCHECK) || uri.startsWith(PASSKEYCHECK);
    }

    /**
     * Handles a request
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param body The request body
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> handle(ServerWebExchange exchange, byte[] body) {
        String uri = HttpServerPageHandler.rawUri(exchange);
        String method = exchange.getRequest().getMethod().name();
        HttpHeaders headers = exchange.getRequest().getHeaders();
        Map<String, List<String>> parameters = HttpServerPageHandler.queryParameters(exchange);

        if (uri.startsWith(PRESENCE)) {
            tv.phantombot.console.debug.println("200 " + method + ": " + HttpServerPageHandler.decodedPath(exchange));
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, "PBok".getBytes(), null, allowOrigin(headers));
        }

        if (uri.startsWith(SSLCHECK)) {
            boolean isSsl = this.serverProvider.getObject().isSsl();
            if (headers.containsHeader(HTTPWSServer.HEADER_X_FORWARDED_HOST) || headers.containsHeader(HTTPWSServer.HEADER_CF_RAY)) {
                isSsl = true;
            }

            tv.phantombot.console.debug.println("200 " + method + ": " + HttpServerPageHandler.decodedPath(exchange));
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, (isSsl ? "true" : "false").getBytes(), null, allowOrigin(headers));
        }

        if (uri.startsWith(PASSKEYCHECK)) {
            boolean isSsl = this.serverProvider.getObject().isSsl();
            if (headers.containsHeader(HTTPWSServer.HEADER_X_FORWARDED_HOST) || headers.containsHeader(HTTPWSServer.HEADER_CF_RAY)) {
                isSsl = true;
            }

            // Browsers send no Origin on a same-origin GET, so localhost is read from the Host header, without the port
            String host = headers.getFirst(HttpHeaders.HOST);
            boolean isLocalhost = (host == null ? "" : host).replaceFirst(":\\d*$", "").equalsIgnoreCase("localhost");
            boolean isProxied = headers.containsHeader(HTTPWSServer.HEADER_X_FORWARDED_HOST) || headers.containsHeader(HTTPWSServer.HEADER_CF_RAY);

            boolean allowpasskey = (isSsl || isLocalhost) && (!this.serverProvider.getObject().isAutoSsl() || isProxied);

            tv.phantombot.console.debug.println("200 " + method + ": " + HttpServerPageHandler.decodedPath(exchange));
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, (allowpasskey ? "true" : "false").getBytes(), null, allowOrigin(headers));
        }

        if (headers.containsHeader("password") || headers.containsHeader("webauth") || parameters.containsKey("webauth")) {
            tv.phantombot.console.debug.println("303 " + method + ": " + HttpServerPageHandler.decodedPath(exchange));
            return HttpServerPageHandler.sendRedirect(exchange, HttpResponseStatus.SEE_OTHER, "/dbquery", null);
        }

        if (uri.startsWith("/panel/login/passkey/")) {
            return this.passkeyEndpoint.handle(exchange, body);
        }

        boolean isPost = exchange.getRequest().getMethod().equals(HttpMethod.POST);

        if (uri.startsWith("/panel/login") && (isPost || uri.contains("logout=true"))) {
            String sameSite = "; SameSite=Lax";
            String user = "";
            String pass = "";
            String kickback = "";

            if (isPost) {
                Map<String, String> post = HttpServerPageHandler.parsePost(body);

                user = post.getOrDefault("user", "");
                pass = post.getOrDefault("pass", "");
                kickback = URLDecoder.decode(post.getOrDefault("kickback", ""), StandardCharsets.UTF_8);
            }

            HttpHeaders cookieHeaders = new HttpHeaders();

            if (uri.contains("logout=true")) {
                cookieHeaders.add(HttpHeaders.SET_COOKIE, "panellogin=" + (this.serverProvider.getObject().isSsl() ? "; Secure" : "")
                        + sameSite + "; HttpOnly; expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/");
            } else if (isPost) {
                cookieHeaders.add(HttpHeaders.SET_COOKIE, "panellogin=" + new String(Base64.getEncoder().encode((user + ":" + pass).getBytes()))
                        + (this.serverProvider.getObject().isSsl() ? "; Secure" : "") + sameSite + "; HttpOnly; Path=/");
            }

            if (kickback.isBlank()) {
                kickback = "/panel";
            }

            tv.phantombot.console.debug.println("303 " + method + ": " + HttpServerPageHandler.decodedPath(exchange));

            return HttpServerPageHandler.sendRedirect(exchange, HttpResponseStatus.SEE_OTHER, kickback, cookieHeaders);
        }

        if (!exchange.getRequest().getMethod().equals(HttpMethod.GET) && !exchange.getRequest().getMethod().equals(HttpMethod.HEAD)) {
            return Mono.error(new PbHttpException(HttpResponseStatus.METHOD_NOT_ALLOWED));
        }

        try {
            String path = HttpServerPageHandler.decodedPath(exchange);
            Path p = this.staticFiles.resolveOpen(path);
            Mono<Void> refused = this.staticFiles.checkOpen(exchange, p);

            if (refused != null) {
                return refused;
            }

            if (path.startsWith("/addons") && (parameters.containsKey("marquee") || parameters.containsKey("refresh"))) {
                return handleAddons(exchange, p, parameters);
            }

            Mono<Void> generated = this.staticFiles.sendGenerated(exchange, p, allowOrigin(headers));

            if (generated != null) {
                return generated;
            }

            tv.phantombot.console.debug.println("200 " + method + ": " + p.toString() + " (" + p.getFileName().toString() + " = "
                    + HttpServerPageHandler.detectContentType(p.getFileName().toString()) + ")");
            return HttpServerPageHandler.sendFile(exchange, p, allowOrigin(headers));
        } catch (IOException ex) {
            return Mono.error(new PbHttpException(HttpResponseStatus.INTERNAL_SERVER_ERROR, ex));
        }
    }

    /**
     * Builds the {@code Access-Control-Allow-Origin} header which echoes the {@code Origin} of a request
     *
     * @param headers The request headers
     * @return The header; {@code null} if the request has no {@code Origin}, or a blank one
     */
    private static HttpHeaders allowOrigin(HttpHeaders headers) {
        String origin = headers.getFirst(HttpHeaders.ORIGIN);

        if (origin == null || origin.isBlank()) {
            return null;
        }

        HttpHeaders extraHeaders = new HttpHeaders();
        extraHeaders.set(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin);
        return extraHeaders;
    }

    /**
     * Renders the text of an addon file as an HTML page that reloads itself
     *
     * @param data The text of the file
     * @param parameters The query parameters of the request
     * @return The page
     * @throws NumberFormatException If {@code width} or {@code cutoff} is not a number
     */
    static String renderAddonHtml(String data, Map<String, List<String>> parameters) throws NumberFormatException {
        if (parameters.containsKey("marquee")) {
            List<String> defWidth = new ArrayList<>();
            defWidth.add("420");
            List<String> defLen = new ArrayList<>();
            defLen.add("40");
            int width = Integer.parseInt(parameters.getOrDefault("width", defWidth).get(0));
            int len = Math.max(0, Integer.parseInt(parameters.getOrDefault("cutoff", defLen).get(0)));
            String escapedData = StringEscapeUtils.escapeHtml4(data.substring(0, Math.min(data.length(), len)));

            return "<html><head><meta http-equiv=\"refresh\" content=\"5\" /><style>"
                    + "body { margin: 5px; }"
                    + ".marquee { "
                    + "    height: 25px;"
                    + "    width: " + width + "px;"
                    + "    overflow: hidden;"
                    + "    position: relative;"
                    + "}"
                    + ".marquee div {"
                    + "    display: block;"
                    + "    width: 200%;"
                    + "    height: 25px;"
                    + "    position: absolute;"
                    + "    overflow: hidden;"
                    + "    animation: marquee 5s linear infinite;"
                    + "}"
                    + ".marquee span {"
                    + "    float: left;"
                    + "    width: 50%;"
                    + "}"
                    + "@keyframes marquee {"
                    + "    0% { left: 0; }"
                    + "    100% { left: -100%; }"
                    + "}"
                    + "</style></head><body><div class=\"marquee\"><div>"
                    + "<span>" + escapedData + "&nbsp;</span>"
                    + "<span>" + escapedData + "&nbsp;</span>"
                    + "</div></div></body></html>";
        } else {
            String escapedData = StringEscapeUtils.escapeHtml4(data);
            return "<html><head><meta http-equiv=\"refresh\" content=\"5\" /></head><body>" + (parameters.containsKey("span") ? "<span>" : "") + escapedData + (parameters.containsKey("span") ? "</span>" : "") + "</body></html>";
        }
    }

    /**
     * Sends an addon file as an HTML page that reloads itself
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param p The path of the file
     * @param parameters The query parameters of the request
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> handleAddons(ServerWebExchange exchange, Path p, Map<String, List<String>> parameters) {
        String method = exchange.getRequest().getMethod().name();

        try {
            Path addonsDir = Paths.get(Reflect.GetExecutionPath(), "addons").toAbsolutePath().normalize();
            Path safePath = p.toAbsolutePath().normalize();
            if (!safePath.startsWith(addonsDir)) {
                return Mono.error(new PbHttpException(HttpResponseStatus.FORBIDDEN));
            }
            String ret = renderAddonHtml(Files.readString(safePath), parameters);

            tv.phantombot.console.debug.println("200 " + method + ": " + p.toString() + " (" + p.getFileName().toString() + " = "
                    + HttpServerPageHandler.detectContentType("html") + ")");
            HttpHeaders extraHeaders = Objects.requireNonNullElseGet(allowOrigin(exchange.getRequest().getHeaders()), HttpHeaders::new);
            extraHeaders.set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline';");
            extraHeaders.set("X-Content-Type-Options", "nosniff");
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, ret.getBytes(Charset.forName("UTF-8")), "html", extraHeaders);
        } catch (NumberFormatException | IOException ex) {
            return Mono.error(new PbHttpException(HttpResponseStatus.INTERNAL_SERVER_ERROR, ex));
        }
    }

}
