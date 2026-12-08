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

import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.panel.user.PanelUserRepository;

/**
 * A panel login session started by signing in with a passkey. Immutable apart from being ended early.
 *
 * @author mcawful
 */
public final class PanelSession {

    private final String username;
    private final String origin;
    private final String passkey;
    private final PanelUserRepository users;
    private volatile long expires;

    /**
     * Constructor
     *
     * @param username the name of the user who signed in
     * @param origin the origin the user signed in on
     * @param passkey the primary key of the passkey that was used
     * @param expires when the session ends, in milliseconds since the epoch
     * @param users where the user is looked up
     */
    PanelSession(String username, String origin, String passkey, long expires, PanelUserRepository users) {
        this.username = username;
        this.origin = origin;
        this.passkey = passkey;
        this.expires = expires;
        this.users = users;
    }

    /**
     * @return the name of the user who signed in
     */
    String username() {
        return this.username;
    }

    /**
     * @return the origin the user signed in on
     */
    public String origin() {
        return this.origin;
    }

    /**
     * @return the primary key of the passkey that was used
     */
    String passkey() {
        return this.passkey;
    }

    /**
     * @return {@code true} if the session has neither expired nor been ended
     */
    public boolean isValid() {
        return this.expires > System.currentTimeMillis();
    }

    /**
     * Ends the session
     */
    void end() {
        this.expires = 0L;
    }

    /**
     * Looks up the user of this session
     *
     * @return the {@link PanelUser}; {@code null} if the user no longer exists or is disabled
     */
    public PanelUser getUser() {
        PanelUser user = this.users.findByName(this.username);
        return user != null && user.isEnabled() ? user : null;
    }
}
