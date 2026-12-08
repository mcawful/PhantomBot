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
package tv.phantombot.integration;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONObject;

import tv.phantombot.web.passkeys.SimulatedAuthenticator;

/**
 * Talks to a throwaway bot's passkey endpoints and panel socket as the login page and the panel do
 *
 * @author mcawful
 */
final class PasskeyClient {

    private static final Pattern SETUP_LINK = Pattern.compile("#setup=([A-Za-z0-9_-]+)");

    /**
     * The answer to a passkey request
     *
     * @param status the status code
     * @param body the JSON body; empty if there is none
     * @param cookie the {@code Set-Cookie} value, or {@code null}
     */
    record Answer(int status, JSONObject body, String cookie) {

        /**
         * Returns the session cookie as a {@code Cookie} header value
         *
         * @return {@code pbpanelsession=...}, or {@code null}
         */
        String session() {
            return this.cookie == null ? null : this.cookie.split(";")[0];
        }
    }

    private final ThrowawayBot bot;
    private final String origin;

    /**
     * A client on the bot, using {@code http://localhost:<port>} as the page's origin
     *
     * @param bot the bot
     */
    PasskeyClient(ThrowawayBot bot) {
        this.bot = bot;
        this.origin = "http://localhost:" + bot.port();
    }

    /**
     * Returns the origin of the page
     *
     * @return the origin
     */
    String origin() {
        return this.origin;
    }

