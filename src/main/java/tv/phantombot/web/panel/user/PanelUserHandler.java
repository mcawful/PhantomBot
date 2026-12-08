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

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONStringer;

import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.util.crypto.Digest;
import tv.phantombot.web.passkeys.PanelPasskeyHandler;
import tv.phantombot.web.passkeys.PanelSessionManager;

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

    /**
     * Checks if the {@link PanelUser panel user} is allowed to logon to the web
     * panel and/or use the websocket
     *
     * @param base64Token The user's login token in base64 from the HTTP-Headers
     * @param requestUri  The requested uri
     * @return {@code true} if the token is valid, the user is enabled and the user
     *         is allowed to access the uri; {@code false} otherwise
     * @see PanelUserHandler#checkLogin(String username, String password, String
     *      requestUri)
     */
    public static boolean checkLoginB64(String base64Token, String requestUri) {
        return checkLoginAndGetUserB64(base64Token, requestUri) != null;
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to logon to the web
     * panel and/or use the websocket
     *
     * @param base64Token The user's login token in base64 from the HTTP-Headers
     * @param requestUri  The requested uri
     * @return A {@link PanelUser} if the user exists, is enabled and is allowed to
     *         access the uri; {@code null} otherwise
     * @see PanelUserHandler#checkLoginAndGetUser(String username, String password,
     *      String requestUri)
     * @deprecated Inject {@link PanelAuthenticationService} and use {@link PanelAuthenticationService#checkBase64(String, String)}
     */
    @Deprecated
    public static PanelUser checkLoginAndGetUserB64(String base64Token, String requestUri) {
        return PhantomBotApplication.getBean(PanelAuthenticationService.class).checkBase64(base64Token, requestUri);
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to logon to the web
     * panel and/or use the websocket
     *
     * @param username The user's username
     * @param password The user's password
     * @return {@code true} if the exists and is enabled; {@code false} otherwise
     * @see PanelUserHandler#checkLogin(String username, String password, String
     *      requestUri)
     */
    public static boolean checkLogin(String username, String password) {
        return checkLogin(username, password, null);
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to logon to the web
     * panel and/or use the websocket
     *
     * @param username The user's username
     * @param password The user's password
     * @return A {@link PanelUser} if the user exists, is enabled and is allowed to
     *         access the uri; {@code null} otherwise
     * @see PanelUserHandler#checkLoginAndGetUser(String username, String password,
     *      String requestUri)
     */
    public static PanelUser checkLoginAndGetUser(String username, String password) {
        return checkLoginAndGetUser(username, password, null);
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to logon to the web
     * panel and/or use the websocket
     *
     * @param username   The user's username
     * @param password   The user's password
     * @param requestUri The requested uri
     * @return {@code true} if the user exists, is enabled and is allowed to access
     *         the uri; {@code false} otherwise
     * @see PanelUserHandler#checkLoginAndGetUser(String username, String password,
     *      String requestUri)
     */
    public static boolean checkLogin(String username, String password, String requestUri) {
        return checkLoginAndGetUser(username, password, requestUri) != null;
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to logon to the web
     * panel and/or use the websocket
     *
     * @param username   The user's username
     * @param password   The user's password
     * @param requestUri The requested uri
     * @return A {@link PanelUser} if the user exists, is enabled and is allowed to
     *         access the uri; {@code null} otherwise
     * @see PanelUser#LookupByUsername(String) exists
     * @see PanelUser#isEnabled()
     * @deprecated Inject {@link PanelAuthenticationService} and use {@link PanelAuthenticationService#check(String, String, String)}
     */
    @Deprecated
    public static PanelUser checkLoginAndGetUser(String username, String password, String requestUri) {
        return PhantomBotApplication.getBean(PanelAuthenticationService.class).check(username, password, requestUri);
    }

    /**
     * Stores the current time as the last login of a {@link PanelUser panel user}
     *
     * @param user The user who logged in
     * @see PanelUser#setLastLoginNOW()
     * @deprecated Inject {@link PanelAuthenticationService} and use {@link PanelAuthenticationService#recordLogin(PanelUser)}
     */
    @Deprecated
    public static void recordLogin(PanelUser user) {
        PhantomBotApplication.getBean(PanelAuthenticationService.class).recordLogin(user);
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to access a uri
     *
     * @param user       The user
     * @param requestUri The requested uri; {@code null} to skip the check
     * @return {@code true} if the user is allowed to access the uri
     * @deprecated Use {@link PanelPathPolicy#isAllowed(PanelUser, String)}
     */
    @Deprecated
    public static boolean isUriAllowed(PanelUser user, String requestUri) {
        return PanelPathPolicy.isAllowed(user, requestUri);
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to logon to the web
     * panel and/or use the websocket by his authentication token
     *
     * @param authToken The user's authentication token
     * @return A {@link PanelUser} if a user with that authentication token exists
     *         and is enabled; {@code null} otherwise
     * @see PanelUser#LookupByAuthToken(String)
     * @see PanelUser#isEnabled()
     * @deprecated Inject {@link PanelAuthenticationService} and use {@link PanelAuthenticationService#checkToken(String)}
     */
    @Deprecated
    public static PanelUser checkAuthTokenAndGetUser(String authToken) {
        return PhantomBotApplication.getBean(PanelAuthenticationService.class).checkToken(authToken);
    }

    /**
     * Get the authentication token for a {@link PanelUser panel user}
     *
     * @param username The user's username
     * @return The user's websocket authentication token if the user exists and is
     *         enabled; {@code null} otherwise
     * @see PanelUser#getAuthToken() token generation
     * @see WsPanelHandler#handleFrame() token usage
     * @see PanelUser#LookupByUsername(String) exists
     * @see PanelUser#isEnabled()
     * @deprecated Inject {@link PanelAuthenticationService} and use {@link PanelAuthenticationService#userToken(String)}
     */
    @Deprecated
    public static String getUserAuthToken(String username) {
        return PhantomBotApplication.getBean(PanelAuthenticationService.class).userToken(username);
    }

    /**
     * Changes a {@link PanelUser panel user's} password
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can have their password changed
     *
     * @param username
     * @param currentPassword
     * @param newPassword
     * @return The fitting {@link PanelResult result}
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelResult changePassword(String username, String currentPassword, String newPassword) {
        PanelUser user = PanelUser.LookupByUsername(username);
        if (user == null) {
            return PanelMessage.UserNotFound.result();
        }

        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig.result();
        }

        if (!Digest.secretEquals(currentPassword, user.getPassword())) {
            return PanelMessage.Error.result("Invalid password!");
        }

        user.changePassword(newPassword);

        try {
            user.doupdate();
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
            return PanelMessage.SaveError.result();
        }

        return PanelMessage.Success.result("Password changed successfully");
    }

    /**
     * Creates a new {@link PanelUser panel user} with full access {@link PanelPermission
     * permissions} to all panel sections if the user does not exist
     *
     * @param username The user's name
     * @param enabled  {@code true} if the user should be enabled; {@code false}
     *                 otherwise
     * @return The fitting {@link PanelResult result}
     * @see PanelUser#create(String, PanelPermission, boolean) User Creation
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelResult createNewUser(String username, boolean enabled) {
        return createNewUser(username, PanelUserHandler.getFullAccessPermissions(), enabled, true, true);
    }

    /**
     * Creates a new {@link PanelUser panel user} if the user does not exist
     *
     * @param username       The user's name
     * @param permission     The user's {@link PanelPermission#getDisplayName()
     *                       permissions display name}
     * @param enabled        {@code true} if the user should be enabled;
     *                       {@code false} otherwise
     * @param canManageUsers {@code true} to allow the user to manage other users;
     *                       {@code false} to prohibit this
     * @param canRestartBot  {@code true} to allow the user to restart the bot via
     *                       the panel; {@code false} to prohibit this
     * @return The fitting {@link PanelResult result}
     * @see PanelUser#create(String, PanelPermission, boolean) User Creation
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelResult createNewUser(String username, JSONArray jsoPermissions, boolean enabled,
            boolean canManageUsers, boolean canRestartBot) {
        return createNewUser(username, getPermissionsFromJSON(jsoPermissions), enabled, canManageUsers, canRestartBot);
    }

    /**
     * Creates a new {@link PanelUser panel user} if the user does not exist
     *
     * @param username       The user's name
     * @param permission     The user's {@link PanelPermission permissions}
     * @param enabled        {@code true} if the user should be enabled;
     *                       {@code false} otherwise
     * @param canManageUsers {@code true} to allow the user to manage other users;
     *                       {@code false} to prohibit this
     * @param canRestartBot  {@code true} to allow the user to restart the bot via
     *                       the panel; {@code false} to prohibit this
     * @return The fitting {@link PanelResult result}
     * @see PanelUser#create(String, PanelPermission, boolean) User Creation
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelResult createNewUser(String username, Map<String, PanelPermission> permissions, boolean enabled,
            boolean canManageUsers, boolean canRestartBot) {
        if (PanelUser.UserExists(username)) {
            return PanelMessage.UserAlreadyExists.result();
        }

        String password;
        try {
            // Passkeys can be left under a name that was used by a login from botlogin.txt, a new user must not inherit them
            PanelPasskeyHandler.deletePasskeys(username);
            password = PanelUser.create(username, permissions, enabled, canManageUsers, canRestartBot);
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
            return PanelMessage.SaveError.result();
        }

        return PanelMessage.Success.result(password);
    }

    /**
     * Deletes a {@link PanelUser panel user} and their passkeys
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can be deleted
     *
     * @param username The user's name which should be deleted
     * @return The fitting {@link PanelResult result}
     * @see PanelUser#dodelete() User deletion
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelResult deleteUser(String username) {
        PanelUser user = PanelUser.LookupByUsername(username);
        if (user == null) {
            return PanelMessage.UserNotFound.result();
        }

        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig.result();
        }

        try {
            // Passkeys go first, so a failure leaves the user in place and nothing half done
            PanelPasskeyHandler.deletePasskeys(username);
            user.dodelete();
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
            return PanelMessage.SaveError.result();
        }

        return PanelMessage.Success.result("User successfully deleted");
    }

    private static Map<String, PanelPermission> getPermissionsFromJSON(JSONArray jsoPermissions) {
        Map<String, PanelPermission> permissions = new HashMap<>();
        if (jsoPermissions == null) {
            return permissions;
        }

        for (int i = 0; i < jsoPermissions.length(); i++) {
            JSONObject permissionObj = jsoPermissions.getJSONObject(i);
            String section = permissionObj.getString("section");
            PanelPermission permission = PanelPermission.getByName(permissionObj.getString("permission"));
            permissions.put(section, permission);
        }

        return permissions;
    }

    /**
     * Changes a {@link PanelUser panel user's} properties
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can be deleted
     *
     * @param currentUsername The user's name which should be edited
     * @param newUsername     The user's new name; {@code null} to not change the
     *                        username
     * @param permission      The user's new {@link PanelPermission permissions};
     *                        {@code null} to not change the {@link PanelPermission
     *                        permission}
     * @param enabled         {@code true} to enable the user; {@code false} to
     *                        disable the user
     * @param canManageUsers  {@code true} to allow the user to manage other users;
     *                        {@code false} to prohibit this
     * @param canRestartBot   {@code true} to allow the user to restart the bot via
     *                        the panel; {@code false} to prohibit this
     * @return The fitting {@link PanelResult result}
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelResult editUser(String currentUsername, String newUsername, JSONArray jsoPermissions,
            boolean enabled, boolean canManageUsers, boolean canRestartBot) {
        return editUser(currentUsername, newUsername, getPermissionsFromJSON(jsoPermissions), enabled,
                Boolean.valueOf(canManageUsers), Boolean.valueOf(canRestartBot));
    }

    /**
     * Changes a {@link PanelUser panel user's} properties
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can be deleted
     *
     * @param currentUsername The user's name which should be edited
     * @param newUsername     The user's new name; {@code null} to not change the
     *                        username
     * @param permission      The user's new {@link PanelPermission permission};
     *                        {@code null} to not change the {@link PanelPermission
     *                        permissions}
     * @param enabled         {@code true} to enable the user; {@code false} to
     *                        disable the user
     * @param canManageUsers  {@code true} to allow the user to manage other users;
     *                        {@code false} to prohibit this
     * @param canRestartBot   {@code true} to allow the user to restart the bot via
     *                        the panel; {@code false} to prohibit this
     * @return The fitting {@link PanelResult result}
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelResult editUser(String currentUsername, String newUsername, Map<String, PanelPermission> permissions,
            boolean enabled, Boolean canManageUsers, Boolean canRestartBot) {
        PanelUser user = PanelUser.LookupByUsername(currentUsername);
        if (user == null) {
            return PanelMessage.UserNotFound.result();
        }

        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig.result();
        }

        if (newUsername != null && !currentUsername.equals(newUsername)) {
            if (PanelUser.UserExists(newUsername)) {
                return PanelMessage.UserAlreadyExists.result();
            }
            user.changeUsername(newUsername);
        }

        user.setEnabled(enabled);

        if (permissions != null && !permissions.isEmpty()) {
            user.setPermission(permissions);
        }

        if (canManageUsers != null) {
            user.setManageUserPermission(canManageUsers.booleanValue());
        }

        if (canRestartBot != null) {
            user.setRestartPermission(canRestartBot.booleanValue());
        }

        try {
            user.doupdate();
            // Only move the passkeys once the new name is really in use, or they would be left without an owner
            if (newUsername != null && !currentUsername.equals(newUsername) && PanelUser.UserExists(newUsername)) {
                PanelPasskeyHandler.renamePasskeys(currentUsername, newUsername);
            }

            if (!enabled) {
                PanelSessionManager.revokeUser(currentUsername);
            }
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
            return PanelMessage.SaveError.result();
        }

        return PanelMessage.Success.result("User successfully edited");
    }

    /**
     * Changes a {@link PanelUser panel user's} properties
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can be deleted
     *
     * @param currentUsername The user's name which should be edited
     * @param newUsername     The user's new name; {@code null} to not change the
     *                        username
     * @param permission      The user's new {@link PanelPermission permission};
     *                        {@code null} to not change the {@link PanelPermission
     *                        permissions}
     * @param enabled         {@code true} to enable the user; {@code false} to
     *                        disable the user
     * @return The fitting {@link PanelResult result}
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelResult editUser(String currentUsername, String newUsername, Map<String, PanelPermission> permissions,
            boolean enabled) {
        return editUser(currentUsername, newUsername, permissions, enabled, null, null);
    }

    /**
     * Resets a {@link PanelUser panel user's} password, removes their passkeys,
     * ends their passkey sessions and retires their websocket token
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can have their passwords reset
     *
     * @param username The user's name who's password should be reset
     * @return The new random password
     * @see PanelUser#LookupByUsername(String) exists
     * @see PanelUser#generateNewPassword() password generation
     */
    public static PanelResult resetPassword(String username) {
        PanelUser user = PanelUser.LookupByUsername(username);
        if (user == null) {
            return PanelMessage.UserNotFound.result();
        }

        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig.result();
        }

        String password = user.generateNewPassword();

        try {
            // A reset must lock out anyone who had access, so passkeys can not be left behind. They go first, so a
            // failure does not leave the user with a new password that was never shown
            PanelPasskeyHandler.deletePasskeys(username);
            // The websocket token is a login of its own, a new one is issued at the next login
            user.setToken(null);
            user.doupdate();
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
            return PanelMessage.SaveError.result();
        }

        return PanelMessage.Success.result(password);
    }

    /**
     * Turns off signing in with a password for a {@link PanelUser panel user}, who then signs in with passkeys only.
     * Their websocket token is retired, so a device that signed in with the password loses access too
     * <br />
     * <br />
     * The caller must have made sure the request comes from the user, on a connection signed in with a passkey
     *
     * @param user The user
     * @return The fitting {@link PanelResult result}
     */
    public static PanelResult removePassword(PanelUser user) {
        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig.result();
        }

        user.removePassword();

        try {
            user.doupdate();
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
            return PanelMessage.SaveError.result();
        }

        return PanelMessage.Success.result("Password sign-in turned off");
    }

    /**
     * Sets a password for a {@link PanelUser panel user} who signs in with passkeys only
     * <br />
     * <br />
     * No current password is asked for, so the caller must have made sure the request comes from the user, on a
     * connection that proves it
     *
     * @param user The user
     * @param newPassword The new password, as a hex-encoded SHA-256
     * @return The fitting {@link PanelResult result}
     */
    public static PanelResult setPassword(PanelUser user, String newPassword) {
        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig.result();
        }

        if (!user.isPasswordless()) {
            return PanelMessage.Error.result("You already have a password, use Change Password instead");
        }

        if (newPassword == null || !newPassword.matches("[0-9a-f]{64}")) {
            return PanelMessage.Error.result("Invalid password!");
        }

        user.changePassword(newPassword);

        try {
            user.doupdate();
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
            return PanelMessage.SaveError.result();
        }

        return PanelMessage.Success.result("Password set");
    }

    /**
     * Checks if the logins from botlogin.txt can only sign in with a passkey
     *
     * @return {@code true} if panelpasswordless is on
     * @deprecated Use {@link ConfigLogins#isPasswordless(CaselessProperties)}
     */
    @Deprecated
    public static boolean isConfigPasswordless() {
        return ConfigLogins.isPasswordless(CaselessProperties.instance());
    }

    /**
     * Turns on panelpasswordless and removes panelpassword, after the main login from botlogin.txt added a passkey with
     * a setup link. Also replaces webauth, the websocket token that its password logins were given. Saving the settings
     * reloads them, so this applies at once
     * @deprecated Inject {@link ConfigLogins} and use {@link ConfigLogins#switchToPasswordless()}
     */
    @Deprecated
    public static void setConfigPasswordless() {
        PhantomBotApplication.getBean(ConfigLogins.class).switchToPasswordless();
    }

    /**
     * The password of the logins from botlogin.txt, for the pages that check it themselves
     *
     * @return panelpassword; a random password that nobody knows while panelpasswordless is on
     * @deprecated Use {@link ConfigLogins#panelPassword(CaselessProperties)}
     */
    @Deprecated
    public static String getConfigPanelPassword() {
        return ConfigLogins.panelPassword(CaselessProperties.instance());
    }

    /**
     * The console line that tells how the panel login from botlogin.txt signs in
     *
     * @return the current panel password; or that it signs in with passkeys only
     * @deprecated Use {@link ConfigLogins#passwordLine(CaselessProperties)}
     */
    @Deprecated
    public static String getConfigPasswordLine() {
        return ConfigLogins.passwordLine(CaselessProperties.instance());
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
        PanelUser user = PanelUser.LookupByUsername(username);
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
     * Adds the available {@link PanelSections#PANEL_SECTIONS panel sections} as an array to an
     * {@link JSONStringer JSONStringer} instance
     *
     * @param jsonObject The {@link JSONStringer JSONStringer} instance to which the
     *                   {@link PanelSections#PANEL_SECTIONS panel sections} should be added to
     * @deprecated Inject {@link PanelPermissionService} and use {@link PanelPermissionService#sections()}
     */
    @Deprecated
    public static void getAllPanelSectionsJSONObject(JSONStringer jsonObject) {
        jsonObject.array();
        for (String section : PhantomBotApplication.getBean(PanelPermissionService.class).sections()) {
            jsonObject.value(section);
        }
        jsonObject.endArray();
    }

    /**
     * Gets a permissions map which includes full permission to all available
     * {@link PanelSections#PANEL_SECTIONS panel sections}
     * @deprecated Inject {@link PanelPermissionService} and use {@link PanelPermissionService#accessPermissions(boolean)}
     */
    @Deprecated
    public static Map<String, PanelPermission> getFullAccessPermissions() {
        return PhantomBotApplication.getBean(PanelPermissionService.class).accessPermissions(true);
    }

    /**
     * Gets a permissions map which includes permission to all available
     * {@link PanelSections#PANEL_SECTIONS panel sections}
     *
     * @param full {@code true} for {@link PanelPermission#READ_WRITE}; otherwise
     *             {@link PanelPermission#READ_ONLY}
     * @deprecated Inject {@link PanelPermissionService} and use {@link PanelPermissionService#accessPermissions(boolean)}
     */
    @Deprecated
    public static Map<String, PanelPermission> getAccessPermissions(boolean full) {
        return PhantomBotApplication.getBean(PanelPermissionService.class).accessPermissions(full);
    }

    /**
     * Checks if a user is allowed to access a database table
     *
     * @param user          The {@link PanelUser user}
     * @param tablename     The tableName to be checked
     * @param section       The {@link PanelSections#PANEL_SECTIONS panel section} on which this
     *                      request was created
     * @param isWriteAction Indicates if the action is an action requiring
     *                      {@link PanelPermission#READ_WRITE write permissions}
     * @return {@code true} if the user is allowed to access the table under the
     *         conditions; {@code false} otherwise
     * @deprecated Inject {@link PanelPermissionService} and use {@link PanelPermissionService#checkDatabaseAccess(PanelUser, String, String, boolean)}
     */
    @Deprecated
    public static boolean checkPanelUserDatabaseAccess(PanelUser user, String tableName, String section,
            boolean isWriteAction) {
        return PhantomBotApplication.getBean(PanelPermissionService.class).checkDatabaseAccess(user, tableName, section, isWriteAction);
    }

    /**
     * Checks for alternate section names and converts them to standard section names
     * 
     * @param section The section to check
     * @return The normalized section name, in lower case
     * @deprecated Sections are converted by the {@link PanelPermissionService} checks
     */
    @Deprecated
    public static String sectionConvert(String section) {
        return PanelSections.convert(section);
    }

    /**
     * Checks if a user is allowed send websocket events to a specific script
     *
     * @param user    The {@link PanelUser user}
     * @param script  The script path being accessed
     * @param section The {@link PanelSections#PANEL_SECTIONS panel section} on which this request
     *                was created
     * @return {@code true} if the user is allowed access under the
     *         conditions; {@code false} otherwise
     * @deprecated Inject {@link PanelPermissionService} and use {@link PanelPermissionService#checkScriptAccess(PanelUser, String, String[], String)}
     */
    @Deprecated
    public static boolean checkPanelUserScriptAccess(PanelUser user, String script, String[] args, String section) {
        return PhantomBotApplication.getBean(PanelPermissionService.class).checkScriptAccess(user, script, args, section);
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

    /**
     * Checks if a user is allowed to send a command to the bots modules
     *
     * @param user    The {@link PanelUser user}
     * @param command The command which has been sent by the user through the panel
     * @param section The {@link PanelSections#PANEL_SECTIONS panel section} on which this request
     *                was created
     * @return {@code true} if the user is allowed access under the
     *         conditions; {@code false} otherwise
     * @deprecated Inject {@link PanelPermissionService} and use {@link PanelPermissionService#checkCommandAccess(PanelUser, String, String)}
     */
    @Deprecated
    public static boolean checkPanelUserCommandAccess(PanelUser user, String command, String section) {
        return PhantomBotApplication.getBean(PanelPermissionService.class).checkCommandAccess(user, command, section);
    }
}
