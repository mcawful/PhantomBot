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
import java.nio.file.Path;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Controller;
import org.springframework.web.server.ServerWebExchange;

import tv.phantombot.web.panel.manifest.CustomPanelManifestCache;
import tv.phantombot.web.panel.manifest.CustomPanelManifestCollector;
import tv.phantombot.web.server.HttpServerPageHandler;
import tv.phantombot.web.server.PbHttpException;
import tv.phantombot.web.server.SignInChain;
import tv.phantombot.web.server.StaticFiles;
import tv.phantombot.web.server.WebController;
import tv.phantombot.web.server.WebRoute;

import io.netty.handler.codec.http.HttpResponseStatus;
import reactor.core.publisher.Mono;
import tv.phantombot.web.panel.user.PanelUser;

/**
 * Serves the panel and the YouTube player
 * <p>
 * Who can open them is decided by {@link tv.phantombot.web.security.WebSecurityConfiguration}, through the
 * {@link tv.phantombot.web.server.SignInChain} each path is registered with
 *
 * @author gmt2001
 */
@Controller
public class PanelPagesController implements WebController {

    private static final String CUSTOM_MANIFESTS_PATH = "/panel/custom-manifests.json";

    /**
     * Finds and checks the files
     */
    private final StaticFiles staticFiles;

    /**
     * Merges the manifests of the custom panel modules
     */
    private final CustomPanelManifestCollector manifestCollector;

    /**
     * Constructor
     *
     * @param staticFiles finds and checks the files
     * @param manifestCollector merges the manifests of the custom panel modules
     */
    public PanelPagesController(StaticFiles staticFiles, CustomPanelManifestCollector manifestCollector) {
        this.staticFiles = staticFiles;
        this.manifestCollector = manifestCollector;
    }

    /**
     * Lists the panel and player paths
     *
     * @return the paths, behind {@link SignInChain#PANEL}
     */
    @Override
    public List<WebRoute> routes() {
        return List.of(
                new WebRoute("/panel", SignInChain.PANEL, this::handle),
                new WebRoute("/ytplayer", SignInChain.PANEL, this::handle));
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
        String decodedPath = HttpServerPageHandler.decodedPath(exchange);
        String method = exchange.getRequest().getMethod().name();
        boolean isGet = exchange.getRequest().getMethod().equals(HttpMethod.GET);

        if (!isGet) {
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
                CustomPanelManifestCache.CachedResponse cached = this.manifestCollector.getCachedResponse();
                PanelUser panelUser = exchange.getAttribute(HttpServerPageHandler.ATTR_AUTH_USER);
                byte[] manifests = this.manifestCollector.filterManifestBytesForPanelUser(cached.bytes(), panelUser);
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
            Path p = this.staticFiles.resolve(StaticFiles.WEB, decodedPath);
            Mono<Void> refused = this.staticFiles.checkSignedIn(exchange, p);

            if (refused != null) {
                return refused;
            }

            Mono<Void> generated = this.staticFiles.sendGenerated(exchange, p, null);

            if (generated != null) {
                return generated;
            }

            return this.staticFiles.sendWhole(exchange, p);
        } catch (IOException ex) {
            return Mono.error(new PbHttpException(HttpResponseStatus.INTERNAL_SERVER_ERROR, ex));
        }
    }

}
