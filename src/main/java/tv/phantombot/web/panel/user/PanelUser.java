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

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.jooq.conf.SettingsTools;
import org.json.JSONArray;
import org.json.JSONObject;

import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.datastore2.record.Record8;
import tv.phantombot.util.RandomStrings;
import tv.phantombot.util.crypto.Digest;

import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.PhantomBot;
import tv.phantombot.web.panel.WsPanelHandler;

/**
 * Represents a panel user and should be managed through {@link PanelUserHandler}
 *
 * @author Sartharon
 * @author gmt2001
 */
public final class PanelUser extends Record8<PanelUser, String, String, String, PermissionMap, Boolean, Long, Long, Boolean> {
    /**
     * Version of this record implementation
     */
    public static final long serialVersionUID = 1L;
    /**
     * Starts the stored password of a user who can only sign in with a passkey. A login sends a hex-encoded SHA-256,
     * which can never match it
     */
    static final String PASSWORDLESS = "!";
    private Type userType;
    /**
     * {@code true} for the config users that only a token signs in as: {@code <paneluser>_RO}, {@code <paneluser>_YT} and
     * {@code <paneluser>_YT_RO}
     */
    private boolean tokenOnly = false;

    /**
     * User types
     */
    public enum Type {
        /**
         * User originating from the botlogin.txt
         */
        CONFIG,
        /**
         * User originating from the database
         */
        DATABASE,
        /**
         * New user not saved to the database yet; temporary user
         */
        NEW;
    };

    /**
     * Default constructor
     */
    PanelUser() {
        super(PanelUserTable.instance(), true, () -> PanelUserTable.instance().USERNAME, () -> PanelUserTable.instance().PASSWORD,
            () -> PanelUserTable.instance().TOKEN, () -> PanelUserTable.instance().PERMISSIONS,
            () -> PanelUserTable.instance().ENABLED, () -> PanelUserTable.instance().CREATIONDATE,
            () -> PanelUserTable.instance().LASTLOGIN, () -> PanelUserTable.instance().HASSETPASSWORD);
        this.userType = Type.DATABASE;
    }

    /**
     * Constructor used when loading a database user
     */
    PanelUser(String username, JSONObject userJO) {
        this();
        this.setUsername(username);
        this.userType = Type.DATABASE;
        this.fromJSON(userJO);
    }

    /**
     * Constructor used for new database user creations
     *
     * @param username The username
     * @param permissions The permission set
     * @param enabled {@code true} to enable login
     * @param canManageUsers {@code true} to enable CRUD on other panel users (including self)
     * @param canRestartBot {@code true} to enable triggering bot restart, if configured
     */
    PanelUser(String username, Map<String, PanelPermission> permissions, boolean enabled, boolean canManageUsers, boolean canRestartBot) {
        this(username, permissions, Type.NEW, enabled, false, canManageUsers, canRestartBot);
    }

    /**
     * Constructor used for the users/tokens defined in botlogin.txt {@link Type#CONFIG}
     *
     * @param username The username
     * @param password The password
     * @param token The webauth token
     * @param canManage {@code true} to enable CRUD on panel users and triggering bot restart
     * @param permissions The permission set
     */
    PanelUser(String username, String password, String token, boolean canManage, Map<String, PanelPermission> permissions) {
        this(username, permissions, Type.CONFIG, true, true, canManage, canManage);
        this.changePassword(password);
        this.setToken(token);
        this.tokenOnly = !canManage;
    }

    /**
     * Internal constructor
     *
     * @param username The username
     * @param permissions The permission set
     * @param userType The user type
     * @param enabled {@code true} to enable login
     * @param hasSetPassword {@code false} to force password change on next login
     * @param canManageUsers {@code true} to enable CRUD on other panel users (including self if not {@link Type#CONFIG})
     * @param canRestartBot {@code true} to enable triggering bot restart, if configured
     */
    PanelUser(String username, Map<String, PanelPermission> permissions, Type userType, boolean enabled, boolean hasSetPassword, boolean canManageUsers, boolean canRestartBot) {
        this();
        this.values(username, "", null, PermissionMap.fromMap(permissions), enabled, 0L, 0L, hasSetPassword);
        this.userType = userType;
        this.setManageUserPermission(canManageUsers);
        this.setRestartPermission(canRestartBot);
    }

    /**
     * The panel user's name
     *
     * @return The panel user's current name
     */
    public String getUsername() {
        return this.value1();
    }

    /**
     * Sets the username
     *
     * @param value the username
     */
    public void setUsername(String value) {
        this.value1(value);
    }

