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
package tv.phantombot.web.api;

import io.netty.handler.codec.http.HttpResponseStatus;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import tv.phantombot.script.CommandDispatcher;
import tv.phantombot.twitch.tmi.ChatConnectionService;
import tv.phantombot.util.PathValidator;
import tv.phantombot.util.Reflect;
import tv.phantombot.web.data.DatabaseQueryService;
import tv.phantombot.web.panel.LangFileService;
import tv.phantombot.web.server.HttpRequestHandler;
import tv.phantombot.web.server.HttpServerPageHandler;
import tv.phantombot.web.server.PbHttpException;
import tv.phantombot.web.server.SignInChain;
import tv.phantombot.web.server.WebController;
import tv.phantombot.web.server.WebRoute;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Controller;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Serves the API paths for clients that sign in with the {@code webauth} token or the bot's OAuth password
 * <p>
 * The sign-in is checked by {@link tv.phantombot.web.security.WebSecurityConfiguration}. Each path also covers the longer paths that start
 * with it, and every path except {@code /authcheck} takes a chat {@code PUT}
 *
 * @author gmt2001
 */
@Controller
public class ApiController implements WebController {

    /**
     * The database reads of {@code /dbquery} and {@code /inistore}
     */
    private final DatabaseQueryService database;
    /**
     * The custom language files of {@code /lang}
     */
    private final LangFileService langFiles;
    /**
     * Sends the commands of a chat {@code PUT} request to the scripts
     */
    private final CommandDispatcher commandDispatcher;
    /**
     * Holds the chat session that the messages of a chat {@code PUT} request are sent to
     */
    private final ChatConnectionService chatConnectionService;

    /**
     * Constructor
     *
     * @param database the database reads of {@code /dbquery} and {@code /inistore}
     * @param langFiles the custom language files of {@code /lang}
     * @param commandDispatcher sends the commands of a chat {@code PUT} request to the scripts
     * @param chatConnectionService holds the chat session that the messages of a chat {@code PUT} request are sent to
     */
    public ApiController(DatabaseQueryService database, LangFileService langFiles, CommandDispatcher commandDispatcher,
            ChatConnectionService chatConnectionService) {
        this.database = database;
        this.langFiles = langFiles;
        this.commandDispatcher = commandDispatcher;
        this.chatConnectionService = chatConnectionService;
    }

    /**
     * Lists the API paths
     * <p>
     * {@code /authcheck} only answers {@code 200} or {@code 405}, so it is answered without blocking
     *
     * @return the paths, all behind {@link SignInChain#API}
     */
    @Override
    public List<WebRoute> routes() {
        return List.of(
                new WebRoute("/authcheck", SignInChain.API, (exchange, body) -> this.handleAuthCheck(exchange, HttpServerPageHandler.decodedPath(exchange)),
                        exchange -> true),
                new WebRoute("/dbquery", SignInChain.API, this.getOrPut((exchange, body) -> this.handleDbQuery(exchange, HttpServerPageHandler.queryParameters(exchange)))),
                new WebRoute("/games", SignInChain.API, this.getOrPut((exchange, body) -> this.handleGames(exchange, HttpServerPageHandler.queryParameters(exchange)))),
                new WebRoute("/get-lang", SignInChain.API, this.getOrPut((exchange, body) -> this.handleLang(exchange))),
                new WebRoute("/inistore", SignInChain.API, this.getOrPut((exchange, body) -> this.handleIniStore(exchange, HttpServerPageHandler.decodedPath(exchange)))),
                new WebRoute("/lang", SignInChain.API, this.getOrPut((exchange, body) -> this.handleLang(exchange))),
                new WebRoute("/logs", SignInChain.API, this.getOrPut((exchange, body) -> this.handleLogs(exchange))));
    }