    /**
     * Sends a POST request to a passkey endpoint
     *
     * @param path the path after {@code /panel/login/passkey/}
     * @param contentType the {@code Content-Type}, or {@code null}
     * @param origin the {@code Origin}, or {@code null}
     * @param body the body
     * @param cookie the {@code Cookie}, or {@code null}
     * @return the answer
     */
    Answer post(String path, String contentType, String origin, String body, String cookie) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(this.bot.uri("/panel/login/passkey/" + path)).timeout(Duration.ofSeconds(10))
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (contentType != null) {
            request.header("Content-Type", contentType);
        }
        if (origin != null) {
            request.header("Origin", origin);
        }
        if (cookie != null) {
            request.header("Cookie", cookie);
        }
        return answer(this.bot.client().send(request.build(), HttpResponse.BodyHandlers.ofString()));
    }

    private static Answer answer(HttpResponse<String> res) {
        return new Answer(res.statusCode(), res.body().isEmpty() ? new JSONObject() : new JSONObject(res.body()),
                res.headers().firstValue("set-cookie").orElse(null));
    }

    /**
     * Asks whether a session cookie is signed in
     *
     * @param cookie the session cookie
     * @return the answer: {@code authenticated} and {@code username}
     */
    JSONObject session(String cookie) throws IOException, InterruptedException {
        return answer(this.bot.client().send(HttpRequest.newBuilder(this.bot.uri("/panel/login/passkey/session")).timeout(Duration.ofSeconds(10))
                .header("Cookie", cookie).build(), HttpResponse.BodyHandlers.ofString())).body();
    }

    /**
     * Asks for the registration options of a setup link
     *
     * @param token the link's token
     * @param origin the {@code Origin}
     * @return the answer
     */
    Answer setupOptions(String token, String origin) throws IOException, InterruptedException {
        return this.post("setup/options", "application/json", origin, new JSONObject().put("token", token).toString(), null);
    }

    /**
     * Adds a passkey with a setup link, as the login page does
     *
     * @param token the link's token
     * @param auth the authenticator
     * @param clientOrigin the origin the authenticator reports
     * @param remember the {@code remember} choice
     * @return the answer to the verify request, or to the options request if that failed
     */
    Answer useLink(String token, SimulatedAuthenticator auth, String clientOrigin, String remember) throws IOException, InterruptedException {
        Answer options = this.setupOptions(token, this.origin);
        if (options.status() != 200) {
            return options;
        }
        JSONObject credential = auth.create(options.body().getString("challenge"), this.origin, clientOrigin);
        return this.post("setup/verify", "application/json", this.origin, credential.put("token", token).put("remember", remember).toString(), null);
    }

    /**
     * Adds a passkey with a setup link, kept for 24 hours
     *
     * @param token the link's token
     * @param auth the authenticator
     * @return the answer
     */
    Answer useLink(String token, SimulatedAuthenticator auth) throws IOException, InterruptedException {
        return this.useLink(token, auth, this.origin, "24");
    }

    /**
     * Signs in with a passkey, as the login page does
     *
     * @param auth the authenticator
     * @param origin the {@code Origin} of the verify request
     * @param remember the {@code remember} choice
     * @return the answer to the verify request
     */
    Answer signIn(SimulatedAuthenticator auth, String origin, String remember) throws IOException, InterruptedException, GeneralSecurityException {
        Answer options = this.post("options", null, this.origin, "", null);
        JSONObject credential = auth.get(options.body().getString("challenge"), this.origin).put("remember", remember);
        return this.post("verify", "application/json", origin, credential.toString(), null);
    }

    /**
     * Signs in with a passkey, kept for 24 hours
     *
     * @param auth the authenticator
     * @return the answer
     */
    Answer signIn(SimulatedAuthenticator auth) throws IOException, InterruptedException, GeneralSecurityException {
        return this.signIn(auth, this.origin, "24");
    }

    /**
     * Opens the panel socket from the page's origin
     *
     * @param headers more handshake headers
     * @param token the token of the first frame
     * @return the connection, signed in
     */
    PanelSocket socket(Map<String, String> headers, String token) throws IOException, InterruptedException {
        Map<String, String> all = new HashMap<>(headers);
        all.put("Origin", this.origin);
        return PanelSocket.open(this.bot, token, all);
    }

    /**
     * Opens the panel socket from the page's origin, signed in by its handshake
     *
     * @param header {@code Authorization} or {@code Cookie}
     * @param value the header value
     * @return the connection
     */
    PanelSocket socket(String header, String value) throws IOException, InterruptedException {
        return this.socket(Map.of(header, value), "");
    }

    /**
     * Sends a passkey action on a panel connection
     *
     * @param panel the connection
     * @param request the action, with {@code action} and its fields
     * @return the result
     */
    static JSONObject action(PanelSocket panel, JSONObject request) throws IOException, InterruptedException {
        return (JSONObject) panel.query("panelUserRO", new JSONObject().put("passkey", request));
    }

    /**
     * Sends a passkey action without fields
     *
     * @param panel the connection
     * @param action the action name
     * @return the result
     */
    static JSONObject action(PanelSocket panel, String action) throws IOException, InterruptedException {
        return action(panel, new JSONObject().put("action", action));
    }

    /**
     * Registers a passkey on a panel connection, as the panel's Manage Passkeys does
     *
     * @param panel the connection
     * @param auth the authenticator
     * @return the result of the register action
     */
    JSONObject register(PanelSocket panel, SimulatedAuthenticator auth) throws IOException, InterruptedException {
        JSONObject options = action(panel, "options");
        if (!options.has("challenge")) {
            return options;
        }
        return action(panel, auth.create(options.getString("challenge"), this.origin).put("action", "register").put("name", "Test key"));
    }

    /**
     * Returns the IDs of the passkeys listed on a connection
     *
     * @param panel the connection
     * @return the passkey IDs
     */
    static List<String> list(PanelSocket panel) throws IOException, InterruptedException {
        return action(panel, "list").getJSONArray("passkeys").toList().stream().map(p -> (String) ((Map<?, ?>) p).get("id")).toList();
    }

    /**
     * Makes a setup link with the console command
     *
     * @param user the user name
     * @return the link's token
     */
    String consoleLink(String user) throws IOException, InterruptedException {
        String out = this.bot.consoleCommand("paneluser setuplink " + user, "If the panel is opened on another address");
        return lastToken(out);
    }

    /**
     * Returns the token of the last setup link in a text
     *
     * @param text console output
     * @return the token, or {@code null}
     */
    static String lastToken(String text) {
        Matcher m = SETUP_LINK.matcher(text);
        String token = null;
        while (m.find()) {
            token = m.group(1);
        }
        return token;
    }

    /**
     * Signs in with the remote login, as the Remote Panel does
     *
     * @param bot the bot
     * @param user the user name
     * @param digest the password digest
     * @return the answer
     */
    static JSONObject remoteLogin(ThrowawayBot bot, String user, String digest) throws InterruptedException {
        List<String> got = WsConversation.converse(bot, "/ws/panel/login", Duration.ofMillis(1500),
                new JSONObject().put("remote", true).put("query", "login").put("params", new JSONObject().put("type", "Auth")
                        .put("user", user).put("pass", digest)).toString());
        return new JSONObject(got.get(1));
    }
}
