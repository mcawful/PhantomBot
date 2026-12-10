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

import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.config.CaselessProperties.Transaction;
import tv.phantombot.util.RandomStrings;
import tv.phantombot.util.crypto.Digest;

/**
 * The panel logins from botlogin.txt: the main login {@code <paneluser>}, and {@code <paneluser>_RO}, {@code _YT} and
 * {@code _YT_RO}, which only their tokens sign in as. They are built when the bean is created, again just before the web
 * server starts, and whenever the settings are saved (including the panel password the bot makes at its first start)
 *
 * @author Sartharon
 * @author gmt2001
 * @author mcawful
 */
@Component
public final class ConfigLogins {

    private final CaselessProperties caselessProperties;
    private final PanelPermissionService permissions;
    /**
     * The stored password of the logins while panelpasswordless is on, random so it is never known. Made once per
     * start, so connections opened before a settings save keep working
     */
    private final String passwordlessMarker = PanelUser.PASSWORDLESS + RandomStrings.generate(30);
    private volatile List<PanelUser> users;

    /**
     * Constructor
     *
     * @param caselessProperties the settings
     * @param permissions gives the logins access to every section
     */
    public ConfigLogins(CaselessProperties caselessProperties, PanelPermissionService permissions) {
        this.caselessProperties = caselessProperties;
        this.permissions = permissions;
        this.users = this.build();
    }

    /**
     * Builds the logins from botlogin.txt
     *
     * @return the users
     */
    private List<PanelUser> build() {
        // While panelpasswordless is on, they get a stored password that no login matches
        String password = isPasswordless(this.caselessProperties) ? this.passwordlessMarker
                : Digest.sha256(panelPassword(this.caselessProperties));
        String name = panelUser(this.caselessProperties);

        return List.of(
                new PanelUser(name, password, this.caselessProperties.getProperty("webauth"), true, this.permissions.accessPermissions(true)),
                new PanelUser(name + "_RO", password, this.caselessProperties.getProperty("webauthro"), false, this.permissions.accessPermissions(false)),
                new PanelUser(name + "_YT", password, this.caselessProperties.getProperty("ytauth"), false, this.permissions.accessPermissions(true)),
                new PanelUser(name + "_YT_RO", password, this.caselessProperties.getProperty("ytauthro"), false, this.permissions.accessPermissions(false)));
    }

    /**
     * Builds the logins again from botlogin.txt, so a changed panelpassword or panelpasswordless applies without a
     * restart. Connections opened before keep the old user, so the passkey actions refuse them
     */
    public void rebuild() {
        this.users = this.build();
    }

    /**
     * Finds a login by name, ignoring case
     *
     * @param username the name
     * @return the {@link PanelUser}; {@code null} if none has the name
     */
    public PanelUser find(String username) {
        return this.users.stream().filter(u -> u.getUsername().equalsIgnoreCase(username)).findFirst().orElse(null);
    }

    /**
     * Finds a login by its websocket token
     *
     * @param token the token
     * @return the {@link PanelUser}; {@code null} if none has the token
     */
    public PanelUser findByToken(String token) {
        return this.users.stream().filter(u -> Digest.secretEquals(token, u.getToken())).findFirst().orElse(null);
    }

    /**
     * Turns on panelpasswordless and removes panelpassword, after the main login from botlogin.txt added a passkey with
     * a setup link. Also replaces webauth, the websocket token that its password logins were given. Saving the settings
     * reloads them, so this applies at once
     */
    public void switchToPasswordless() {
        Transaction t = this.caselessProperties.startTransaction();
        t.setProperty("panelpasswordless", true);
        t.remove("panelpassword");
        t.setProperty("webauth", RandomStrings.generate(30));
        t.commit();
    }

    /**
     * The name of the main panel login from botlogin.txt; the other three add a suffix to it. Reads the settings only, so it works before
     * the application context exists. A colon, which a Basic login can not carry, is left out; {@link
     * tv.phantombot.web.panel.PanelLoginBootstrap#checkPanelLogin()} saves the name without it
     *
     * @param caselessProperties the settings
     * @return paneluser, without colons
     */
    public static String panelUser(CaselessProperties caselessProperties) {
        /**
         * @botproperty paneluser - The username to login to the panel. Default `panel`
         * @botpropertycatsort paneluser 20 40 Panel Login
         */
        return caselessProperties.getProperty("paneluser", "panel").replace(":", "");
    }

    /**
     * Checks if the logins from botlogin.txt can only sign in with a passkey. Reads the settings only, so it works
     * before the application context exists
     *
     * @param caselessProperties the settings
     * @return {@code true} if panelpasswordless is on
     */
    public static boolean isPasswordless(CaselessProperties caselessProperties) {
        /**
         * @botproperty panelpasswordless - If `true`, the panel login (and its _RO and _YT logins) can only sign in with a passkey and panelpassword is not accepted anywhere. Turned on, and panelpassword removed, when the panel login adds a passkey with a setup link. Only turn it on where passkeys work (HTTPS with a trusted certificate, or http://localhost). While it has no passkey, a one-time setup link is printed in the console at startup. Default `false`
         * @botpropertycatsort panelpasswordless 35 40 Panel Login
         */
        return caselessProperties.getPropertyAsBoolean("panelpasswordless", false);
    }

    /**
     * The password of the logins from botlogin.txt, for the pages that check it themselves
     *
     * @param caselessProperties the settings
     * @return panelpassword; a random password that nobody knows while panelpasswordless is on
     */
    public static String panelPassword(CaselessProperties caselessProperties) {
        /**
         * @botproperty panelpassword - The password to login to the panel. Default is a randomly generated password
         * @botpropertycatsort panelpassword 30 40 Panel Login
         */
        return isPasswordless(caselessProperties) ? RandomStrings.generate(40) : caselessProperties.getProperty("panelpassword", "panel");
    }

    /**
     * The console line that tells how the panel login from botlogin.txt signs in
     *
     * @param caselessProperties the settings
     * @return the current panel password; or that it signs in with passkeys only
     */
    public static String passwordLine(CaselessProperties caselessProperties) {
        return isPasswordless(caselessProperties) ? "The panel login signs in with passkeys only (panelpasswordless)"
                : "The current panel password is: " + caselessProperties.getProperty("panelpassword", "");
    }
}