    /**
     * The panel user's password
     *
     * @return The panel user's current password
     */
    public String getPassword() {
        return this.value2();
    }

    /**
     * Sets the password
     *
     * @param value the password
     */
    public void setPassword(String value) {
        this.value2(value);
    }

    /**
     *
     * The user's token
     *
     * @return the user's token
     */
    public String getToken() {
        return this.value3();
    }

    /**
     * Sets the token
     *
     * @param value the token
     */
    public void setToken(String value) {
        this.value3(value);
    }

    /**
     * The user's permissions
     *
     * @return the permissions
     */
    public PermissionMap getPermissions() {
        return this.value4();
    }

    /**
     * Sets the permissions on the record and clears the permissions map
     *
     * @param value the new permissions
     */
    public void setPermissions(PermissionMap value) {
        this.value4(value);
    }

    /**
     * Sets the permissions on the record and clears the permissions map
     *
     * @param value the new permissions
     */
    public void setPermissions(JSONArray value) {
        this.value4(PermissionMap.fromJSON(value));
    }

    /**
     * Indicates if the user is enabled
     * @return {@code true} if the user is enabled
     */
    public boolean isEnabled() {
        return this.value5();
    }

    /**
     * Sets if the account is enabled
     *
     * @param value {@code true} for enabled
     */
    public void setIsEnabled(Boolean value) {
        this.value5(value);
    }

    /**
     * The time at which this user was created
     * @return The time at which this user was created as Unix-Time
     */
    public long getCreationDate() {
        return this.value6();
    }

    /**
     * Sets the account creation timestamp, in millis
     *
     * @param value the timestamp
     */
    public void setCreationDate(Long value) {
        this.value6(value);
    }

    /**
     * The last time this user logged in to the panel
     * @return The last time this user logged in to the panel as Unix-Time; {@code -1} if the user has never logged in
     */
    public long getLastLogin() {
        return this.value7();
    }

    /**
     * Sets the last login timestamp, in millis
     *
     * @param value the timestamp
     */
    public void setLastLogin(Long value) {
        this.value7(value);
    }

    /**
     * Indicates if the user has set their password or if it was generated automatically
     * @return {@code true} if the user's current password has been generated automatically
     */
    public boolean hasSetPassword() {
        return this.value8();
    }

    /**
     * Sets if the current account password is a temporary password that must be changed on next login
     *
     * @param value {@code false} if a temporary password
     */
    public void setHasSetPassword(Boolean value) {
        this.value8(value);
    }

    /**
     * The user's current websocket authentication token
     * <p>
     * A new token will automatically be generated and the user saved if there is no current token
     * @return The user's current websocket authentication token
     * @see WsPanelHandler#handleFrame() token usage
     */
    String getAuthToken() {
        if (this.getToken() == null || this.getToken().isEmpty()) {
            generateNewAuthToken();
            if(this.userType == Type.DATABASE) {
                this.doupdate();
            }
        }
        return this.getToken();
    }

    /**
     * The user's {@link PanelPermission permissions}
     * @return The user's {@link PanelPermission permissions}
     */
    public Map<String, PanelPermission> getPermission() {
        return Collections.unmodifiableMap(this.getPermissions());
    }

    /**
     * The {@link Type user's type}
     * <p>
     * Used for user management
     * @return The {@link Type user type}
     */
    public Type getUserType() {
        return this.userType;
    }

    /**
     * Indicates if the panel user's properties (username, password, {@link PanelPermission permissions}, ...) can be changed
     * <p>
     * The user defined in the botlogin.txt cannot
     * @return {@code true} if the user's properties can be changed; {@code false} otherwise
     */
    public boolean canBeEdited() {
        return this.userType != Type.CONFIG;
    }

    /**
     * Indicates if the user is originating from the botlogin.txt
     * @return {@code true} if the user has been created from the username and password provided in the botlogin.txt
     */
    public boolean isConfigUser() {
        return this.userType == Type.CONFIG;
    }

    /**
     * Indicates if the user is one of the config users that only a token signs in as
     *
     * @return {@code true} for {@code <paneluser>_RO}, {@code <paneluser>_YT} and {@code <paneluser>_YT_RO} from botlogin.txt
     */
    public boolean isTokenOnlyConfigUser() {
        return this.userType == Type.CONFIG && this.tokenOnly;
    }

    /**
     * Indicates if this user is allowed to manage other panel users
     *
     * @return {@code true} if allowed
     */
    public boolean canManageUsers() {
        return this.isConfigUser() || (this.getPermissions().containsKey("canManageUsers") && this.getPermissions().get("canManageUsers").equals(PanelPermission.READ_WRITE));
    }

