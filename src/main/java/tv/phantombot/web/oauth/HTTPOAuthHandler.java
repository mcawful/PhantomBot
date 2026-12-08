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
package tv.phantombot.web.oauth;

import tv.phantombot.twitch.auth.TwitchAuthorizationCodeFlow;
import tv.phantombot.util.PathValidator;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.server.HttpRequestHandler;
import tv.phantombot.web.server.HttpServerPageHandler;
import tv.phantombot.web.server.PbHttpException;
import tv.phantombot.web.server.SignInChain;
import tv.phantombot.web.server.WebHandlerRegistry;

import io.netty.handler.codec.http.HttpResponseStatus;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tv.phantombot.app.PhantomBotApplication;

/**
 * Serves the OAuth pages, which authorize the bot and broadcaster accounts with Twitch
 * <p>
 * Who can open them is decided by {@link tv.phantombot.web.security.WebSecurityConfiguration}, with the logins kept here
 *
 * @author gmt2001
 */
@Component
public class HTTPOAuthHandler implements HttpRequestHandler {

    /**
     * The registered handlers
     */
    private final WebHandlerRegistry registry;

    /**
     * Constructor
     *
     * @param registry the registered handlers, which {@link #register()} adds this handler to
     */
    public HTTPOAuthHandler(WebHandlerRegistry registry) {
        this.registry = registry;
    }

    /**
     * Registers this handler for its paths
     *
     * @return this handler
     */
    @Override
    public HttpRequestHandler register() {
        this.registry.registerHttpHandler("/oauth", SignInChain.OAUTH, this);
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
        String decodedPath = HttpServerPageHandler.decodedPath(exchange);
        HttpMethod method = exchange.getRequest().getMethod();

        if (!method.equals(HttpMethod.GET) && !method.equals(HttpMethod.PUT) && !method.equals(HttpMethod.POST)) {
            return Mono.error(new PbHttpException(HttpResponseStatus.METHOD_NOT_ALLOWED));
        }

        try {
            String path = decodedPath.replace("/broadcaster", "");

            Path p = Paths.get("./web/", path);

            if (path.startsWith("/oauth") && Files.notExists(p)) {
                path = "/oauth";
                p = Paths.get("./web/", path);
            }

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

            tv.phantombot.console.debug.println("200 " + method.name() + ": " + p.toString() + " (" + p.getFileName().toString() + " = "
                    + HttpServerPageHandler.detectContentType(p.getFileName().toString()) + ")");
            byte[] data = Files.readAllBytes(p);
            if (decodedPath.startsWith("/oauth")) {
                data = TwitchAuthorizationCodeFlow.handleRequest(exchange, body, data, PhantomBotApplication.getBean(CredentialsService.class));
            }
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, data, p.getFileName().toString());
        } catch (IOException ex) {
            return Mono.error(new PbHttpException(HttpResponseStatus.INTERNAL_SERVER_ERROR, ex));
        }
    }

}
