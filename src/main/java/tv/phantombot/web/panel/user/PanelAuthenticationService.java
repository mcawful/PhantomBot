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
package tv.phantombot.web.panel.user;

import java.util.Base64;

import org.springframework.stereotype.Component;

import tv.phantombot.util.crypto.Digest;

/**
 * Signs {@link PanelUser panel users} in with a password or a websocket token
 *
 * @author Sartharon
 * @author mcawful
 */
@Component
public final class PanelAuthenticationService {

    private final PanelUserRepository repository;

    /**
     * Constructor
     *
     * @param repository finds the users
     */
    public PanelAuthenticationService(PanelUserRepository repository) {
        this.repository = repository;
    }

    /**
     * Checks a {@code user:password} pair in base64, as in the {@code Authorization} header
     *
     * @param base64Token The user's login token in base64 from the HTTP-Headers
     * @param requestUri  The requested uri; {@code null} to skip the {@link PanelPathPolicy path rule}
     * @return A {@link PanelUser} if the user exists, is enabled and is allowed to
     *         access the uri; {@code null} otherwise
     */
    public PanelUser checkBase64(String base64Token, String requestUri) {
        if (base64Token == null || base64Token.isEmpty()) {
            return null;
        }

        String userpass = new String(Base64.getDecoder().decode(base64Token));
        int colon = userpass.indexOf(':');
        if (colon < 0) {
            return null;
        }
        String username = userpass.substring(0, colon);
        String password = userpass.substring(colon + 1);

        return this.check(username, password, requestUri);
    }

    /**
     * Checks a user's password and records the login
     *
     * @param username   The user's username
     * @param password   The user's password
     * @param requestUri The requested uri; {@code null} to skip the {@link PanelPathPolicy path rule}
     * @return A {@link PanelUser} if the user exists, is enabled and is allowed to
     *         access the uri; {@code null} otherwise
     */
    public PanelUser check(String username, String password, String requestUri) {
        PanelUser user = this.repository.findByName(username);
        if (user == null || !user.isEnabled()) {
            return null;
        }

        if (!PanelPathPolicy.isAllowed(user, requestUri)) {
            return null;
        }

        // A user who signs in with passkeys only has no password that can match
        if (!user.isPasswordless() && Digest.secretEquals(password, user.getPassword())) {
            this.recordLogin(user);
            return user;
        }

        return null;
    }

    /**
     * Stores the current time as the last login of a {@link PanelUser panel user}
     *
     * @param user The user who logged in
     */
    public void recordLogin(PanelUser user) {
        user.setLastLoginNOW();

        try {
            user.doupdate();
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }

    /**
     * Finds an enabled {@link PanelUser panel user} by their websocket token
     *
     * @param authToken The user's authentication token
     * @return A {@link PanelUser} if a user with that authentication token exists
     *         and is enabled; {@code null} otherwise
     */
    public PanelUser checkToken(String authToken) {
        PanelUser user = this.repository.findByToken(authToken);
        if (user != null && user.isEnabled()) {
            return user;
        }

        return null;
    }

    /**
     * Get the websocket token of a {@link PanelUser panel user}, making one if the user has none
     *
     * @param username The user's username
     * @return The user's websocket authentication token if the user exists and is
     *         enabled; {@code null} otherwise
     */
    public String userToken(String username) {
        PanelUser user = this.repository.findByName(username);
        if (user == null) {
            return null;
        }

        if (!user.isEnabled()) {
            return null;
        }

        return user.getAuthToken();
    }
}
