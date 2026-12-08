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

import org.springframework.http.HttpHeaders;

import tv.phantombot.app.PhantomBotApplication;

/**
 * Panel login sessions that are started by signing in with a passkey.
 *
 * @author mcawful
 * @deprecated Inject {@link PanelSessionStore}
 */
@Deprecated
public final class PanelSessionManager {

    /**
     * Name of the cookie that holds the session ID
     *
     * @deprecated Use {@link PanelSessionStore#COOKIE}
     */
    @Deprecated
    public static final String COOKIE = PanelSessionStore.COOKIE;

    /**
     * Utility class (not instantiable).
     */
    private PanelSessionManager() {
    }

    /**
     * Starts a session
     *
     * @param username the name of the user who signed in
     * @param origin the origin the user signed in on
     * @param passkey the primary key of the passkey that was used
     * @param lifetime how long the session lasts, in milliseconds
     * @return the session ID to send to the browser in the {@link #COOKIE} cookie
     * @deprecated Inject {@link PanelSessionStore} and use {@link PanelSessionStore#create(String, String, String, long)}
     */
    @Deprecated
    public static String createSession(String username, String origin, String passkey, long lifetime) {
        return PhantomBotApplication.getBean(PanelSessionStore.class).create(username, origin, passkey, lifetime);
    }

    /**
     * Finds the session of a request
     *
     * @param headers the {@link HttpHeaders} of the request
     * @return the {@link PanelSession}; {@code null} if there is no valid session
     * @deprecated Inject {@link PanelSessionStore} and use {@link PanelSessionStore#find(HttpHeaders)}
     */
    @Deprecated
    public static PanelSession getSession(HttpHeaders headers) {
        return PhantomBotApplication.getBean(PanelSessionStore.class).find(headers);
    }

    /**
     * Ends the session of a request, if it has one and the request comes from the origin the user signed in on
     *
     * @param headers the {@link HttpHeaders} of the request
     * @return {@code true} if a session was ended
     * @deprecated Inject {@link PanelSessionStore} and use {@link PanelSessionStore#end(HttpHeaders)}
     */
    @Deprecated
    public static boolean revokeSession(HttpHeaders headers) {
        return PhantomBotApplication.getBean(PanelSessionStore.class).end(headers);
    }

    /**
     * Ends all sessions that were started with a passkey
     *
     * @param passkey the primary key of the passkey
     * @deprecated Inject {@link PanelSessionStore} and use {@link PanelSessionStore#endPasskey(String)}
     */
    @Deprecated
    public static void revokePasskey(String passkey) {
        PhantomBotApplication.getBean(PanelSessionStore.class).endPasskey(passkey);
    }

    /**
     * Ends all sessions of a user
     *
     * @param username the user's name
     * @deprecated Inject {@link PanelSessionStore} and use {@link PanelSessionStore#endUser(String)}
     */
    @Deprecated
    public static void revokeUser(String username) {
        PhantomBotApplication.getBean(PanelSessionStore.class).endUser(username);
    }
}
