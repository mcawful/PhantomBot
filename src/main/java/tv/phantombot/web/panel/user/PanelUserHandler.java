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

import java.util.List;

import org.json.JSONStringer;

import tv.phantombot.app.PhantomBotApplication;

/**
 * {@link PanelUser Panel user} management for the web panel and websocket
 *
 * @author Sartharon
 */
public final class PanelUserHandler {
    /**
     * Messages for use as responses to the web panel
     */
    public enum PanelMessage {
        /**
         * {@link PanelUser Panel user} could not be found
         */
        UserNotFound("User does not exist!", true),
        /**
         * {@link PanelUser Panel user} already exits
         */
        UserAlreadyExists("User already exists!", true),
        /**
         * {@link PanelUser Panel user} is disabled
         */
        UserIsDisabled("User is disabled!", true),
        /**
         * {@link PanelUser Panel user} originates from the botlogin.txt
         */
        UserIsConfig("The config user cannot be edited or removed!", true),
        /**
         * {@link PanelUser Panel user} could not be saved correctly
         */
        SaveError("Changes could not be saved!", true),
        /**
         * {@link PanelUser Panel user} is not allowed to manage other panel users
         */
        CanNotManageError("You are not allowed to manage other panel users!", true),
        /**
         * {@link PanelUser Panel user} is not allowed to manage other panel users
         */
        InsufficientPermissions("You are missing the required permissions to complete this operation!", true),
        /**
         * General Error/Error placeholder
         */
        Error("Unknown", true),
        /**
         * General Success/Success placeholder
         */
        Success("Success", false);

        private final String message;
        private final boolean isError;
        private final String JSONkey;

        PanelMessage(String message, boolean isError) {
            this.message = message;
            this.isError = isError;
            this.JSONkey = isError ? "error" : "success";
        }

        /**
         * Gets the message intended for the web panel to be shown or handled there
         *
         * @return The message for the panel
         */
        public String getMessage() {
            return this.message;
        }

        /**
         * Indicates if the message is an error or success message
         *
         * @return {@code true} if this is message is an error message
         */
        public boolean isError() {
            return this.isError;
        }

        /**
         * Gets this message as a {@link PanelResult result}
         *
         * @return the result, with the default text
         */
        public PanelResult result() {
            return new PanelResult(this.JSONkey, this.message);
        }

        /**
         * Gets this message as a {@link PanelResult result} with another text
         *
         * @param message the text which replaces the default text
         * @return the result
         */
        public PanelResult result(String message) {
            return new PanelResult(this.JSONkey, message);
        }

        /**
         * Get the JSON key under which the message should be send to the web panel
         *
         * @return The JSON key under which the message should be send to the web panel
         */
        public String getJSONkey() {
            return this.JSONkey;
        }
    }

    private static List<PanelUser> getAllUsers() {
        return PhantomBotApplication.getBean(PanelUserRepository.class).findAll();
    }

    /**
     * Adds the {@link PanelUser panel users} safe properties (username, isEnabled,
     * {@link PanelPermission permissions}, creationDate, lastLogin) as an array to an
     * {@link JSONStringer JSONStringer} instance
     *
     * @param jsonObject The {@link JSONStringer JSONStringer} instance to which the
     *                   array should be added to
     * @see PanelUser#getUsername() username
     * @see PanelUser#isEnabled() isEnabled
     * @see PanelUser#getPermission() permissions
     * @see PanelUser#getCreationDate() creationDate
     * @see PanelUser#getLastLogin() lastLogin
     */
    public static void getAllUsersJSONObject(JSONStringer jsonObject) {
        jsonObject.array();
        for (PanelUser user : getAllUsers()) {
            jsonObject.object()
                    .key("username").value(user.getUsername())
                    .key("isEnabled").value(user.isEnabled())
                    .key("canManageUsers").value(user.canManageUsers())
                    .key("canRestartBot").value(user.canRestartBot())
                    .key("permission").value(user.getPermissionsToJSON(true))
                    .key("creationDate").value(user.getCreationDate())
                    .key("lastLogin").value(user.getLastLogin())
                    .endObject();
        }
        jsonObject.endArray();
    }

    /**
     * Adds the {@link PanelPermission permissions} as an array to an {@link JSONStringer
     * JSONStringer} instance
     *
     * @param jsonObject The {@link JSONStringer JSONStringer} instance to which the
     *                   {@link PanelPermission permissions} array should be added to
     */
    public static void getPermissionsJSONObject(JSONStringer jsonObject) {
        jsonObject.array();
        for (PanelPermission perm : PanelPermission.values()) {
            jsonObject.object()
                    .key("id").value(perm.getValue())
                    .key("permission").value(perm.getDisplayName())
                    .endObject();
        }
        jsonObject.endArray();
    }

    /**
     * Adds the {@link PanelUser panel user's} safe properties (username, isEnabled,
     * {@link PanelPermission permissions}, hasSetPassword, {@link PanelUser.Type
     * userType}, passwordless) as an array to an {@link JSONStringer JSONStringer} instance
     *
     * @param username   The user's name which properties should be returned
     * @param jsonObject The {@link JSONStringer JSONStringer} instance to which the
     *                   user's properties should be added to
     * @see PanelUser#getUsername() username
     * @see PanelUser#isEnabled() isEnabled
     * @see PanelUser#getPermission() permissions
     * @see PanelUser#hasSetPassword() hasSetPassword
     * @see PanelUser#getUserType() userType
     * @see PanelUser#isPasswordless() passwordless
     */
    public static void getUserJSONObject(String username, JSONStringer jsonObject) {
        PanelUser user = PhantomBotApplication.getBean(PanelUserRepository.class).findByName(username);
        if (user == null) {
            jsonObject.object().key(PanelMessage.UserNotFound.getJSONkey())
                    .value(PanelMessage.UserNotFound.getMessage()).endObject();
            return;
        }

        jsonObject.object().key("username").value(user.getUsername())
                .key("isEnabled").value(user.isEnabled())
                .key("canManageUsers").value(user.canManageUsers())
                .key("canRestartBot").value(user.canRestartBot())
                .key("permission").value(user.getPermissionsToJSON(true))
                .key("hasSetPassword").value(user.hasSetPassword())
                .key("passwordless").value(user.isPasswordless())
                .key("userType").value(user.getUserType().toString())
                .endObject();
    }

    /**
     * Checks if a user has to access a {@link PanelSections#PANEL_SECTIONS panel section}
     *
     * @param user          The {@link PanelUser user}
     * @param section       The {@link PanelSections#PANEL_SECTIONS panel section} on which this
     *                      request was created
     * @param isWriteAction Indicates if the action is an action requiring
     *                      {@link PanelPermission#READ_WRITE write permissions}
     * @return {@code true} if the user is allowed access under the
     *         conditions; {@code false} otherwise
     * @deprecated Inject {@link PanelPermissionService} and use {@link PanelPermissionService#checkSectionAccess(PanelUser, String, boolean)}
     */
    @Deprecated
    public static boolean checkPanelUserSectionAccess(PanelUser user, String section, boolean isWriteAction) {
        return PhantomBotApplication.getBean(PanelPermissionService.class).checkSectionAccess(user, section, isWriteAction);
    }
}