    /**
     * Answers a {@code GET} request with the given handler, and a {@code PUT} request by saving a custom language file if it has a
     * {@code lang-path} header, or else by sending a chat message or command; any other method gets {@code 405}
     *
     * @param get answers a {@code GET} request
     * @return the handler of the path
     */
    private HttpRequestHandler getOrPut(HttpRequestHandler get) {
        return (exchange, body) -> {
            HttpMethod method = exchange.getRequest().getMethod();

            if (method.equals(HttpMethod.PUT)) {
                if (exchange.getRequest().getHeaders().containsHeader("lang-path")) {
                    return this.putLang(exchange, body);
                } else {
                    return this.putIrc(exchange, body);
                }
            } else if (!method.equals(HttpMethod.GET)) {
                return Mono.error(new PbHttpException(HttpResponseStatus.METHOD_NOT_ALLOWED));
            }

            return get.handleRequest(exchange, body);
        };
    }

    /**
     * Sends a file of the {@code logs} folder, or lists a folder of it
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> handleLogs(ServerWebExchange exchange) {
        String path = HttpServerPageHandler.decodedPath(exchange);

        try {
            Path p = Paths.get(".", path);

            if (!PathValidator.isValidPathWebAuth(p.toString()) || !p.toAbsolutePath().startsWith(Paths.get(Reflect.GetExecutionPath(), "./logs"))) {
                return Mono.error(new PbHttpException(HttpResponseStatus.FORBIDDEN));
            }

            Mono<Void> refused = HttpServerPageHandler.checkFilePermissions(exchange, p, true);

            if (refused != null) {
                return refused;
            }

            if (Files.isDirectory(p)) {
                return HttpServerPageHandler.listDirectory(exchange, p);
            }

            tv.phantombot.console.debug.println("200 GET: " + p.toString() + " (" + p.getFileName().toString() + " = "
                    + HttpServerPageHandler.detectContentType(p.getFileName().toString()) + ")");
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, Files.readAllBytes(p), p.getFileName().toString());
        } catch (IOException ex) {
            return Mono.error(new PbHttpException(HttpResponseStatus.INTERNAL_SERVER_ERROR, ex));
        }
    }

    /**
     * Confirms to an API client that the bot is reachable and that its credentials are valid, without any side effects
     * <p>
     * Requests with invalid credentials have already been rejected with {@code 401 Unauthorized} by
     * {@link tv.phantombot.web.security.WebSecurityConfiguration}
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param path The decoded path of the request
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> handleAuthCheck(ServerWebExchange exchange, String path) {
        HttpMethod method = exchange.getRequest().getMethod();

        if (!method.equals(HttpMethod.GET) && !method.equals(HttpMethod.HEAD)) {
            return Mono.error(new PbHttpException(HttpResponseStatus.METHOD_NOT_ALLOWED));
        }

        tv.phantombot.console.debug.println("200 " + method.name() + ": " + path);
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

        if (this.database.isBlocked(dbTable)) {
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
            jsonObject.key("exists").value(this.database.exists(dbTable));
            jsonObject.endObject();
            jsonObject.endObject();

            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
        } else if (!this.database.exists(dbTable)) {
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
                jsonObject.key("keyExists").value(this.database.hasKey(dbTable, dbSection, parameters.get("keyExists").get(0)));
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
                jsonObject.key("value").value(this.database.get(dbTable, dbSection, parameters.get("getData").get(0)));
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

            String[] dbKeys = this.database.keys(dbTable, dbSection);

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

            String[] dbKeys = this.database.keys(dbTable, dbSection);

            this.database.writeRows(jsonObject, dbTable, dbSection, dbKeys);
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

            String[] dbKeys = this.database.keysByOrder(dbTable, dbSection, sortOrder, sortLimit, sortOffset);

            this.database.writeRows(jsonObject, dbTable, dbSection, dbKeys);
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

            String[] dbKeys = this.database.keysByValueOrder(dbTable, dbSection, sortOrder, sortLimit, sortOffset, false);

            this.database.writeRows(jsonObject, dbTable, dbSection, dbKeys);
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
     * Searches the list of game names; with no list, as on an install without the panel's games list, nothing is found
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param parameters The query parameters of the request
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> handleGames(ServerWebExchange exchange, Map<String, List<String>> parameters) {
        if (!parameters.containsKey("search") || parameters.get("search").isEmpty() || parameters.get("search").get(0).isBlank()) {
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, "[]".getBytes(Charset.forName("UTF-8")), "json");
        }

        Path list = Paths.get("./web/panel/js/utils/gamesList.txt");

        if (Files.notExists(list)) {
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, "[]".getBytes(Charset.forName("UTF-8")), "json");
        }

        try {
            String data = Files.readString(list);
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
            return Mono.error(new PbHttpException(HttpResponseStatus.INTERNAL_SERVER_ERROR, ex));
        }
    }

    /**
     * Sends a table of the database in INI format. A table the API does not give out is answered with {@code 400}, as on {@code /dbquery}
     *
     * @param exchange The {@link ServerWebExchange} of the request
     * @param path The decoded path of the request
     * @return The {@link Mono} that sends the response
     */
    private Mono<Void> handleIniStore(ServerWebExchange exchange, String path) {
        if (path.length() <= 10) {
            return Mono.error(new PbHttpException(HttpResponseStatus.NOT_FOUND));
        }

        String iniStore = path.substring(10);
        iniStore = iniStore.replace(".ini", "");

        if (this.database.isBlocked(iniStore)) {
            JSONStringer jsonObject = new JSONStringer();
            jsonObject.object().key("error").value("table not allowed").endObject();
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.BAD_REQUEST, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json");
        }

        String outputString = this.database.iniText(iniStore);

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
            tv.phantombot.console.debug.println("200" + method + ": lang " + headers.getFirst("lang-path"));
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, this.langFiles.getCustomLang(headers.getFirst("lang-path")).getBytes(Charset.forName("UTF-8")), "plain");
        } else {
            tv.phantombot.console.debug.println("200" + method + ": get-lang");
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, String.join("\n", this.langFiles.getLangFiles()).getBytes(Charset.forName("UTF-8")), "plain");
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
                tv.phantombot.console.err.logStackTrace(ex);
            }
        }

        if (user == null || msg == null || user.isBlank() || msg.isBlank()) {
            return Mono.error(new PbHttpException(HttpResponseStatus.BAD_REQUEST));
        }

        if (msg.charAt(0) == '!') {
            this.commandDispatcher.handleCommand(user, msg.substring(1));
        } else if (this.chatConnectionService.getSession() != null) {
            if (msg.startsWith("\\!")) {
                msg = msg.substring(1);
            }
            this.chatConnectionService.getSession().say(msg);
        } else {
            return Mono.error(new PbHttpException(HttpResponseStatus.SERVICE_UNAVAILABLE));
        }

        tv.phantombot.console.debug.println("200" + exchange.getRequest().getMethod().name() + ": irc " + user + " -> " + msg);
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
        // A failed save writes errors objects before the success object, so the objects are collected in an array and the first is read
        JSONStringer jso = new JSONStringer();
        jso.array();
        this.langFiles.updateCustomLang(new String(content, Charset.forName("UTF-8")), langPath, jso);
        jso.endArray();

        JSONObject j;
        try {
            j = new JSONArray(jso.toString()).getJSONObject(0);
        } catch (JSONException ex) {
            tv.phantombot.console.debug.println("500" + method + ": lang " + langPath);
            tv.phantombot.console.err.logStackTrace(ex);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.INTERNAL_SERVER_ERROR, "Unable to Check Success.".getBytes(Charset.forName("UTF-8")), "plain");
        }
        if (j.optBoolean("success")) {
            tv.phantombot.console.debug.println("200" + method + ": lang " + langPath);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, "File Updated.".getBytes(Charset.forName("UTF-8")), "plain");
        } else {
            tv.phantombot.console.debug.println("500" + method + ": lang " + langPath);
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.INTERNAL_SERVER_ERROR, j.getJSONArray("errors").getJSONObject(0).getString("detail").getBytes(Charset.forName("UTF-8")), "plain");
        }
    }

}
