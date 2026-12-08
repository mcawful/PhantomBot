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
import org.springframework.stereotype.Component;

import tv.phantombot.web.panel.user.PanelResult;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.panel.user.PanelUserHandler.PanelMessage;
import tv.phantombot.web.panel.user.PanelUserRepository;
import tv.phantombot.web.panel.user.PanelUserService;
import tv.phantombot.web.security.WsSharedRWTokenAuthenticationHandler;
import tv.phantombot.web.server.WsSession;

/**
 * Answers the {@code passkey} queries of the panel websocket: registering, listing and removing the passkeys of the
 * signed-in user, turning their password off or setting one, and making setup links. The websocket is authenticated,
 * so a user can only ever touch their own passkeys; a setup link is made by someone who can manage panel users
 *
 * @author mcawful
 */
@Component
public final class PasskeyWsActions {

    /**
     * The challenge of the registration that is in progress on a websocket
     */
    private static final String ATTR_CHALLENGE = "passkeyChallenge";

    private final PasskeyService passkeys;
    private final PasskeyStore store;
    private final PasskeyVerifier verifier;
    private final PanelUserRepository users;
    private final PanelUserService userService;

    /**
     * Constructor
     *
     * @param passkeys the passkeys of panel users
     * @param store the stored passkeys and setup links
     * @param verifier makes the registration challenges
     * @param users the panel users
     * @param userService turns passwords off and sets them
     */
    public PasskeyWsActions(PasskeyService passkeys, PasskeyStore store, PasskeyVerifier verifier, PanelUserRepository users,
            PanelUserService userService) {
        this.passkeys = passkeys;
        this.store = store;
        this.verifier = verifier;
        this.users = users;
        this.userService = userService;
    }

    /**
     * Handles a {@code passkey} query on the panel websocket
     *
     * @param session the {@link WsSession} of the websocket
     * @param user the authenticated {@link PanelUser}
     * @param request the {@code passkey} object of the query, which must have an {@code action}
     * @param response the {@link JSONStringer} to write the single result value to
     */
    public void handle(WsSession session, PanelUser user, JSONObject request, JSONStringer response) {
        JSONObject result = new JSONObject();
        String action = request.optString("action");

        try {
            PanelUser current = this.users.findByName(user.getUsername());

            // A connection stays open, with the user it loaded when it was opened, after that user is disabled or
            // their password is reset. Whoever holds it could otherwise register a passkey and keep their access,
            // so a token alone is not enough, and neither is a login that is no longer the stored one
            if (!this.passkeys.canUse(user) || !Boolean.TRUE.equals(session.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_HANDSHAKE_AUTH))
                    || current == null || !current.isEnabled() || !current.getPassword().equals(user.getPassword())) {
                throw new IllegalArgumentException("Passkeys are not available for this login");
            }

            if (action.equals("options")) {
                result = this.createRegistrationOptions(session, user);
            } else if (action.equals("register")) {
                this.register(session, user, request);
                result.put("success", "Passkey added");
            } else if (action.equals("list")) {
                result.put("passkeys", this.passkeys.list(user));
            } else if (action.equals("delete")) {
                this.passkeys.delete(user, request.optString("id"));
                result.put("success", "Passkey removed");
            } else if (action.equals("passwordOff")) {
                // A passkey session shows the user can sign in with a passkey on this address, so nobody locks
                // themselves out, and a connection opened with the password can not do this
                PanelSession panelSession = session.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_SESSION);

                result = this.store.locked(() -> {
                    if (panelSession == null || !panelSession.isValid()) {
                        throw new IllegalArgumentException("Sign in with a passkey before you turn off your password");
                    }

                    return toResult(this.userService.removePassword(current));
                });
            } else if (action.equals("setPassword")) {
                result = toResult(this.userService.setPassword(current, request.optString("password")));
            } else if (action.equals("setupLink")) {
                PanelUser target = this.users.findByName(request.optString("username"));

                if (!user.canManageUsers()) {
                    throw new IllegalArgumentException(PanelMessage.CanNotManageError.getMessage());
                }

                // The main login from botlogin.txt adds its passkeys itself, or gets a link from the console
                if (target == null || !target.canBeEdited()) {
                    throw new IllegalArgumentException(PanelMessage.UserNotFound.getMessage());
                }

                result.put("token", this.passkeys.createSetupLink(target.getUsername()));
            } else {
                result.put("error", "Unknown passkey action");
            }
        } catch (IllegalArgumentException ex) {
            result = new JSONObject().put("error", ex.getMessage());
        }

        response.value(result);
    }

    /**
     * Starts a registration and builds the options for {@code navigator.credentials.create()}
     *
     * @param session the {@link WsSession} of the websocket
     * @param user the authenticated {@link PanelUser}
     * @return the options; binary values are base64url encoded
     */
    private JSONObject createRegistrationOptions(WsSession session, PanelUser user) {
        String challenge = this.verifier.createChallenge();
        JSONObject options = this.passkeys.registrationOptions(session.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_ORIGIN), user, challenge);

        session.setAttribute(ATTR_CHALLENGE, challenge);
        return options;
    }

    /**
     * Verifies the response to {@code navigator.credentials.create()} and stores the passkey
     *
     * @param session the {@link WsSession} of the websocket
     * @param user the authenticated {@link PanelUser}
     * @param request the query, with {@code id}, {@code clientDataJSON}, {@code authenticatorData},
     *                {@code publicKey} (all base64url encoded) and an optional {@code name}
     * @throws IllegalArgumentException if the registration is not valid
     */
    private void register(WsSession session, PanelUser user, JSONObject request) {
        String challenge = (String) session.getAttributes().remove(ATTR_CHALLENGE);

        if (challenge == null) {
            throw new IllegalArgumentException("No passkey registration is in progress");
        }

        // The passkey is tied to the origin of the page that owns this websocket
        this.passkeys.register(user, request, challenge, session.getAttribute(WsSharedRWTokenAuthenticationHandler.ATTR_ORIGIN));
    }

    /**
     * Turns a {@link PanelResult} into the result of a {@code passkey} query
     *
     * @param message the result
     * @return an object with {@code success} or {@code error}
     */
    private static JSONObject toResult(PanelResult message) {
        return new JSONObject().put(message.getJSONkey(), message.getMessage());
    }
}
