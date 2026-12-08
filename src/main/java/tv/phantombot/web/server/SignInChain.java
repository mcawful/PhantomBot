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
package tv.phantombot.web.server;

/**
 * The sign-in check a registered HTTP path is behind
 * <p>
 * Each path is registered with its chain, and Spring Security picks the chain of the path a request goes to, so the check always belongs to
 * the handler that answers
 *
 * @author mcawful
 */
public enum SignInChain {
    /**
     * No sign-in: the open pages and files, and paths registered without a chain, such as those of addons
     */
    OPEN,
    /**
     * The panel login of botlogin.txt, a panel user, or a passkey session; a refused request is redirected to the login page
     */
    PANEL,
    /**
     * The {@code webauth} token or the bot's OAuth password; a refused request gets {@code 401 Unauthorized}
     */
    API,
    /**
     * The main panel login or its passkey session, when {@code allowpanelusertosetup} is on, or the setup token printed in the
     * console; a refused request is sent to the login page
     */
    SETUP,
    /**
     * The broadcaster token for {@code /oauth/broadcaster}; otherwise the setup token, the main panel login or its passkey session
     */
    OAUTH
}