    /**
     * Allows or disallows the user to mange other user
     * @param permission {@code true} allows the user to manage users; {@code false} prohibits it
     */
    void setManageUserPermission(boolean permission) {
        PermissionMap permissions = this.getPermissions();
        permissions.put("canManageUsers", permission ? PanelPermission.READ_WRITE : PanelPermission.READ_ONLY);
        if (permission && !permissions.containsKey("settings")) {
            permissions.put("settings", PanelPermission.READ_ONLY);
        }

        this.setPermissions(permissions);
    }

    /**
     * Indicates if this user is allowed to restart the bot
     *
     * @return {@code true} if allowed
     */
    public boolean canRestartBot() {
        return this.isConfigUser() || (this.getPermissions().containsKey("canRestartBot") && this.getPermissions().get("canRestartBot").equals(PanelPermission.READ_WRITE));
    }

    /**
     * Allows or disallows the user to restart the bot
     * @param permission {@code true} allows the user to restart the bot; {@code false} prohibits it
     */
    void setRestartPermission(boolean permission) {
        PermissionMap permissions = this.getPermissions();
        permissions.put("canRestartBot", permission ? PanelPermission.READ_WRITE : PanelPermission.READ_ONLY);
        if (permission && !permissions.containsKey("settings")) {
            permissions.put("settings", PanelPermission.READ_ONLY);
        }
        this.setPermissions(permissions);
    }

    private void setCreationDateNOW(){
        this.setCreationDate(System.currentTimeMillis());
    }

    /**
     * Updates the last time the user has logged in on the panel
     */
    void setLastLoginNOW() {
        this.setLastLogin(System.currentTimeMillis());
    }

    /**
     * Changes the user's password and marks that the password has been manually set by the user
     * @param password The new password
     */
    void changePassword(String password) {
        this.setPassword(password);
        this.setHasSetPassword(true);
    }

    /**
     * Changes the user's {@link PanelPermission permissions}
     * @param permission The new {@link PanelPermission permissions}
     */
    void setPermission(Map<String, PanelPermission> permissions) {
        this.setPermission(PermissionMap.fromMap(permissions));
    }

    /**
     * Changes the user's {@link PanelPermission permissions}
     * @param permission The new {@link PanelPermission permissions}
     */
    void setPermission(PermissionMap permissions) {
        if (!permissions.containsKey("dashboard")) {
            permissions.put("dashboard", PanelPermission.READ_ONLY);
        }

        this.setPermissions(permissions);
    }

    /**
     * Enables or disables the user
     * @param enabled {@code true} enables the user; {@code false} disabled the user
     */
    void setEnabled(boolean enabled) {
        this.setIsEnabled(enabled);
    }

    /**
     * Generates a new websocket authentication token for the user
     * @see WsPanelHandler#handleFrame() token usage
     */
    private void generateNewAuthToken() {
        String tempToken = RandomStrings.generate(30);

        while (Datastore2.instance().dslContext().fetchExists(PanelUserTable.instance(), PanelUserTable.instance().TOKEN.eq(tempToken))) {
            tempToken = RandomStrings.generate(30);
        }

        this.setToken(tempToken);
    }

    /**
     * Checks if the user can only sign in with a passkey
     *
     * @return {@code true} if signing in with a password is turned off
     */
    public boolean isPasswordless() {
        return this.getPassword().startsWith(PASSWORDLESS);
    }

    /**
     * Turns off signing in with a password, and retires the websocket token, which is a login of its own. The random
     * part tells this apart from an earlier time the password was off, for connections that check it has not changed
     */
    void removePassword() {
        this.changePassword(PASSWORDLESS + RandomStrings.generate(30));
        this.setToken(null);
    }

    /**
     * Generates a new random 10 character long user password
     * @return The new password assigned to the user in plaintext
     * @see PhantomBot#generateRandomString(int) random string generation
     */
    String generateNewPassword() {
        String temp = RandomStrings.generate(10);
        this.setPassword(Digest.sha256(temp));
        this.setHasSetPassword(false);
        return temp;
    }

