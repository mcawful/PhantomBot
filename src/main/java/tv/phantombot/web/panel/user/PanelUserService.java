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
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.stereotype.Service;

import tv.phantombot.util.crypto.Digest;
import tv.phantombot.web.panel.user.PanelUserHandler.PanelMessage;

/**
 * Adds, edits, deletes and resets {@link PanelUser panel users} stored in the database, and changes their passwords.
 * The logins from botlogin.txt can not be changed here
 *
 * @author Sartharon
 * @author mcawful
 */
@Service
public final class PanelUserService {

    private final PanelUserRepository repository;
    private final PanelPermissionService permissions;
    private final PanelCredentialHooks credentialHooks;

    /**
     * Constructor
     *
     * @param repository finds the users
     * @param permissions gives new users access to every section
     * @param credentialHooks removes or moves the passkeys and sessions of a changed user
     */
    public PanelUserService(PanelUserRepository repository, PanelPermissionService permissions, PanelCredentialHooks credentialHooks) {
        this.repository = repository;
        this.permissions = permissions;
        this.credentialHooks = credentialHooks;
    }

    /**
     * Changes a {@link PanelUser panel user's} password
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can have their password changed
     *
     * @param username The user's name
     * @param currentPassword The current password, as a hex-encoded SHA-256
     * @param newPassword The new password, as a hex-encoded SHA-256
     * @return The fitting {@link PanelResult result}
     */
    public PanelResult changePassword(String username, String currentPassword, String newPassword) {
        PanelUser user = this.repository.findByName(username);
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
     * @return The fitting {@link PanelResult result}, with the new password on success
     */
    public PanelResult create(String username, boolean enabled) {
        return this.create(username, this.permissions.accessPermissions(true), enabled, true, true);
    }

    /**
     * Creates a new {@link PanelUser panel user} if the user does not exist
     *
     * @param username       The user's name
     * @param jsoPermissions The user's permissions, as objects of {@code section} and the
     *                       {@link PanelPermission#getDisplayName() permission's display name}
     * @param enabled        {@code true} if the user should be enabled;
     *                       {@code false} otherwise
     * @param canManageUsers {@code true} to allow the user to manage other users;
     *                       {@code false} to prohibit this
     * @param canRestartBot  {@code true} to allow the user to restart the bot via
     *                       the panel; {@code false} to prohibit this
     * @return The fitting {@link PanelResult result}, with the new password on success
     */
    public PanelResult create(String username, JSONArray jsoPermissions, boolean enabled, boolean canManageUsers, boolean canRestartBot) {
        return this.create(username, permissionsFromJSON(jsoPermissions), enabled, canManageUsers, canRestartBot);
    }

    /**
     * Creates a new {@link PanelUser panel user} if the user does not exist
     *
     * @param username       The user's name
     * @param permissions    The user's {@link PanelPermission permissions}
     * @param enabled        {@code true} if the user should be enabled;
     *                       {@code false} otherwise
     * @param canManageUsers {@code true} to allow the user to manage other users;
     *                       {@code false} to prohibit this
     * @param canRestartBot  {@code true} to allow the user to restart the bot via
     *                       the panel; {@code false} to prohibit this
     * @return The fitting {@link PanelResult result}, with the new password on success
     */
    public PanelResult create(String username, Map<String, PanelPermission> permissions, boolean enabled, boolean canManageUsers,
            boolean canRestartBot) {
        if (this.repository.exists(username)) {
            return PanelMessage.UserAlreadyExists.result();
        }

        String password;
        try {
            password = this.credentialHooks.inOneStep(() -> {
                // Passkeys can be left under a name that was used by a login from botlogin.txt, a new user must not inherit them
                this.credentialHooks.removeCredentials(username);
                return PanelUser.create(username, permissions, enabled, canManageUsers, canRestartBot);
            });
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
     */
    public PanelResult delete(String username) {
        PanelUser user = this.repository.findByName(username);
        if (user == null) {
            return PanelMessage.UserNotFound.result();
        }

        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig.result();
        }

        try {
            // One step, so a failure leaves the user and their passkeys in place
            this.credentialHooks.inOneStep(() -> {
                this.credentialHooks.removeCredentials(username);
                user.dodelete();
                return null;
            });
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
            return PanelMessage.SaveError.result();
        }

        return PanelMessage.Success.result("User successfully deleted");
    }

    /**
     * Changes a {@link PanelUser panel user's} properties
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can be edited
     *
     * @param currentUsername The user's name which should be edited
     * @param newUsername     The user's new name; {@code null} to not change the
     *                        username
     * @param jsoPermissions  The user's new permissions, as objects of {@code section} and the
     *                        {@link PanelPermission#getDisplayName() permission's display name}; empty to keep them
     * @param enabled         {@code true} to enable the user; {@code false} to
     *                        disable the user
     * @param canManageUsers  {@code true} to allow the user to manage other users;
     *                        {@code false} to prohibit this
     * @param canRestartBot   {@code true} to allow the user to restart the bot via
     *                        the panel; {@code false} to prohibit this
     * @return The fitting {@link PanelResult result}
     */
    public PanelResult edit(String currentUsername, String newUsername, JSONArray jsoPermissions, boolean enabled, boolean canManageUsers,
            boolean canRestartBot) {
        return this.edit(currentUsername, newUsername, permissionsFromJSON(jsoPermissions), enabled, Boolean.valueOf(canManageUsers),
                Boolean.valueOf(canRestartBot));
    }

    /**
     * Changes a {@link PanelUser panel user's} properties
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can be edited
     *
     * @param currentUsername The user's name which should be edited
     * @param newUsername     The user's new name; {@code null} to not change the
     *                        username
     * @param permissions     The user's new {@link PanelPermission permissions};
     *                        {@code null} or empty to keep them
     * @param enabled         {@code true} to enable the user; {@code false} to
     *                        disable the user
     * @return The fitting {@link PanelResult result}
     */
    public PanelResult edit(String currentUsername, String newUsername, Map<String, PanelPermission> permissions, boolean enabled) {
        return this.edit(currentUsername, newUsername, permissions, enabled, null, null);
    }

    /**
     * Changes a {@link PanelUser panel user's} properties
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can be edited
     *
     * @param currentUsername The user's name which should be edited
     * @param newUsername     The user's new name; {@code null} to not change the
     *                        username
     * @param permissions     The user's new {@link PanelPermission permissions};
     *                        {@code null} or empty to keep them
     * @param enabled         {@code true} to enable the user; {@code false} to
     *                        disable the user
     * @param canManageUsers  {@code true} to allow the user to manage other users;
     *                        {@code false} to prohibit this; {@code null} to keep it
     * @param canRestartBot   {@code true} to allow the user to restart the bot via
     *                        the panel; {@code false} to prohibit this; {@code null} to keep it
     * @return The fitting {@link PanelResult result}
     */
    public PanelResult edit(String currentUsername, String newUsername, Map<String, PanelPermission> permissions, boolean enabled,
            Boolean canManageUsers, Boolean canRestartBot) {
        PanelUser user = this.repository.findByName(currentUsername);
        if (user == null) {
            return PanelMessage.UserNotFound.result();
        }

        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig.result();
        }

        boolean rename = newUsername != null && !currentUsername.equals(newUsername);
        if (rename && this.repository.exists(newUsername)) {
            return PanelMessage.UserAlreadyExists.result();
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
            // One step, so a failure to move the passkeys also leaves the old name
            this.credentialHooks.inOneStep(() -> {
                if (rename) {
                    user.changeUsername(newUsername);
                }
                user.doupdate();
                // Only move the passkeys once the new name is really in use, or they would be left without an owner
                if (rename && this.repository.exists(newUsername)) {
                    this.credentialHooks.moveCredentials(currentUsername, newUsername);
                }

                if (!enabled) {
                    this.credentialHooks.endSessions(currentUsername);
                }
                return null;
            });
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
            return PanelMessage.SaveError.result();
        }

        return PanelMessage.Success.result("User successfully edited");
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
     * @return The fitting {@link PanelResult result}, with the new random password on success
     */
    public PanelResult resetPassword(String username) {
        PanelUser user = this.repository.findByName(username);
        if (user == null) {
            return PanelMessage.UserNotFound.result();
        }

        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig.result();
        }

        String password = user.generateNewPassword();

        try {
            // A reset must lock out anyone who had access, so passkeys can not be left behind. One step, so a failure
            // leaves neither a user without passkeys nor a new password that was never shown
            this.credentialHooks.inOneStep(() -> {
                this.credentialHooks.removeCredentials(username);
                // The websocket token is a login of its own, a new one is issued at the next login
                user.setToken(null);
                user.doupdate();
                return null;
            });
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
    public PanelResult removePassword(PanelUser user) {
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
    public PanelResult setPassword(PanelUser user, String newPassword) {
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
     * Reads the permissions sent by the panel
     *
     * @param jsoPermissions objects of {@code section} and the {@link PanelPermission#getDisplayName() permission's display name}
     * @return the permissions; empty for {@code null}
     */
    private static Map<String, PanelPermission> permissionsFromJSON(JSONArray jsoPermissions) {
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
    public void getAllUsersJSONObject(JSONStringer jsonObject) {
        jsonObject.array();
        for (PanelUser user : this.repository.findAll()) {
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
    public void getPermissionsJSONObject(JSONStringer jsonObject) {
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
    public void getUserJSONObject(String username, JSONStringer jsonObject) {
        PanelUser user = this.repository.findByName(username);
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
}
