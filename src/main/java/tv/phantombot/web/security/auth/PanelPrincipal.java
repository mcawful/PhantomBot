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

import tv.phantombot.web.panel.user.PanelUser;

/**
 * Who signed in to a web page, and how
 *
 * @param kind how they signed in
 * @param user the panel user; {@code null} for the tokens and for the panel login of botlogin.txt checked as a fixed pair
 *
 * @author mcawful
 */
public record PanelPrincipal(Kind kind, PanelUser user) {

    /**
     * How a request signed in
     */
    public enum Kind {
        /**
         * A passkey session, from the {@code pbpanelsession} cookie
         */
        PASSKEY_SESSION,
        /**
         * A panel user's password, in the {@code Authorization} header or the {@code panellogin} cookie
         */
        PANEL_PASSWORD,
        /**
         * The panel login of botlogin.txt, checked as a fixed pair in the {@code Authorization} header or the {@code panellogin} cookie
         */
        MAIN_LOGIN_PASSWORD,
        /**
         * The setup token printed in the console
         */
        SETUP_TOKEN,
        /**
         * The broadcaster token, for {@code /oauth/broadcaster}
         */
        BROADCASTER_TOKEN,
        /**
         * The {@code webauth} token, in a header or the query
         */
        API_TOKEN,
        /**
         * The bot's chat login, in the {@code password} header
         */
        API_PASSWORD
    }
}
