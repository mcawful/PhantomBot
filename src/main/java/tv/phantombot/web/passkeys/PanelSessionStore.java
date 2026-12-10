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

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Repository;

import tv.phantombot.util.crypto.Digest;
import tv.phantombot.web.panel.user.PanelUserRepository;
import tv.phantombot.web.server.HttpServerPageHandler;

/**
 * Panel login sessions that are started by signing in with a passkey.
 *
 * <p>The browser holds a random session ID in a cookie. Only the SHA-256 of the ID is kept
 * here, and only in memory, so every session ends when the bot restarts.</p>
 *
 * @author mcawful
 */
@Repository
public final class PanelSessionStore {

    /**
     * Name of the cookie that holds the session ID
     */
    public static final String COOKIE = "pbpanelsession";

    /**
     * Sessions by the SHA-256 of their ID as a hex-encoded string. Ended sessions are removed when the next one starts
     */
    private final Map<String, PanelSession> sessions = new ConcurrentHashMap<>();
    private final PanelUserRepository users;

    /**
     * Constructor
     *
     * @param users where the user of a session is looked up
     */
    public PanelSessionStore(PanelUserRepository users) {
        this.users = users;
    }

    /**
     * Starts a session
     *
     * @param username the name of the user who signed in
     * @param origin the origin the user signed in on
     * @param passkey the primary key of the passkey that was used
     * @param lifetime how long the session lasts, in milliseconds
     * @return the session ID to send to the browser in the {@link #COOKIE} cookie
     */
    public String create(String username, String origin, String passkey, long lifetime) {
        String id = PasskeyVerifier.encode(PasskeyVerifier.randomBytes(32));
        long expires = System.currentTimeMillis() + lifetime;

        this.sessions.values().removeIf(session -> !session.isValid());
        this.sessions.put(Digest.sha256(id), new PanelSession(username, origin, passkey, expires, this.users));

        return id;
    }

    /**
     * Finds the session of a request
     *
     * @param headers the {@link HttpHeaders} of the request
     * @return the {@link PanelSession}; {@code null} if there is no valid session
     */
    public PanelSession find(HttpHeaders headers) {
        String id = HttpServerPageHandler.parseCookies(headers).get(COOKIE);
        PanelSession session = id == null ? null : this.sessions.get(Digest.sha256(id));

        return session != null && session.isValid() ? session : null;
    }

    /**
     * Ends the session of a request, if it has one and the request comes from the origin the user signed in on.
     * Other sites must not be able to sign the user out
     *
     * @param headers the {@link HttpHeaders} of the request
     * @return {@code true} if a session was ended
     */
    public boolean end(HttpHeaders headers) {
        PanelSession session = this.find(headers);

        if (session == null || !session.origin().equals(headers.getFirst(HttpHeaders.ORIGIN))) {
            return false;
        }

        session.end();
        return true;
    }

    /**
     * Ends all sessions that were started with a passkey
     *
     * @param passkey the primary key of the passkey
     */
    public void endPasskey(String passkey) {
        this.sessions.values().forEach(session -> {
            if (session.passkey().equals(passkey)) {
                session.end();
            }
        });
    }

    /**
     * Ends all sessions of a user
     *
     * @param username the user's name
     */
    public void endUser(String username) {
        this.sessions.values().forEach(session -> {
            if (session.username().equalsIgnoreCase(username)) {
                session.end();
            }
        });
    }
}
