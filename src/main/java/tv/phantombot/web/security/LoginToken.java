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
package tv.phantombot.web.security;

import tv.phantombot.util.crypto.Digest;

/**
 * A login that is replaced while the bot runs, such as the setup token: a fixed user name and the SHA-256 of a random token
 *
 * @param user the user name, compared ignoring case
 * @param digest the SHA-256 of the token in lowercase hex, as the login page sends it
 * @param loginUri the login page a refused request is sent to
 *
 * @author mcawful
 */
public record LoginToken(String user, String digest, String loginUri) {

    /**
     * Makes a login from its token
     *
     * @param user the user name
     * @param token the token
     * @param loginUri the login page a refused request is sent to
     * @return the login
     */
    static LoginToken of(String user, String token, String loginUri) {
        return new LoginToken(user, Digest.sha256(token), loginUri);
    }

    /**
     * Checks a user name and the SHA-256 of a token
     *
     * @param user the user name
     * @param digest the SHA-256 of the token in lowercase hex
     * @return {@code true} if they match this login
     */
    public boolean matches(String user, String digest) {
        return user != null && user.equalsIgnoreCase(this.user) && Digest.secretEquals(digest, this.digest);
    }

    /**
     * Leaves the digest out, so it is not written to a log by mistake
     *
     * @return the user name and the login page
     */
    @Override
    public String toString() {
        return "LoginToken[user=" + this.user + ", loginUri=" + this.loginUri + "]";
    }
}
