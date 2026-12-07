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
import com.gmt2001.httpwsserver.auth.HttpSharedTokenOrPasswordAuthenticationHandler;
import com.gmt2001.util.Reflect;
import com.scaniatv.LangFileUpdater;
import io.netty.handler.codec.http.HttpResponseStatus;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tv.phantombot.PhantomBot;

/**
 * Serves the API paths for clients that sign in with the {@code webauth} token or the bot's OAuth password
 * <p>
 * The sign-in is checked by {@link com.gmt2001.httpwsserver.auth.WebSecurityConfiguration}, with the credentials kept here
 *
 * @author gmt2001
 */
public class HTTPAuthenticatedHandler implements HttpRequestHandler {

    private static final String[] BLOCKED_DB_QUERY_TABLES = new String[]{"commandtoken", "apisecrets"};
    private volatile HttpSharedTokenOrPasswordAuthenticationHandler authHandler;

    /**
     * Constructor
     *
     * @param webAuth The {@code webauth} token
     * @param myPassword The bot's OAuth password
     */
    public HTTPAuthenticatedHandler(String webAuth, String myPassword) {
        this.authHandler = new HttpSharedTokenOrPasswordAuthenticationHandler(webAuth, myPassword);
    }

    /**
     * Replaces the credentials
     *
     * @param webAuth The {@code webauth} token
     * @param myPassword The bot's OAuth password
     */
    public void updateAuth(String webAuth, String myPassword) {
        this.authHandler = new HttpSharedTokenOrPasswordAuthenticationHandler(webAuth, myPassword);
    }

    /**
     * Registers this handler for its paths
     *
     * @return this handler
     */
    @Override
    public HttpRequestHandler register() {
        HttpServerPageHandler.registerHttpHandler("/authcheck", this);
        HttpServerPageHandler.registerHttpHandler("/dbquery", this);
        HttpServerPageHandler.registerHttpHandler("/games", this);
        HttpServerPageHandler.registerHttpHandler("/get-lang", this);
        HttpServerPageHandler.registerHttpHandler("/inistore", this);
        HttpServerPageHandler.registerHttpHandler("/lang", this);
        HttpServerPageHandler.registerHttpHandler("/logs", this);
        return this;
    }

    /**
     * Gets the checker for the {@code webauth} token and the OAuth password
     *
     * @return The checker
     */
    public HttpSharedTokenOrPasswordAuthenticationHandler getAuthHandler() {
        return this.authHandler;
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
        String path = HttpServerPageHandler.decodedPath(exchange);
        HttpMethod method = exchange.getRequest().getMethod();

        // Must be before the PUT check, which would otherwise send a chat message or command
        if (path.startsWith("/authcheck")) {
            return handleAuthCheck(exchange, path);
        }

        if (method.equals(HttpMethod.PUT)) {
            if (exchange.getRequest().getHeaders().containsHeader("lang-path")) {
                return putLang(exchange, body);
            } else {
                return putIrc(exchange, body);
            }
        } else if (!method.equals(HttpMethod.GET)) {
            com.gmt2001.Console.debug.println("405 " + method.name() + ": " + path);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.METHOD_NOT_ALLOWED);
        }

        if (path.startsWith("/dbquery")) {
            return handleDbQuery(exchange, HttpServerPageHandler.queryParameters(exchange));
        } else if (path.startsWith("/games")) {
            return handleGames(exchange, HttpServerPageHandler.queryParameters(exchange));
        } else if (path.startsWith("/get-lang") || path.startsWith("/lang")) {
            return handleLang(exchange);
        } else if (path.startsWith("/inistore")) {
            return handleIniStore(exchange, path);
        }

        try {
            Path p = Paths.get(".", path);

            if (!PathValidator.isValidPathWebAuth(p.toString()) || !p.toAbsolutePath().startsWith(Paths.get(Reflect.GetExecutionPath(), "./logs"))) {
                com.gmt2001.Console.debug.println("403 " + method.name() + ": " + p.toString());
                return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.FORBIDDEN);
            }

            Mono<Void> refused = HttpServerPageHandler.checkFilePermissions(exchange, p, true);

            if (refused != null) {
                return refused;
            }

            if (Files.isDirectory(p)) {
                return HttpServerPageHandler.listDirectory(exchange, p);
            }

