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

import com.gmt2001.PathValidator;
import com.gmt2001.httpwsserver.HttpRequestHandler;
import com.gmt2001.httpwsserver.HttpServerPageHandler;
import com.gmt2001.httpwsserver.auth.HttpBasicAuthenticationHandler;
import com.gmt2001.security.Digest;
import com.gmt2001.twitch.TwitchAuthorizationCodeFlow;

import io.netty.handler.codec.http.HttpResponseStatus;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;

import org.springframework.http.HttpMethod;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tv.phantombot.CaselessProperties;
import tv.phantombot.PhantomBot;
import tv.phantombot.panel.PanelUser.PanelUserHandler;

/**
 * Serves the OAuth pages, which authorize the bot and broadcaster accounts with Twitch
 * <p>
 * Who can open them is decided by {@link com.gmt2001.httpwsserver.auth.WebSecurityConfiguration}, with the logins kept here
 *
 * @author gmt2001
 */
public class HTTPOAuthHandler implements HttpRequestHandler {

    private volatile HttpBasicAuthenticationHandler authHandler;
    private static final int TOKENLEN = 40;
    private volatile HttpBasicAuthenticationHandler authHandlerBroadcaster;
    private volatile String token;

    /**
     * Constructor
     */
    public HTTPOAuthHandler() {
        this.authHandler = new HttpBasicAuthenticationHandler("PhantomBot Web OAuth", CaselessProperties.instance().getProperty("paneluser", "panel"),
                PanelUserHandler.getConfigPanelPassword(), "/panel/login/");
        String token = PhantomBot.generateRandomString(TOKENLEN);
        this.authHandlerBroadcaster = new HttpBasicAuthenticationHandler("PhantomBot Web OAuth", "broadcaster", token, "/panel/login/");
        this.token = Digest.sha256(token);
    }

    /**
     * Registers this handler for its paths
     *
     * @return this handler
     */
    @Override
    public HttpRequestHandler register() {
        HttpServerPageHandler.registerHttpHandler("/oauth", this);
        return this;
    }

    /**
     * Reloads the panel login from the properties
     */
    public void updateAuth() {
        this.authHandler = new HttpBasicAuthenticationHandler("PhantomBot Web OAuth", CaselessProperties.instance().getProperty("paneluser", "panel"),
                PanelUserHandler.getConfigPanelPassword(), "/panel/login/");
    }

    /**
     * Gets the checker for the panel login of botlogin.txt
     *
     * @return The checker
     */
    public HttpBasicAuthenticationHandler getAuthHandler() {
        return this.authHandler;
    }

    /**
     * Gets the checker for the broadcaster token, which opens the {@code /oauth/broadcaster} pages
     *
     * @return The checker
     */
    public HttpBasicAuthenticationHandler getBroadcasterAuthHandler() {
        return this.authHandlerBroadcaster;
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
            com.gmt2001.Console.debug.println("405 " + method.name() + ": " + decodedPath);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.METHOD_NOT_ALLOWED);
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
                com.gmt2001.Console.debug.println("403 " + method.name() + ": " + p.toString());
                return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.FORBIDDEN);
            }

            Mono<Void> refused = HttpServerPageHandler.checkFilePermissions(exchange, p, false);

            if (refused != null) {
                return refused;
            }

            com.gmt2001.Console.debug.println("200 " + method.name() + ": " + p.toString() + " (" + p.getFileName().toString() + " = "
                    + HttpServerPageHandler.detectContentType(p.getFileName().toString()) + ")");
            byte[] data = Files.readAllBytes(p);
            if (decodedPath.startsWith("/oauth")) {
                data = TwitchAuthorizationCodeFlow.handleRequest(exchange, body, data, this);
            }
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, data, p.getFileName().toString());
        } catch (IOException ex) {
            com.gmt2001.Console.debug.println("500 " + method.name() + ": " + decodedPath);
            com.gmt2001.Console.debug.printStackTrace(ex);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * Replaces the broadcaster token
     *
     * @return The new token
     */
    public synchronized String changeBroadcasterToken() {
        String token = PhantomBot.generateRandomString(TOKENLEN);
        this.authHandlerBroadcaster = new HttpBasicAuthenticationHandler("PhantomBot Web OAuth", "broadcaster", token, "/panel/login");
        this.token = Digest.sha256(token);
        return token;
    }

    /**
     * Checks a broadcaster token
     *
     * @param token The SHA-256 of the token in lowercase hex
     * @return {@code true} if it is the current token
     */
    public boolean validateBroadcasterToken(String token) {
        return this.token.equals(token);
    }

    /**
     * Calculates the hash code of this handler
     *
     * @return The hash code
     */
    @Override
    public int hashCode() {
        return Objects.hash(authHandler, authHandlerBroadcaster, token);
    }

    /**
     * Checks if another object is a handler with the same logins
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
        HTTPOAuthHandler other = (HTTPOAuthHandler) obj;
        return Objects.equals(authHandler, other.authHandler)
                && Objects.equals(authHandlerBroadcaster, other.authHandlerBroadcaster)
                && Objects.equals(token, other.token);
    }

}
