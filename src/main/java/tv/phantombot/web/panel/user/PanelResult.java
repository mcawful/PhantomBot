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

/**
 * The reply to a panel user request, such as creating, editing or deleting a user, sent to the panel as
 * {@code {"<key>": "<message>"}}
 *
 * @param key the JSON key, {@code error} or {@code success}
 * @param message the text for the panel, such as a new password
 *
 * @author mcawful
 */
public record PanelResult(String key, String message) {

    /**
     * Gets the message intended for the web panel to be shown or handled there
     *
     * @return The message for the panel
     */
    public String getMessage() {
        return this.message;
    }

    /**
     * Indicates if the result is an error
     *
     * @return {@code true} if this is an error
     */
    public boolean isError() {
        return "error".equals(this.key);
    }

    /**
     * Get the JSON key under which the message should be sent to the web panel
     *
     * @return {@code error} or {@code success}
     */
    public String getJSONkey() {
        return this.key;
    }

    /**
     * Describes the result without its message, which can hold a new password
     *
     * @return the description
     */
    @Override
    public String toString() {
        return "PanelResult[key=" + this.key + "]";
    }
}
