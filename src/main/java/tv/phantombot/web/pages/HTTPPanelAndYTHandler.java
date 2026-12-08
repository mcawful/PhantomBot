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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import tv.phantombot.util.PathValidator;
import tv.phantombot.web.panel.manifest.CustomPanelManifestCache;
import tv.phantombot.web.panel.manifest.CustomPanelManifestCollector;
import tv.phantombot.web.server.HttpRequestHandler;
import tv.phantombot.web.server.HttpServerPageHandler;
import tv.phantombot.web.server.PbHttpException;
import tv.phantombot.web.server.SignInChain;
import tv.phantombot.web.server.WebHandlerRegistry;

import io.netty.handler.codec.http.HttpResponseStatus;
import reactor.core.publisher.Mono;
import tv.phantombot.web.panel.user.PanelUser;

/**
 * Serves the panel and the YouTube player
 * <p>
 * Who can open them is decided by {@link tv.phantombot.web.security.WebSecurityConfiguration}, with the login kept here
 *
 * @author gmt2001
 */
@Component
public class HTTPPanelAndYTHandler implements HttpRequestHandler {

    private static final String CUSTOM_MANIFESTS_PATH = "/panel/custom-manifests.json";

    /**
     * The registered handlers
     */
    private final WebHandlerRegistry registry;

    /**
     * Constructor
     *
     * @param registry the registered handlers, which {@link #register()} adds this handler to
     */
    public HTTPPanelAndYTHandler(WebHandlerRegistry registry) {
        this.registry = registry;
    }

    /**
     * Registers this handler for its paths
     *
     * @return this handler
     */
    @Override
    public HttpRequestHandler register() {
        this.registry.registerHttpHandler("/panel", SignInChain.PANEL, this);
        this.registry.registerHttpHandler("/ytplayer", SignInChain.PANEL, this);
        return this;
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
            return Mono.error(new PbHttpException(HttpResponseStatus.METHOD_NOT_ALLOWED));
        }

        if (uri.startsWith("/panel/checklogin")) {
            String origin = exchange.getRequest().getHeaders().getFirst(HttpHeaders.ORIGIN);
            HttpHeaders extraHeaders = new HttpHeaders();
            if (origin != null) {
                extraHeaders.set(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin);
            }
            extraHeaders.set(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true");

            tv.phantombot.console.debug.println("204 " + method + ": " + decodedPath);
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
                    tv.phantombot.console.debug.println((notModified ? "304" : "200") + " " + method + ": " + CUSTOM_MANIFESTS_PATH);
                });
            } catch (Throwable ex) {
                // Logged here, not passed as the cause, so it is written even without debug mode, as before
                tv.phantombot.console.debug.printOrLogStackTrace(ex);
                return Mono.error(new PbHttpException(HttpResponseStatus.INTERNAL_SERVER_ERROR));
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
                return Mono.error(new PbHttpException(HttpResponseStatus.FORBIDDEN));
            }

            Mono<Void> refused = HttpServerPageHandler.checkFilePermissions(exchange, p, false);

            if (refused != null) {
                return refused;
            }

            tv.phantombot.console.debug.println("200 " + method + ": " + p.toString() + " (" + p.getFileName().toString() + " = "
                    + HttpServerPageHandler.detectContentType(p.getFileName().toString()) + ")");
            byte[] data = Files.readAllBytes(p);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, data, p.getFileName().toString());
        } catch (IOException ex) {
            return Mono.error(new PbHttpException(HttpResponseStatus.INTERNAL_SERVER_ERROR, ex));
        }
    }

}