            com.gmt2001.Console.debug.println("200 " + method.name() + ": " + p.toString() + " (" + p.getFileName().toString() + " = "
                    + HttpServerPageHandler.detectContentType(p.getFileName().toString()) + ")");
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, Files.readAllBytes(p), p.getFileName().toString());
        } catch (IOException ex) {
            com.gmt2001.Console.debug.println("500 " + method.name() + ": " + path);
            com.gmt2001.Console.debug.printStackTrace(ex);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * Confirms to an API client that the bot is reachable and that its credentials are valid, without any side effects
     *
     * Requests with invalid credentials have already been rejected with {@code 401 Unauthorized} by
     * {@link com.gmt2001.httpwsserver.auth.WebSecurityConfiguration}
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param path The decoded path of the request
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> handleAuthCheck(ServerWebExchange exchange, String path) {
        HttpMethod method = exchange.getRequest().getMethod();

        if (!method.equals(HttpMethod.GET) && !method.equals(HttpMethod.HEAD)) {
            com.gmt2001.Console.debug.println("405 " + method.name() + ": " + path);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.METHOD_NOT_ALLOWED);
        }

        com.gmt2001.Console.debug.println("200 " + method.name() + ": " + path);
        return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, "PBok");
    }

    /**
     * Reads from the database
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param parameters The query parameters of the request
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> handleDbQuery(ServerWebExchange exchange, Map<String, List<String>> parameters) {
        JSONStringer jsonObject = new JSONStringer();

        if (!parameters.containsKey("table") || parameters.get("table").isEmpty() || parameters.get("table").get(0).isBlank()) {
            jsonObject.object().key("error").value("table not provided").endObject();
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.BAD_REQUEST, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
        }

        String dbTable = parameters.get("table").get(0);
        String dbSection = "";

        if (Arrays.stream(BLOCKED_DB_QUERY_TABLES).anyMatch(t -> t.equalsIgnoreCase(dbTable))) {
            jsonObject.object().key("error").value("table not allowed").endObject();
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.BAD_REQUEST, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
        }

        if (parameters.containsKey("section") && !parameters.get("section").isEmpty() && !parameters.get("section").get(0).isBlank()) {
            dbSection = parameters.get("section").get(0);
        }

        if (parameters.containsKey("tableExists")) {
            jsonObject.object().key("table");
            jsonObject.object();
            jsonObject.key("table_name").value(dbTable);
            jsonObject.key("exists").value(PhantomBot.instance().getDataStore().FileExists(dbTable));
            jsonObject.endObject();
            jsonObject.endObject();

            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
        } else if (!PhantomBot.instance().getDataStore().FileExists(dbTable)) {
            jsonObject.object().key("error").value("table does not exist").endObject();
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.BAD_REQUEST, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
        } else if (parameters.containsKey("keyExists")) {
            if (parameters.get("keyExists").isEmpty() || parameters.get("keyExists").get(0).isBlank()) {
                jsonObject.object().key("error").value("key not provided").endObject();
                return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.BAD_REQUEST, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
            } else {
                jsonObject.object().key("table");
                jsonObject.object();
                jsonObject.key("table_name").value(dbTable);
                jsonObject.key("key").value(parameters.get("keyExists").get(0));
                jsonObject.key("keyExists").value(PhantomBot.instance().getDataStore().HasKey(dbTable, dbSection, parameters.get("keyExists").get(0)));
                jsonObject.endObject();
                jsonObject.endObject();

                return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
            }
        } else if (parameters.containsKey("getData")) {
            if (parameters.get("getData").isEmpty() || parameters.get("getData").get(0).isBlank()) {
                jsonObject.object().key("error").value("key not provided").endObject();
                return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.BAD_REQUEST, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
            } else {
                jsonObject.object().key("table");
                jsonObject.object();
                jsonObject.key("table_name").value(dbTable);
                jsonObject.key("key").value(parameters.get("getData").get(0));
                jsonObject.key("value").value(PhantomBot.instance().getDataStore().GetString(dbTable, dbSection, parameters.get("getData").get(0)));
                jsonObject.endObject();
                jsonObject.endObject();

                return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
            }
        } else if (parameters.containsKey("getKeys")) {
            jsonObject.object();
            jsonObject.key("table");
            jsonObject.object();
            jsonObject.key("table_name").value(dbTable);
            jsonObject.key("keylist").array();

            String[] dbKeys = PhantomBot.instance().getDataStore().GetKeyList(dbTable, dbSection);

            for (String dbKey : dbKeys) {
                jsonObject.object();
                jsonObject.key("key").value(dbKey);
                jsonObject.endObject();
            }
            jsonObject.endArray();
            jsonObject.endObject();
            jsonObject.endObject();

            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
        } else if (parameters.containsKey("getAllRows")) {
            jsonObject.object();
            jsonObject.key("table");
            jsonObject.object();
            jsonObject.key("table_name").value(dbTable);
            jsonObject.key("results").array();

            String[] dbKeys = PhantomBot.instance().getDataStore().GetKeyList(dbTable, dbSection);

            for (String dbKey : dbKeys) {
                jsonObject.object();
                jsonObject.key("key").value(dbKey);
                jsonObject.key("value").value(PhantomBot.instance().getDataStore().GetString(dbTable, dbSection, dbKey));
                jsonObject.endObject();
            }
            jsonObject.endArray();
            jsonObject.endObject();
            jsonObject.endObject();

            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
        } else if (parameters.containsKey("getSortedRows")) {
            jsonObject.object();
            jsonObject.key("table");
            jsonObject.object();
            jsonObject.key("table_name").value(dbTable);
            jsonObject.key("results").array();
            String sortOrder = "DESC";
            String sortLimit = String.valueOf(Integer.MAX_VALUE);
            String sortOffset = "0";

            if (parameters.containsKey("order") && !parameters.get("order").isEmpty() && !parameters.get("order").get(0).isBlank()
                    && parameters.get("order").get(0).equalsIgnoreCase("ASC")) {
                sortOrder = "ASC";
            }

            if (parameters.containsKey("limit") && !parameters.get("limit").isEmpty() && !parameters.get("limit").get(0).isBlank()) {
                sortLimit = parameters.get("limit").get(0);
            }

            if (parameters.containsKey("offset") && !parameters.get("offset").isEmpty() && !parameters.get("offset").get(0).isBlank()) {
                sortOffset = parameters.get("offset").get(0);
            }

            String[] dbKeys = PhantomBot.instance().getDataStore().GetKeysByOrder(dbTable, dbSection, sortOrder, sortLimit, sortOffset);

            for (String dbKey : dbKeys) {
                jsonObject.object();
                jsonObject.key("key").value(dbKey);
                jsonObject.key("value").value(PhantomBot.instance().getDataStore().GetString(dbTable, dbSection, dbKey));
                jsonObject.endObject();
            }
            jsonObject.endArray();
            jsonObject.endObject();
            jsonObject.endObject();

            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
        } else if (parameters.containsKey("getSortedRowsByValue")) {
            jsonObject.object();
            jsonObject.key("table");
            jsonObject.object();
            jsonObject.key("table_name").value(dbTable);
            jsonObject.key("results").array();
            String sortOrder = "DESC";
            String sortLimit = String.valueOf(Integer.MAX_VALUE);
            String sortOffset = "0";

            if (parameters.containsKey("order") && !parameters.get("order").isEmpty() && !parameters.get("order").get(0).isBlank()
                    && parameters.get("order").get(0).equalsIgnoreCase("ASC")) {
                sortOrder = "ASC";
            }

            if (parameters.containsKey("limit") && !parameters.get("limit").isEmpty() && !parameters.get("limit").get(0).isBlank()) {
                sortLimit = parameters.get("limit").get(0);
            }

            if (parameters.containsKey("offset") && !parameters.get("offset").isEmpty() && !parameters.get("offset").get(0).isBlank()) {
                sortOffset = parameters.get("offset").get(0);
            }

            String[] dbKeys = PhantomBot.instance().getDataStore().GetKeysByOrderValue(dbTable, dbSection, sortOrder, sortLimit, sortOffset);

            for (String dbKey : dbKeys) {
                jsonObject.object();
                jsonObject.key("key").value(dbKey);
                jsonObject.key("value").value(PhantomBot.instance().getDataStore().GetString(dbTable, dbSection, dbKey));
                jsonObject.endObject();
            }
            jsonObject.endArray();
            jsonObject.endObject();
            jsonObject.endObject();

            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
        } else {
            jsonObject.object().key("error").value("malformed request").endObject();
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.BAD_REQUEST, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
        }
    }

    /**
     * Searches the list of game names
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param parameters The query parameters of the request
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> handleGames(ServerWebExchange exchange, Map<String, List<String>> parameters) {
        if (!parameters.containsKey("search") || parameters.get("search").isEmpty() || parameters.get("search").get(0).isBlank()) {
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, "[]".getBytes(Charset.forName("UTF-8")), "json");
        }

        try {
            String data = Files.readString(Paths.get("./web/panel/js/utils/gamesList.txt"));
            String search = parameters.get("search").get(0).toLowerCase();

            JSONStringer stringer = new JSONStringer();
            stringer.array();

            for (String g : data.split("\n")) {
                if (g.toLowerCase().startsWith(search)) {
                    stringer.object().key("game").value(g.replace("\r", "")).endObject();
                }
            }

            stringer.endArray();
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, stringer.toString().getBytes(Charset.forName("UTF-8")), "json");
        } catch (IOException ex) {
            com.gmt2001.Console.debug.println("500");
            com.gmt2001.Console.debug.printStackTrace(ex);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * Sends a table of the database in INI format
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param path The decoded path of the request
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> handleIniStore(ServerWebExchange exchange, String path) {
        if (path.length() <= 10) {
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.NOT_FOUND);
        }

        String iniStore = path.substring(10);
        iniStore = iniStore.replace(".ini", "");

        String[] sections = PhantomBot.instance().getDataStore().GetCategoryList(iniStore);
        String outputString = "";

        for (String section : sections) {
            if (section != null && !section.equals("")) {
                outputString += "\r\n\r\n[" + section + "]";
            }

            String[] keys = PhantomBot.instance().getDataStore().GetKeyList(iniStore, section);

            for (String key : keys) {
                String value = PhantomBot.instance().getDataStore().GetString(iniStore, section, key);
                outputString += "\r\n" + key + "=" + value;
            }
        }

        return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, outputString.getBytes(Charset.forName("UTF-8")), "plain");
    }

    /**
     * Sends a custom language file, or the list of language files
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> handleLang(ServerWebExchange exchange) {
        HttpHeaders headers = exchange.getRequest().getHeaders();
        String method = exchange.getRequest().getMethod().name();

        if (headers.containsHeader("lang-path")) {
            com.gmt2001.Console.debug.println("200" + method + ": lang " + headers.getFirst("lang-path"));
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, LangFileUpdater.getCustomLang(headers.getFirst("lang-path")).getBytes(Charset.forName("UTF-8")), "plain");
        } else {
            com.gmt2001.Console.debug.println("200" + method + ": get-lang");
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, String.join("\n", LangFileUpdater.getLangFiles()).getBytes(Charset.forName("UTF-8")), "plain");
        }
    }

    /**
     * Sends a chat message, or runs a command if the message starts with {@code !}
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param content The request body
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> putIrc(ServerWebExchange exchange, byte[] content) {
        HttpHeaders headers = exchange.getRequest().getHeaders();
        String user = headers.getFirst("user");
        String msg = headers.getFirst("message");
        String body = new String(content, Charset.forName("UTF-8"));
        if (body.length() > 0 && body.startsWith("{") && body.endsWith("}")) {
            try {
                JSONObject jso = new JSONObject(body);
                if (jso.has("user")) {
                    user = jso.getString("user");
                }
                if (jso.has("message")) {
                    msg = jso.getString("message");
                }
            } catch (JSONException ex) {
                com.gmt2001.Console.err.logStackTrace(ex);
            }
        }

        if (user == null || msg == null || user.isBlank() || msg.isBlank()) {
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.BAD_REQUEST);
        }

        if (msg.charAt(0) == '!') {
            PhantomBot.instance().handleCommand(user, msg.substring(1));
        } else if (PhantomBot.instance().getSession() != null) {
            if (msg.startsWith("\\!")) {
                msg = msg.substring(1);
            }
            PhantomBot.instance().getSession().say(msg);
        } else {
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.SERVICE_UNAVAILABLE);
        }

        com.gmt2001.Console.debug.println("200" + exchange.getRequest().getMethod().name() + ": irc " + user + " -> " + msg);
        return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, "event posted".getBytes(Charset.forName("UTF-8")), "plain");
    }

    /**
     * Saves a custom language file
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param content The request body, the new contents of the file
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> putLang(ServerWebExchange exchange, byte[] content) {
        String langPath = exchange.getRequest().getHeaders().getFirst("lang-path");
        String method = exchange.getRequest().getMethod().name();
        JSONStringer jso = new JSONStringer();
        LangFileUpdater.updateCustomLang(new String(content, Charset.forName("UTF-8")), langPath, jso);

        JSONObject j;
        try {
            j = new JSONObject(jso.toString());
        } catch (JSONException ex) {
            com.gmt2001.Console.debug.println("500" + method + ": lang " + langPath);
            com.gmt2001.Console.err.logStackTrace(ex);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.INTERNAL_SERVER_ERROR, "Unable to Check Success.".getBytes(Charset.forName("UTF-8")), "plain");
        }
        if (j.getBoolean("success")) {
            com.gmt2001.Console.debug.println("200" + method + ": lang " + langPath);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, "File Updated.".getBytes(Charset.forName("UTF-8")), "plain");
        } else {
            com.gmt2001.Console.debug.println("500" + method + ": lang " + langPath);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.INTERNAL_SERVER_ERROR, j.getJSONArray("errors").getJSONObject(0).getString("detail").getBytes(Charset.forName("UTF-8")), "plain");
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
     * Checks if another object is a handler with the same credentials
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
        HTTPAuthenticatedHandler other = (HTTPAuthenticatedHandler) obj;
        return Objects.equals(authHandler, other.authHandler);
    }

}