    /**
     * Changes the user's username
     */
    void changeUsername(String newUsername) {
        try {
            // A user loaded from the database is attached to the default configuration, which silently ignores a changed primary key
            this.attach(this.configuration().derive(SettingsTools.clone(this.configuration().settings()).withUpdatablePrimaryKeys(true)));
            this.setUsername(newUsername);
            this.doupdate();
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }

    /**
     * Gets the users {@link PanelPermission permissions} as a {@link JSONArray}
     * @param asDisplayName Indicates if the {@link PanelPermission permissions} should be included with their display name
     * @return A {@link JSONArray} with the users permissions
     */
    JSONArray getPermissionsToJSON(boolean asDisplayName) {
        return this.getPermissions().toJSON(asDisplayName, false);
    }

    private void fromJSON(JSONObject userJO) {
        this.setPassword(userJO.getString("pass"));
        this.setToken(userJO.getString("token"));
        this.setHasSetPassword(userJO.getBoolean("hasSetPassword"));
        this.setEnabled(userJO.getBoolean("enabled"));
        this.setLastLogin(userJO.getLong("lastLogin"));
        this.setCreationDate(userJO.getLong("creationDate"));
        this.setPermissions(userJO.getJSONArray("permissions"));
    }

    /**
     * Inserts the user into the database as a new row
     */
    void doinsert() {
        if (this.userType == Type.CONFIG) {
            return;
        }

        this.insert();
        this.userType = Type.DATABASE;
    }

    /**
     * Updates the existing user row in the database
     */
    void doupdate() {
        if (this.userType != Type.DATABASE) {
            return;
        }

        this.update();
    }

    /**
     * Deletes the user row from the database
     */
    void dodelete() {
        if (this.userType != Type.DATABASE) {
            return;
        }

        this.delete();
    }

    /**
     * Creates a new panel user and saves the user in the database
     * @param username The username of the new panel user
     * @param permission The user's {@link PanelPermission permissions}; {@code null} to assign no permissions}
     * @param enabled {@code true} to enable the user; {@code false} to disable the user
     * @return The password generated for the new user
     */
    public static String create(String username, Map<String, PanelPermission> permissions, boolean enabled) {
        return create(username, permissions, enabled, false, false);
    }

    /**
     * Creates a new panel user and saves the user in the database
     * @param username The username of the new panel user
     * @param permission The user's {@link PanelPermission permissions}; {@code null} to assign no permissions}
     * @param enabled {@code true} to enable the user; {@code false} to disable the user
     * @return The password generated for the new user
     */
    public static String create(String username, Map<String, PanelPermission> permissions, boolean enabled, boolean canManageUsers, boolean canRestartBot) {
        PanelUser user = new PanelUser(username, permissions, enabled, canManageUsers, canRestartBot);
        user.setCreationDateNOW();
        user.generateNewAuthToken();
        String password = user.generateNewPassword();
        user.doinsert();
        return password;
    }

    /**
     * Looks up a panel user by their username
     * @param username the username to lookup
     * @return the {@link PanelUser}; {@code null} if not found
     * @deprecated Inject {@link PanelUserRepository} and use {@link PanelUserRepository#findByName(String)}
     */
    @Deprecated
    public static PanelUser LookupByUsername(String username) {
        return PhantomBotApplication.getBean(PanelUserRepository.class).findByName(username);
    }

    /**
     * Looks up a panel user by their websocket token
     * @param token the websocket token to lookup
     * @return the {@link PanelUser}; {@code null} if not found
     * @deprecated Inject {@link PanelUserRepository} and use {@link PanelUserRepository#findByToken(String)}
     */
    @Deprecated
    public static PanelUser LookupByAuthToken(String token) {
        return PhantomBotApplication.getBean(PanelUserRepository.class).findByToken(token);
    }

    /**
     * Gets a list of all users, except for the config user
     *
     * @return a list of users
     * @deprecated Inject {@link PanelUserRepository} and use {@link PanelUserRepository#findAll()}
     */
    @Deprecated
    public static List<PanelUser> GetAll() {
        return PhantomBotApplication.getBean(PanelUserRepository.class).findAll();
    }

    /**
     * Indicates if the user with the specified username exists
     *
     * @param username the username to check
     * @return {@code true} if the username already exists in the database or is the config user
     * @deprecated Inject {@link PanelUserRepository} and use {@link PanelUserRepository#exists(String)}
     */
    @Deprecated
    public static boolean UserExists(String username) {
        return PhantomBotApplication.getBean(PanelUserRepository.class).exists(username);
    }

    /**
     * Builds the panel config users again from botlogin.txt
     *
     * @deprecated Inject {@link ConfigLogins} and use {@link ConfigLogins#rebuild()}
     */
    @Deprecated
    public static void reloadConfigUsers() {
        PhantomBotApplication.getBean(ConfigLogins.class).rebuild();
    }
}
