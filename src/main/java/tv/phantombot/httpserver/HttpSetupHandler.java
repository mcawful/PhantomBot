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

import io.netty.handler.codec.http.HttpResponseStatus;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;
import java.util.Set;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.http.HttpMethod;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tv.phantombot.CaselessProperties;
import tv.phantombot.CaselessProperties.Transaction;
import tv.phantombot.PhantomBot;
import tv.phantombot.panel.PanelUser.PanelUserHandler;

/**
 * Serves the Bot Setup page
 * <p>
 * Who can open it is decided by {@link com.gmt2001.httpwsserver.auth.WebSecurityConfiguration}, with the logins kept here
 *
 * @author gmt2001
 */
public class HttpSetupHandler implements HttpRequestHandler {

    private volatile HttpBasicAuthenticationHandler authHandler;
    private static final int TOKENLEN = 20;
    private static final Set<String> SECRET_PROPERTIES = Set.of(
            "oauth", "apioauth", "appoauth", "apptoken",
            "refresh", "apirefresh",
            "webauth", "webauthro", "ytauth", "ytauthro",
            "panelpassword", "clientsecret", "discord_token", "youtubekey",
            "httpspassword", "mysqlpass",
            "streamlabskey", "twitchalertskey", "streamelementsjwt", "tipeeestreamkey",
            "bluesky_apppassword"
    );
    private volatile HttpBasicAuthenticationHandler authHandlerToken;
    private volatile String token;

    /**
     * Constructor
     */
    public HttpSetupHandler() {
        this.authHandler = new HttpBasicAuthenticationHandler("PhantomBot Web OAuth", CaselessProperties.instance().getProperty("paneluser", "panel"),
                PanelUserHandler.getConfigPanelPassword(), "/panel/login/");
        this.token = PhantomBot.generateRandomString(TOKENLEN);
        this.authHandlerToken = new HttpBasicAuthenticationHandler("PhantomBot Web OAuth", "Token", this.token, "/panel/login/?message=A+login+for+the+Setup+page+is+available+in+the+console");
    }

    /**
     * Registers this handler for its paths
     *
     * @return this handler
     */
    @Override
    public HttpRequestHandler register() {
        HttpServerPageHandler.registerHttpHandler("/setup", this);
        return this;
    }

    /**
     * Reloads the panel login from the properties
     */
    public void updateAuth() {
        this.authHandler = new HttpBasicAuthenticationHandler("PhantomBot Web Panel", CaselessProperties.instance().getProperty("paneluser", "panel"),
                PanelUserHandler.getConfigPanelPassword(), "/panel/login/");
    }

    /**
     * Gets the checker for the panel login of botlogin.txt, which can open the Setup page while {@code allowpanelusertosetup} is on
     *
     * @return The checker
     */
    public HttpBasicAuthenticationHandler getAuthHandler() {
        return this.authHandler;
    }

    /**
     * Gets the checker for the setup token, the login printed in the console
     *
     * @return The checker
     */
    public HttpBasicAuthenticationHandler getTokenAuthHandler() {
        return this.authHandlerToken;
    }

    /**
     * Replaces the setup token after a request was refused. The login page then tells the user that a new login is in the console
     *
     * @param panelLoginRefused {@code true} if the request had a valid panel login, which {@code allowpanelusertosetup} does not allow
     * @return The new token
     */
    public synchronized String changeToken(boolean panelLoginRefused) {
        String extra = "";
        if (panelLoginRefused) {
            extra = "The+panel+login+is+disabled+for+the+Setup+page%0A";
        }
        this.token = PhantomBot.generateRandomString(TOKENLEN);
        this.authHandlerToken = new HttpBasicAuthenticationHandler("PhantomBot Web OAuth", "Token", this.token, "/panel/login/?message=" + extra + "A+login+for+the+Setup+page+is+available+in+the+console");
        return this.token;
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
                com.gmt2001.Console.debug.println("405 " + method + ": " + HttpServerPageHandler.decodedPath(exchange));
                return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.METHOD_NOT_ALLOWED);
            }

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
            com.gmt2001.Console.debug.println("500 " + method + ": " + HttpServerPageHandler.decodedPath(exchange));
            com.gmt2001.Console.debug.printStackTrace(ex);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * Checks a username and password against the setup token
     *
     * @param user The username
     * @param pass The password, as the SHA-256 of the token in lowercase hex
     * @return {@code true} if the login is valid
     */
    public boolean checkTokenAuthorization(String user, String pass) {
        return this.authHandlerToken.isAuthorized(user, pass);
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
            com.gmt2001.Console.debug.println("200 " + method.name() + ": currentProperties.json");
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
                com.gmt2001.Console.err.printStackTrace(ex);
            } catch (IllegalStateException ex) {
                rs = HttpResponseStatus.INTERNAL_SERVER_ERROR;
                error = ex.getMessage();
                com.gmt2001.Console.err.printStackTrace(ex);
            }

            JSONStringer js = new JSONStringer();
            js.object().key("code").value(rs.code()).key("status").value(rs.reasonPhrase()).key("error").value(error).endObject();
            com.gmt2001.Console.debug.println(rs.codeAsText() + " " + method.name() + ": currentProperties.json");
            return HttpServerPageHandler.sendHttpResponse(exchange, rs, js.toString(), "json");
        } else {
            JSONStringer js = new JSONStringer();
            js.object().key("code").value(HttpResponseStatus.METHOD_NOT_ALLOWED.code()).key("status").value(HttpResponseStatus.METHOD_NOT_ALLOWED.reasonPhrase())
                    .key("error").value(method.name() + " not allowed").endObject();
            com.gmt2001.Console.debug.println("405");
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.METHOD_NOT_ALLOWED, js.toString(), "json");
        }
    }

    /**
     * Calculates the hash code of this handler
     *
     * @return The hash code
     */
    @Override
    public int hashCode() {
        return Objects.hash(authHandler, authHandlerToken, token);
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
        HttpSetupHandler other = (HttpSetupHandler) obj;
        return Objects.equals(authHandler, other.authHandler)
                && Objects.equals(authHandlerToken, other.authHandlerToken) && Objects.equals(token, other.token);
    }
}
