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
package tv.phantombot.httpserver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.web.server.ServerWebExchange;

import com.gmt2001.PathValidator;
import com.gmt2001.httpwsserver.HttpRequestHandler;
import com.gmt2001.httpwsserver.HttpServerPageHandler;
import com.gmt2001.httpwsserver.auth.HttpBasicAuthenticationHandler;
import com.mcawful.CustomPanelManifestCache;
import com.mcawful.CustomPanelManifestCollector;

import io.netty.handler.codec.http.HttpResponseStatus;
import reactor.core.publisher.Mono;
import tv.phantombot.CaselessProperties;
import tv.phantombot.panel.PanelUser.PanelUser;
import tv.phantombot.panel.PanelUser.PanelUserHandler;

/**
 * Serves the panel and the YouTube player
 * <p>
 * Who can open them is decided by {@link com.gmt2001.httpwsserver.auth.WebSecurityConfiguration}, with the login kept here
 *
 * @author gmt2001
 */
public class HTTPPanelAndYTHandler implements HttpRequestHandler {

    private static final String CUSTOM_MANIFESTS_PATH = "/panel/custom-manifests.json";

    private volatile HttpBasicAuthenticationHandler authHandler;

    /**
     * Constructor
     */
    public HTTPPanelAndYTHandler() {
        this.authHandler = new HttpBasicAuthenticationHandler("PhantomBot Web Panel", CaselessProperties.instance().getProperty("paneluser", "panel"),
                PanelUserHandler.getConfigPanelPassword(), "/panel/login/", true);
    }

    /**
     * Registers this handler for its paths
     *
     * @return this handler
     */
    @Override
    public HttpRequestHandler register() {
        HttpServerPageHandler.registerHttpHandler("/panel", this);
        HttpServerPageHandler.registerHttpHandler("/ytplayer", this);
        return this;
    }

    /**
     * Reloads the panel login from the properties
     */
    public void updateAuth() {
        this.authHandler = new HttpBasicAuthenticationHandler("PhantomBot Web Panel", CaselessProperties.instance().getProperty("paneluser", "panel"),
                PanelUserHandler.getConfigPanelPassword(), "/panel/login/", true);
    }

    /**
     * Gets the checker for the panel logins, which the panel websocket also uses for its handshake
     *
     * @return The checker
     */
    public HttpBasicAuthenticationHandler getAuthHandler() {
        return authHandler;
    }

    /**
     * Handles a request
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param body The request body
     * @return The {@link Mono} that sends the response
     */
    @Override
    public Mono<Void> handleRequest(ServerWebExchange exchange, byte[] body) {
        String uri = HttpServerPageHandler.rawUri(exchange);
        String decodedPath = HttpServerPageHandler.decodedPath(exchange);
        String method = exchange.getRequest().getMethod().name();
        boolean isGet = exchange.getRequest().getMethod().equals(HttpMethod.GET);

        if (!isGet && !uri.startsWith("/oauth")) {
            com.gmt2001.Console.debug.println("405 " + method + ": " + decodedPath);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.METHOD_NOT_ALLOWED);
        }

        if (uri.startsWith("/panel/checklogin")) {
            String origin = exchange.getRequest().getHeaders().getFirst(HttpHeaders.ORIGIN);
            HttpHeaders extraHeaders = new HttpHeaders();
            if (origin != null) {
                extraHeaders.set(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin);
            }
            extraHeaders.set(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true");

            com.gmt2001.Console.debug.println("204 " + method + ": " + decodedPath);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.NO_CONTENT, (byte[]) null, null, extraHeaders);
        }

        if (isGet && CUSTOM_MANIFESTS_PATH.equals(decodedPath)) {
            try {
                CustomPanelManifestCache.CachedResponse cached = CustomPanelManifestCollector.getCachedResponse();
                PanelUser panelUser = exchange.getAttribute(HttpServerPageHandler.ATTR_AUTH_USER);
                byte[] manifests = CustomPanelManifestCollector.filterManifestBytesForPanelUser(cached.bytes(), panelUser);
                String etag = CustomPanelManifestCache.computeStrongEtag(manifests);
                return HttpServerPageHandler.sendCachedBytes(exchange, manifests, "custom-manifests.json", etag).doOnSuccess(v -> {
                    boolean notModified = exchange.getResponse().getStatusCode() != null && exchange.getResponse().getStatusCode().value() == 304;
                    com.gmt2001.Console.debug.println((notModified ? "304" : "200") + " " + method + ": " + CUSTOM_MANIFESTS_PATH);
                });
            } catch (Throwable ex) {
                com.gmt2001.Console.debug.println("500 " + method + ": " + CUSTOM_MANIFESTS_PATH);
                com.gmt2001.Console.debug.printOrLogStackTrace(ex);
                return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.INTERNAL_SERVER_ERROR);
            }
        }

        try {
            String path = decodedPath;

            Path p = Paths.get("./web/", path);

            if (path.endsWith("/") || Files.isDirectory(p)) {
                path = path + "/index.html";
                p = Paths.get("./web/", path);
            }

            if (!PathValidator.isValidPathWebAuth(p.toString()) || !PathValidator.isPathUnderExecutionOrDockerWeb(p.toAbsolutePath().normalize())) {
                com.gmt2001.Console.debug.println("403 " + method + ": " + p.toString());
                return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.FORBIDDEN);
            }

            Mono<Void> refused = HttpServerPageHandler.checkFilePermissions(exchange, p, false);

            if (refused != null) {
                return refused;
            }

            com.gmt2001.Console.debug.println("200 " + method + ": " + p.toString() + " (" + p.getFileName().toString() + " = "
                    + HttpServerPageHandler.detectContentType(p.getFileName().toString()) + ")");
            byte[] data = Files.readAllBytes(p);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, data, p.getFileName().toString());
        } catch (IOException ex) {
            com.gmt2001.Console.debug.println("500 " + method + ": " + decodedPath);
            com.gmt2001.Console.debug.printStackTrace(ex);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * Calculates the hash code of this handler
     *
     * @return The hash code
     */
    @Override
    public int hashCode() {
        return Objects.hash(authHandler);
    }

    /**
     * Checks if another object is a handler with the same login
     *
     * @param obj The other object
     * @return {@code true} if equal
     */
    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null)
            return false;
        if (getClass() != obj.getClass())
            return false;
        HTTPPanelAndYTHandler other = (HTTPPanelAndYTHandler) obj;
        return Objects.equals(authHandler, other.authHandler);
    }

}
