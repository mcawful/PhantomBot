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
package tv.phantombot.web.passkeys;

import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.http.HttpHeaders;
import org.springframework.web.server.ServerWebExchange;

import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.server.WsSession;

import reactor.core.publisher.Mono;

/**
 * Passkey registration, management and sign-in for {@link PanelUser panel users}.
 *
 * @author mcawful
 * @deprecated Inject {@link PasskeyService}, {@link PasskeyStore}, {@link PasskeyWsActions} or {@link PasskeyHttpEndpoint}
 */
@Deprecated
public final class PanelPasskeyHandler {

    /**
     * Utility class (not instantiable).
     */
    private PanelPasskeyHandler() {
    }

    /**
     * Handles a {@code passkey} query on the panel websocket
     *
     * @param session the {@link WsSession} of the websocket
     * @param user the authenticated {@link PanelUser}
     * @param request the {@code passkey} object of the query, which must have an {@code action}
     * @param response the {@link JSONStringer} to write the single result value to
     * @deprecated Inject {@link PasskeyWsActions} and use {@link PasskeyWsActions#handle(WsSession, PanelUser, JSONObject, JSONStringer)}
     */
    @Deprecated
    public static void handleWs(WsSession session, PanelUser user, JSONObject request, JSONStringer response) {
        PhantomBotApplication.getBean(PasskeyWsActions.class).handle(session, user, request, response);
    }

    /**
     * Handles a request to {@code /panel/login/passkey/}
     *
     * @param exchange the {@link ServerWebExchange} of the request
     * @param body the request body
     * @return the {@link Mono} that sends the response
     * @deprecated Inject {@link PasskeyHttpEndpoint} and use {@link PasskeyHttpEndpoint#handle(ServerWebExchange, byte[])}
     */
    @Deprecated
    public static Mono<Void> handleHttp(ServerWebExchange exchange, byte[] body) {
        return PhantomBotApplication.getBean(PasskeyHttpEndpoint.class).handle(exchange, body);
    }

    /**
     * Removes all passkeys and setup links of a panel user and ends their sessions
     *
     * @param username the user's name
     * @deprecated Inject {@link PasskeyStore} and use {@link PasskeyStore#removeCredentials(String)}
     */
    @Deprecated
    public static void deletePasskeys(String username) {
        PhantomBotApplication.getBean(PasskeyStore.class).removeCredentials(username);
    }

    /**
     * Moves all passkeys of a panel user to a new username and ends their sessions
     *
     * @param username the user's current name
     * @param newUsername the user's new name
     * @deprecated Inject {@link PasskeyStore} and use {@link PasskeyStore#moveCredentials(String, String)}
     */
    @Deprecated
    public static void renamePasskeys(String username, String newUsername) {
        PhantomBotApplication.getBean(PasskeyStore.class).moveCredentials(username, newUsername);
    }

    /**
     * Creates a one-time link that lets a panel user add a passkey without signing in
     *
     * @param username the user's name
     * @return the token of the link, which goes after {@code /panel/login/#setup=}
     * @throws IllegalArgumentException if the user does not exist or can not use passkeys
     * @deprecated Inject {@link PasskeyService} and use {@link PasskeyService#createSetupLink(String)}
     */
    @Deprecated
    public static String createSetupLink(String username) {
        return PhantomBotApplication.getBean(PasskeyService.class).createSetupLink(username);
    }

    /**
     * Prints a setup link in the console
     *
     * @param token the token of the link
     * @deprecated Inject {@link PasskeyService} and use {@link PasskeyService#printSetupLink(String)}
     */
    @Deprecated
    public static void printSetupLink(String token) {
        PhantomBotApplication.getBean(PasskeyService.class).printSetupLink(token);
    }

    /**
     * Prints a setup link for the main login from botlogin.txt while it has no passkey
     *
     * @param newPassword {@code true} if the bot has just created the panel password
     * @deprecated Inject {@link PasskeyService} and use {@link PasskeyService#printStartupSetupLink(boolean)}
     */
    @Deprecated
    public static void printStartupSetupLink(boolean newPassword) {
        PhantomBotApplication.getBean(PasskeyService.class).printStartupSetupLink(newPassword);
    }

    /**
     * Finds the main login from botlogin.txt if a request carries a passkey session of it
     *
     * @param headers the request headers
     * @return the {@link PanelUser} of the main login; {@code null} if the request has no valid session of it
     * @deprecated Inject {@link PasskeyService} and use {@link PasskeyService#mainLoginSessionUser(HttpHeaders)}
     */
    @Deprecated
    public static PanelUser getMainLoginSessionUser(HttpHeaders headers) {
        return PhantomBotApplication.getBean(PasskeyService.class).mainLoginSessionUser(headers);
    }
}
