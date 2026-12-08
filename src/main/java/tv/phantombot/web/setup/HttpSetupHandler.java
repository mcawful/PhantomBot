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

import tv.phantombot.util.PathValidator;
import tv.phantombot.web.server.HttpRequestHandler;
import tv.phantombot.web.server.HttpServerPageHandler;
import tv.phantombot.web.server.PbHttpException;
import tv.phantombot.web.server.SignInChain;
import tv.phantombot.web.server.WebHandlerRegistry;

import io.netty.handler.codec.http.HttpResponseStatus;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Set;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.config.CaselessProperties.Transaction;
import tv.phantombot.PhantomBot;

/**
 * Serves the Bot Setup page
 * <p>
 * Who can open it is decided by {@link tv.phantombot.web.security.WebSecurityConfiguration}, with the logins kept here
 *
 * @author gmt2001
 */
@Component
public class HttpSetupHandler implements HttpRequestHandler {

    private static final Set<String> SECRET_PROPERTIES = Set.of(
            "oauth", "apioauth", "appoauth", "apptoken",
            "refresh", "apirefresh",
            "webauth", "webauthro", "ytauth", "ytauthro",
            "panelpassword", "clientsecret", "discord_token", "youtubekey",
            "httpspassword", "mysqlpass",
            "streamlabskey", "twitchalertskey", "streamelementsjwt", "tipeeestreamkey",
            "bluesky_apppassword"
    );
    /**
     * The registered handlers
     */
    private final WebHandlerRegistry registry;

    /**
     * Constructor
     *
     * @param registry the registered handlers, which {@link #register()} adds this handler to
     */
    public HttpSetupHandler(WebHandlerRegistry registry) {
        this.registry = registry;
    }

    /**
     * Registers this handler for its paths
     *
     * @return this handler
     */
    @Override
    public HttpRequestHandler register() {
        this.registry.registerHttpHandler("/setup", SignInChain.SETUP, this);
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
        String method = exchange.getRequest().getMethod().name();

        try {
            String path = HttpServerPageHandler.decodedPath(exchange);

            if (path.endsWith("/currentProperties.json")) {
                return this.currentProperties(exchange, body);
            }

            if (!exchange.getRequest().getMethod().equals(HttpMethod.GET)) {
                return Mono.error(new PbHttpException(HttpResponseStatus.METHOD_NOT_ALLOWED));
            }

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

    /**
     * Checks if a property holds a secret, which the Setup page does not show
     *
     * @param key The property name
     * @return {@code true} if it is a secret
     */
    static boolean isSecretProperty(String key) {
        if (key == null) {
            return false;
        }
        String lower = key.toLowerCase();
        return SECRET_PROPERTIES.contains(lower)
                || lower.endsWith("password")
                || lower.endsWith("pass")
                || lower.endsWith("secret")
                || lower.endsWith("token")
                || lower.endsWith("oauth")
                || lower.endsWith("refresh")
                || lower.endsWith("jwt");
    }

    /**
     * Builds the response with every property that is not a secret
     *
     * @return The response
     */
    static JSONStringer buildCurrentPropertiesJson() {
        JSONStringer js = new JSONStringer();
        js.object().key("code").value(HttpResponseStatus.OK.code()).key("status").value(HttpResponseStatus.OK.reasonPhrase()).key("error").value("");
        js.key("currentProperties").object();
        CaselessProperties.instance().keySet().forEach(k -> {
            String key = (String) k;
            if (!isSecretProperty(key)) {
                js.key(key).value(CaselessProperties.instance().getProperty(key));
            }
        });
        js.endObject().endObject();
        return js;
    }

    /**
     * Reads ({@code GET}) or changes ({@code PATCH}) the properties
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param body The request body, a JSON object of the properties to change
     * @return The {@link Mono} that sends the response
     */
    public Mono<Void> currentProperties(ServerWebExchange exchange, byte[] body) {
        HttpMethod method = exchange.getRequest().getMethod();

        if (method.equals(HttpMethod.GET)) {
            JSONStringer js = buildCurrentPropertiesJson();
            tv.phantombot.console.debug.println("200 " + method.name() + ": currentProperties.json");
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, js.toString(), "json");
        } else if (method.equals(HttpMethod.PATCH)) {
            HttpResponseStatus rs = HttpResponseStatus.NO_CONTENT;
            String error = "";

            try {
                Transaction t = CaselessProperties.instance().startTransaction(Transaction.PRIORITY_MAX);
                JSONObject jo = new JSONObject(new String(body, Charset.forName("UTF-8")));
                jo.keySet().forEach(k -> t.setProperty(k, jo.isNull(k) ? (String) null : "" + jo.get(k)));
                t.commit();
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
