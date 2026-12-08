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
package tv.phantombot.web.security;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import tv.phantombot.util.RandomStrings;
import tv.phantombot.util.crypto.Digest;

import tv.phantombot.PhantomBot;
import tv.phantombot.config.BotPropertiesStoredEvent;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.web.panel.user.ConfigLogins;

/**
 * Holds the sign-in values of the web server: the logins and tokens from {@code botlogin.txt}, rebuilt each time the properties are
 * saved, and the setup and broadcaster tokens, which only live in memory
 *
 * @author mcawful
 */
@Component
public final class CredentialsService {

    /**
     * The login page
     */
    private static final String LOGIN_URI = "/panel/login/";
    /**
     * The length of the setup token
     */
    private static final int SETUP_TOKEN_LENGTH = 20;
    /**
     * The length of the broadcaster token
     */
    private static final int BROADCASTER_TOKEN_LENGTH = 40;
    private final CaselessProperties caselessProperties;
    private final ObjectProvider<ConfigLogins> configLoginsProvider;
    /**
     * The sign-in values as they are now
     */
    private volatile Snapshot current;
    /**
     * The sign-in values written into the generated script files; {@code null} until they are written
     */
    private volatile Snapshot published;
    /**
     * Checks the setup token
     */
    private volatile HttpBasicAuthenticationHandler setupTokenLogin;
    /**
     * Checks the broadcaster token
     */
    private volatile HttpBasicAuthenticationHandler broadcasterLogin;
    /**
     * The SHA-256 of the broadcaster token, as the remote panel login sends it
     */
    private volatile String broadcasterTokenDigest;

    /**
     * The sign-in values from {@code botlogin.txt} at one moment
     *
     * @param webAuth the read/write token of the panel and the API
     * @param webAuthRo the read-only token
     * @param ytAuth the read/write token of the Song Requests player
     * @param ytAuthRo the read-only token of the Song Requests player
     * @param panelLogin checks the panel login and the panel users, for the panel and Song Requests pages
     * @param mainLogin checks the panel login only, for the Bot Setup and OAuth pages
     * @param apiLogin checks the API token or password
     */
    public record Snapshot(String webAuth, String webAuthRo, String ytAuth, String ytAuthRo,
            HttpBasicAuthenticationHandler panelLogin, HttpBasicAuthenticationHandler mainLogin, HttpSharedTokenOrPasswordAuthenticationHandler apiLogin) {
    }

    /**
     * Constructor
     *
     * @param caselessProperties the bot's properties
     * @param configLoginsProvider the panel logins from botlogin.txt
     */
    CredentialsService(CaselessProperties caselessProperties, ObjectProvider<ConfigLogins> configLoginsProvider) {
        this.caselessProperties = caselessProperties;
        this.configLoginsProvider = configLoginsProvider;
        this.current = this.build();
        this.rotateSetupToken(false);
        this.rotateBroadcasterToken(LOGIN_URI);
    }

    /**
     * Builds a snapshot from the properties
     *
     * @return the snapshot
     */
    private Snapshot build() {
        String panelUser = this.caselessProperties.getProperty("paneluser", "panel");
        String panelPassword = ConfigLogins.panelPassword(this.caselessProperties);
        // The chat login, without oauth:, is the API password; with no chat login, or an empty one, no password is accepted
        String oauth = this.caselessProperties.getProperty("oauth", "").replace("oauth:", "");
        return new Snapshot(this.caselessProperties.getProperty("webauth"), this.caselessProperties.getProperty("webauthro"),
                this.caselessProperties.getProperty("ytauth"), this.caselessProperties.getProperty("ytauthro"),
                new HttpBasicAuthenticationHandler("PhantomBot Web Panel", panelUser, panelPassword, LOGIN_URI, true),
                new HttpBasicAuthenticationHandler("PhantomBot Web OAuth", panelUser, panelPassword, LOGIN_URI),
                new HttpSharedTokenOrPasswordAuthenticationHandler(this.caselessProperties.getProperty("webauth"),
                        oauth.isBlank() ? null : oauth));
    }

    /**
     * Rebuilds the config users and the snapshot after the properties were saved. Runs before the other steps, so an error in one of them
     * does not leave the old passwords and tokens working
     *
     * @param event the event
     */
    @EventListener
    @Order(50)
    public void onPropertiesStored(BotPropertiesStoredEvent event) {
        tv.phantombot.console.debug.println("Reload credentials");
        this.configLoginsProvider.getObject().rebuild();
        this.rebuild();
    }

    /**
     * Rebuilds the snapshot from the properties
     */
    void rebuild() {
        this.current = this.build();
    }

    /**
     * Returns the sign-in values as they are now
     *
     * @return the snapshot
     */
    public Snapshot current() {
        return this.current;
    }

    /**
     * Returns the sign-in values that were written into the generated script files of the alerts and Song Requests pages, which are
     * only written at startup
     *
     * @return the snapshot, or {@code null} if the files were not written
     */
    public Snapshot published() {
        return this.published;
    }

    /**
     * Records the current sign-in values as the ones written into the generated script files
     *
     * @return the snapshot to write
     */
    public Snapshot publish() {
        this.published = this.current;
        return this.published;
    }

    /**
     * Returns the checker for the setup token, the Bot Setup login printed in the console
     *
     * @return the checker
     */
    public HttpBasicAuthenticationHandler setupTokenLogin() {
        return this.setupTokenLogin;
    }

    /**
     * Replaces the setup token after a request was refused. The login page then tells the user that a new login is in the console
     *
     * @param panelLoginRefused {@code true} if the request had a valid panel login, which {@code allowpanelusertosetup} does not allow
     * @return the new token
     */
    public synchronized String rotateSetupToken(boolean panelLoginRefused) {
        String extra = panelLoginRefused ? "The+panel+login+is+disabled+for+the+Setup+page%0A" : "";
        String token = RandomStrings.generate(SETUP_TOKEN_LENGTH);
        this.setupTokenLogin = new HttpBasicAuthenticationHandler("PhantomBot Web OAuth", "Token", token,
                LOGIN_URI + "?message=" + extra + "A+login+for+the+Setup+page+is+available+in+the+console");
        return token;
    }

    /**
     * Returns the checker for the broadcaster token, which lets the broadcaster open {@code /oauth/broadcaster}
     *
     * @return the checker
     */
    public HttpBasicAuthenticationHandler broadcasterLogin() {
        return this.broadcasterLogin;
    }

    /**
     * Replaces the broadcaster token
     *
     * @return the new token
     */
    public String rotateBroadcasterToken() {
        return this.rotateBroadcasterToken("/panel/login");
    }

    /**
     * Replaces the broadcaster token
     *
     * @param loginUri the login page a refused request is sent to
     * @return the new token
     */
    private synchronized String rotateBroadcasterToken(String loginUri) {
        String token = RandomStrings.generate(BROADCASTER_TOKEN_LENGTH);
        this.broadcasterLogin = new HttpBasicAuthenticationHandler("PhantomBot Web OAuth", "broadcaster", token, loginUri);
        this.broadcasterTokenDigest = Digest.sha256(token);
        return token;
    }

    /**
     * Checks the digest of a broadcaster token, as the remote panel login sends it
     *
     * @param digest the SHA-256 of the token in lowercase hex
     * @return {@code true} if it is the current broadcaster token
     */
    public boolean isBroadcasterTokenDigest(String digest) {
        return Digest.secretEquals(this.broadcasterTokenDigest, digest);
    }
}
