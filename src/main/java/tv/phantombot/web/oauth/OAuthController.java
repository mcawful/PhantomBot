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

import tv.phantombot.web.server.HttpServerPageHandler;
import tv.phantombot.web.server.PbHttpException;
import tv.phantombot.web.server.SignInChain;
import tv.phantombot.web.server.StaticFiles;
import tv.phantombot.web.server.WebController;
import tv.phantombot.web.server.WebRoute;

import io.netty.handler.codec.http.HttpResponseStatus;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Controller;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Serves the OAuth pages, which authorize the bot and broadcaster accounts with Twitch
 * <p>
 * Who can open them is decided by {@link tv.phantombot.web.security.WebSecurityConfiguration}, through the
 * {@link tv.phantombot.web.server.SignInChain} each path is registered with
 *
 * @author gmt2001
 */
@Controller
public class OAuthController implements WebController {

    /**
     * Finds and checks the files
     */
    private final StaticFiles staticFiles;
    /**
     * Carries out the actions of the pages
     */
    private final TwitchOAuthService oauthService;

    /**
     * Constructor
     *
     * @param staticFiles finds and checks the files
     * @param oauthService carries out the actions of the pages
     */
    public OAuthController(StaticFiles staticFiles, TwitchOAuthService oauthService) {
        this.staticFiles = staticFiles;
        this.oauthService = oauthService;
    }

    /**
     * Lists the OAuth path
     *
     * @return the path, behind {@link SignInChain#OAUTH}
     */
    @Override
    public List<WebRoute> routes() {
        return List.of(new WebRoute("/oauth", SignInChain.OAUTH, this::handle));
    }

    /**
     * Handles a request
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param body The request body
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> handle(ServerWebExchange exchange, byte[] body) {
        String decodedPath = HttpServerPageHandler.decodedPath(exchange);
        HttpMethod method = exchange.getRequest().getMethod();

        if (!method.equals(HttpMethod.GET) && !method.equals(HttpMethod.PUT) && !method.equals(HttpMethod.POST)) {
            return Mono.error(new PbHttpException(HttpResponseStatus.METHOD_NOT_ALLOWED));
        }

        try {
            String path = decodedPath.replace("/broadcaster", "");

            if (path.startsWith("/oauth") && Files.notExists(Paths.get(StaticFiles.WEB, path))) {
                path = "/oauth";
            }

            Path p = this.staticFiles.resolve(StaticFiles.WEB, path);
            Mono<Void> refused = this.staticFiles.checkSignedIn(exchange, p);

            if (refused != null) {
                return refused;
            }

            tv.phantombot.console.debug.println("200 " + method.name() + ": " + p.toString() + " (" + p.getFileName().toString() + " = "
                    + HttpServerPageHandler.detectContentType(p.getFileName().toString()) + ")");
            byte[] data = Files.readAllBytes(p);
            if (decodedPath.startsWith("/oauth")) {
                data = this.action(exchange, body, data);
            }
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, data, p.getFileName().toString());
        } catch (IOException ex) {
            return Mono.error(new PbHttpException(HttpResponseStatus.INTERNAL_SERVER_ERROR, ex));
        }
    }

    /**
     * Carries out the action a request names, by the start of its raw URI and its method
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param body The request body
     * @param page The page that is sent when the request is not an action
     * @return The answer of the action, or {@code page}
     */
    private byte[] action(ServerWebExchange exchange, byte[] body, byte[] page) {
        String uri = HttpServerPageHandler.rawUri(exchange);
        HttpMethod method = exchange.getRequest().getMethod();

        if ((uri.startsWith("/oauth/checkidsecret") || uri.startsWith("/oauth/broadcaster/checkidsecret")) && method.equals(HttpMethod.GET)) {
            return this.oauthService.checkIdSecret().getBytes();
        } else if (uri.startsWith("/oauth/resetbroadcastertoken") && method.equals(HttpMethod.GET)) {
            return this.oauthService.resetBroadcasterToken().getBytes();
        } else if (uri.startsWith("/oauth/saveidsecret") && method.equals(HttpMethod.PUT)) {
            return this.oauthService.saveIdSecret(body).getBytes();
        } else if ((uri.startsWith("/oauth/authorize") || uri.startsWith("/oauth/broadcaster/authorize")) && method.equals(HttpMethod.POST)) {
            return this.oauthService.authorize(body, uri.startsWith("/oauth/broadcaster/")).getBytes();
        }

        return page;
    }
}
