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
package tv.phantombot.web.setup;

import tv.phantombot.web.server.HttpServerPageHandler;
import tv.phantombot.web.server.PbHttpException;
import tv.phantombot.web.server.SignInChain;
import tv.phantombot.web.server.StaticFiles;
import tv.phantombot.web.server.WebController;
import tv.phantombot.web.server.WebRoute;

import io.netty.handler.codec.http.HttpResponseStatus;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.List;

import org.json.JSONException;
import org.json.JSONStringer;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Controller;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Serves the Bot Setup page
 * <p>
 * Who can open it is decided by {@link tv.phantombot.web.security.WebSecurityConfiguration}, through the
 * {@link tv.phantombot.web.server.SignInChain} each path is registered with
 *
 * @author gmt2001
 */
@Controller
public class SetupController implements WebController {

    /**
     * Reads and changes the properties
     */
    private final BotPropertiesService botProperties;
    /**
     * Finds and checks the files
     */
    private final StaticFiles staticFiles;

    /**
     * Constructor
     *
     * @param botProperties reads and changes the properties
     * @param staticFiles finds and checks the files
     */
    public SetupController(BotPropertiesService botProperties, StaticFiles staticFiles) {
        this.botProperties = botProperties;
        this.staticFiles = staticFiles;
    }

    /**
     * Lists the Bot Setup path
     *
     * @return the path, behind {@link SignInChain#SETUP}
     */
    @Override
    public List<WebRoute> routes() {
        return List.of(new WebRoute("/setup", SignInChain.SETUP, this::handle));
    }

    /**
     * Handles a request
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param body The request body
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> handle(ServerWebExchange exchange, byte[] body) {
        try {
            String path = HttpServerPageHandler.decodedPath(exchange);

            if (path.endsWith("/currentProperties.json")) {
                return this.currentProperties(exchange, body);
            }

            if (!exchange.getRequest().getMethod().equals(HttpMethod.GET)) {
                return Mono.error(new PbHttpException(HttpResponseStatus.METHOD_NOT_ALLOWED));
            }

            Path p = this.staticFiles.resolve(StaticFiles.WEB, path);
            Mono<Void> refused = this.staticFiles.checkSignedIn(exchange, p);

            if (refused != null) {
                return refused;
            }

            return this.staticFiles.sendWhole(exchange, p);
        } catch (IOException ex) {
            return Mono.error(new PbHttpException(HttpResponseStatus.INTERNAL_SERVER_ERROR, ex));
        }
    }

    /**
     * Reads ({@code GET}) or changes ({@code PATCH}) the properties
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param body The request body, a JSON object of the properties to change
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> currentProperties(ServerWebExchange exchange, byte[] body) {
        HttpMethod method = exchange.getRequest().getMethod();

        if (method.equals(HttpMethod.GET)) {
            JSONStringer js = new JSONStringer();
            js.object().key("code").value(HttpResponseStatus.OK.code()).key("status").value(HttpResponseStatus.OK.reasonPhrase()).key("error").value("");
            js.key("currentProperties").object();
            this.botProperties.writeProperties(js);
            js.endObject().endObject();
            tv.phantombot.console.debug.println("200 " + method.name() + ": currentProperties.json");
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, js.toString(), "json");
        } else if (method.equals(HttpMethod.PATCH)) {
            HttpResponseStatus rs = HttpResponseStatus.NO_CONTENT;
            String error = "";

            try {
                this.botProperties.update(new String(body, Charset.forName("UTF-8")));
            } catch (JSONException ex) {
                rs = HttpResponseStatus.BAD_REQUEST;
                error = ex.getMessage();
                tv.phantombot.console.err.printStackTrace(ex);
            } catch (IllegalStateException ex) {
                rs = HttpResponseStatus.INTERNAL_SERVER_ERROR;
                error = ex.getMessage();
                tv.phantombot.console.err.printStackTrace(ex);
            }

            JSONStringer js = new JSONStringer();
            js.object().key("code").value(rs.code()).key("status").value(rs.reasonPhrase()).key("error").value(error).endObject();
            tv.phantombot.console.debug.println(rs.codeAsText() + " " + method.name() + ": currentProperties.json");
            return HttpServerPageHandler.sendHttpResponse(exchange, rs, js.toString(), "json");
        } else {
            JSONStringer js = new JSONStringer();
            js.object().key("code").value(HttpResponseStatus.METHOD_NOT_ALLOWED.code()).key("status").value(HttpResponseStatus.METHOD_NOT_ALLOWED.reasonPhrase())
                    .key("error").value(method.name() + " not allowed").endObject();
            tv.phantombot.console.debug.println("405");
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.METHOD_NOT_ALLOWED, js.toString(), "json");
        }
    }

}
