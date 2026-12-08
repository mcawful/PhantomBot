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
 * {@link PanelUser Panel user} web panel and websocket permission
 *
 * @author Sartharon
 * @author mcawful
 */
public enum PanelPermission {
    /**
     * Read and write access
     */
    READ_WRITE(1, "Full Access"),
    /**
     * Read only access
     */
    READ_ONLY(2, "Read Only");

    private final int value;
    private final String displayName;

    PanelPermission(int value, String displayName) {
        this.value = value;
        this.displayName = displayName;
    }

    /**
     * The permissions value
     *
     * @return The permissions value
     */
    public int getValue() {
        return this.value;
    }

    /**
     * The permissions display name
     *
     * @return The permissions display name
     */
    public String getDisplayName() {
        return this.displayName;
    }

    /**
     * Get a permission enum by it's {@link PanelPermission#value value}
     *
     * @param value The permission's value to search for
     * @return The permission if it has been found; The {@link PanelPermission#READ_ONLY
     *         default permission} otherwise
     */
    public static PanelPermission getByValue(int value) {
        for (PanelPermission permission : PanelPermission.values()) {
            if (permission.getValue() == value) {
                return permission;
            }
        }
        return PanelPermission.READ_ONLY;
    }

    /**
     * Get a permission enum by it's {@link PanelPermission#displayName display name}
     *
     * @param name The permission's name to search for
     * @return The permission if it has been found; The {@link PanelPermission#READ_ONLY
     *         default permission} otherwise
     */
    public static PanelPermission getByName(String name) {
        for (PanelPermission permission : PanelPermission.values()) {
            if (permission.getDisplayName().equals(name)) {
                return permission;
            }
        }
        return PanelPermission.READ_ONLY;
    }
}
