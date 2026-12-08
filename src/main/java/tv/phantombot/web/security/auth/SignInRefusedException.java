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
package tv.phantombot.web.security.auth;

import org.springframework.security.authentication.BadCredentialsException;

/**
 * Ends the sign-in check of a request that is refused, carrying what the response needs: the login page to send it to, and for the
 * Bot Setup page, whether the request had a panel login that {@code allowpanelusertosetup} does not allow
 * <p>
 * Missing and wrong credentials are refused the same way
 *
 * @author mcawful
 */
public final class SignInRefusedException extends BadCredentialsException {

    private static final long serialVersionUID = 1L;
    /**
     * The login page; {@code null} for the default one
     */
    private final String loginUri;
    /**
     * Whether the request had a panel login that the Bot Setup page does not allow
     */
    private final boolean panelLoginRefused;

    /**
     * Constructor
     *
     * @param loginUri the login page to send the request to; {@code null} for the default one
     * @param panelLoginRefused {@code true} if the request had a panel login that the Bot Setup page does not allow
     */
    public SignInRefusedException(String loginUri, boolean panelLoginRefused) {
        super("Refused");
        this.loginUri = loginUri;
        this.panelLoginRefused = panelLoginRefused;
    }

    /**
     * Gets the login page to send the request to
     *
     * @return the login page; {@code null} for the default one
     */
    public String getLoginUri() {
        return this.loginUri;
    }

    /**
     * Indicates if the request had a panel login that the Bot Setup page does not allow
     *
     * @return {@code true} if it had
     */
    public boolean isPanelLoginRefused() {
        return this.panelLoginRefused;
    }
}
