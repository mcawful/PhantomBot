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
package tv.phantombot.web.passkeys;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;

import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.util.crypto.Digest;
import tv.phantombot.web.WebSettings;
import tv.phantombot.web.passkeys.PanelPasskeyTable.PasskeyRecord;
import tv.phantombot.web.panel.user.ConfigLogins;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.panel.user.PanelUserHandler.PanelMessage;
import tv.phantombot.web.panel.user.PanelUserRepository;
import tv.phantombot.web.server.WebServerSettings;

/**
 * Passkeys of {@link PanelUser panel users}: who can use them, registering, listing and removing them, and the
 * one-time setup links that let a user add one without signing in.
 *
 * <p>The requests themselves are answered by {@link PasskeyWsActions} on the panel websocket and by
 * {@link PasskeyHttpEndpoint} for the login page.</p>
 *
 * @author mcawful
 */
@Component
public final class PasskeyService {

    /**
     * The most passkeys a single panel user can register
     */
    private static final int MAX_PASSKEYS = 20;
    /**
     * The longest name a passkey can be given
     */
    private static final int MAX_NAME_LENGTH = 64;
    /**
     * The longest origin that fits the column it is stored in
     */
    private static final int MAX_ORIGIN_LENGTH = 255;
    /**
     * How long a setup link works, in milliseconds
     */
    private static final long SETUP_LINK_LIFETIME_MILLIS = 86400000L;

    private final CaselessProperties caselessProperties;
    private final PasskeyStore store;
    private final PasskeyVerifier verifier;
    private final PanelSessionStore sessions;
    private final PanelUserRepository users;
    private final WebSettings webSettings;

    /**
     * Constructor
     *
     * @param caselessProperties the bot's settings
     * @param store the stored passkeys and setup links
     * @param verifier checks registrations
     * @param sessions the passkey sessions
     * @param users the panel users
     * @param webSettings the web server's settings, for the address in a printed setup link
     */
    public PasskeyService(CaselessProperties caselessProperties, PasskeyStore store, PasskeyVerifier verifier, PanelSessionStore sessions,
            PanelUserRepository users, WebSettings webSettings) {
        this.caselessProperties = caselessProperties;
        this.store = store;
        this.verifier = verifier;
        this.sessions = sessions;
        this.users = users;
        this.webSettings = webSettings;
    }

    /**
     * Builds the options for {@code navigator.credentials.create()}
     *
     * @param origin the origin of the page that registers the passkey
     * @param user the {@link PanelUser} who gets the passkey
     * @param challenge the challenge, as returned by {@link PasskeyVerifier#createChallenge()}
     * @return the options; binary values are base64url encoded
     */
    public JSONObject registrationOptions(String origin, PanelUser user, String challenge) {
        // Refused here, before the device creates a passkey that could not be stored
        if (origin != null && origin.length() > MAX_ORIGIN_LENGTH) {
            throw new IllegalArgumentException("The address of this panel is too long to be used with passkeys");
        }

        // The origin is part of the user handle, because a device keeps one passkey per host and user handle and
        // would otherwise replace the passkey of another bot on the same host which has a user with the same name
        String userHandle = origin + "/" + user.getUsername().toLowerCase();
        JSONArray excludeCredentials = new JSONArray();

        for (PasskeyRecord passkey : this.store.list(user.getUsername())) {
            excludeCredentials.put(new JSONObject().put("type", "public-key").put("id", passkey.credentialId()));
        }

        return new JSONObject()
                .put("challenge", challenge)
                .put("rp", new JSONObject().put("name", "PhantomBot"))
                .put("user", new JSONObject()
                        .put("id", PasskeyVerifier.encode(Digest.sha256(userHandle.getBytes(StandardCharsets.UTF_8))))
                        .put("name", user.getUsername())
                        .put("displayName", user.getUsername()))
                .put("pubKeyCredParams", new JSONArray()
                        .put(new JSONObject().put("type", "public-key").put("alg", -7))
                        .put(new JSONObject().put("type", "public-key").put("alg", -257)))
                .put("excludeCredentials", excludeCredentials)
                .put("authenticatorSelection", new JSONObject().put("residentKey", "required").put("userVerification", "required"))
                .put("attestation", "none")
                .put("timeout", PasskeyVerifier.CHALLENGE_TTL_MILLIS);
    }

    /**
     * Verifies the response to {@code navigator.credentials.create()} and stores the passkey
     *
     * @param user the {@link PanelUser} who gets the passkey
     * @param request the response, with {@code id}, {@code clientDataJSON}, {@code authenticatorData},
     *                {@code publicKey} (all base64url encoded) and an optional {@code name}
     * @param challenge the challenge that was issued for this registration
     * @param origin the origin of the page that registered the passkey
     * @return the {@code id} of the new passkey
     * @throws IllegalArgumentException if the registration is not valid
     */
    public String register(PanelUser user, JSONObject request, String challenge, String origin) {
        byte[] credentialId = PasskeyVerifier.decode(request.optString("id"), PasskeyVerifier.MAX_CREDENTIAL_ID);
        byte[] publicKey = PasskeyVerifier.decode(request.optString("publicKey"), PasskeyVerifier.MAX_KEY);
        long signCount = this.verifier.verifyRegistration(
                PasskeyVerifier.decode(request.optString("clientDataJSON"), PasskeyVerifier.MAX_CLIENT_DATA),
                PasskeyVerifier.decode(request.optString("authenticatorData"), PasskeyVerifier.MAX_AUTH_DATA),
                publicKey, credentialId, challenge, origin);
        String idHash = hashCredentialId(credentialId);
        String name = request.optString("name").trim();

        if (this.store.exists(idHash)) {
            throw new IllegalArgumentException("This passkey is already registered");
        }

        if (this.store.count(user.getUsername()) >= MAX_PASSKEYS) {
            throw new IllegalArgumentException("You can not register more than " + MAX_PASSKEYS + " passkeys");
        }

        if (name.isEmpty()) {
            name = "Passkey";
        } else if (name.length() > MAX_NAME_LENGTH) {
            name = name.substring(0, MAX_NAME_LENGTH);
        }

        this.store.add(idHash, PasskeyVerifier.encode(credentialId), user.getUsername(), PasskeyVerifier.encode(publicKey), origin, signCount, name);
        return idHash;
    }

    /**
     * Lists the passkeys of a panel user
     *
     * @param user the authenticated {@link PanelUser}
     * @return an array of objects with {@code id}, {@code name}, {@code origin} and {@code creationDate}
     */
    public JSONArray list(PanelUser user) {
        JSONArray passkeys = new JSONArray();

        for (PasskeyRecord passkey : this.store.list(user.getUsername())) {
            passkeys.put(new JSONObject().put("id", passkey.idHash()).put("name", passkey.name()).put("origin", passkey.origin())
                    .put("creationDate", passkey.creationDate()));
        }

        return passkeys;
    }

    /**
     * Removes one passkey of a panel user
     *
     * @param user the authenticated {@link PanelUser}
     * @param idHash the {@code id} of the passkey, as returned by {@link #list(PanelUser)}
     * @throws IllegalArgumentException if the user has no such passkey
     */
    public void delete(PanelUser user, String idHash) {
        this.store.locked(() -> {
            if (user.isPasswordless() && this.store.count(user.getUsername()) <= 1) {
                // The main login from botlogin.txt has no Set Password, it gets a password again when panelpasswordless is off
                throw new IllegalArgumentException("You sign in with passkeys only. " + (user.isConfigUser() ? "Turn off panelpasswordless"
                        : "Set a password") + " before you remove your last passkey");
            }

            if (!this.store.delete(user.getUsername(), idHash)) {
                throw new IllegalArgumentException("Passkey not found");
            }
        });
    }

    /**
     * Creates a one-time link that lets a panel user add a passkey without signing in, replacing
     * any earlier link of the user. The link works for {@link #SETUP_LINK_LIFETIME_MILLIS}
     *
     * @param username the user's name
     * @return the token of the link, which goes after {@code /panel/login/#setup=}
     * @throws IllegalArgumentException if the user does not exist or can not use passkeys
     */
    public String createSetupLink(String username) {
        PanelUser user = this.users.findByName(username);

        if (user == null) {
            throw new IllegalArgumentException(PanelMessage.UserNotFound.getMessage());
        }

        if (!this.canUse(user)) {
            throw new IllegalArgumentException("Passkeys are not available for this login");
        }

        String token = PasskeyVerifier.encode(PasskeyVerifier.randomBytes(30));
        this.store.replaceLink(user.getUsername(), Digest.sha256(token), System.currentTimeMillis() + SETUP_LINK_LIFETIME_MILLIS);
        return token;
    }

    /**
     * Prints a setup link in the console. The console does not know the address the panel is
     * opened on, so the link uses localhost and the port the web server started with
     *
     * @param token the token of the link
     */
    public void printSetupLink(String token) {
        WebServerSettings settings = this.webSettings.startup();
        String address = (settings.useHttps() ? "https" : "http") + "://localhost:" + settings.port();

        tv.phantombot.console.out.println(address + "/panel/login/#setup=" + token);
        tv.phantombot.console.out.println("If the panel is opened on another address, put that address in place of " + address);
    }

    /**
     * Prints a setup link for the main login from botlogin.txt while it has no passkey: at startup
     * while panelpasswordless is on, since it has no other way to sign in to the panel, and next to
     * a panel password the bot has just created, as the other way to sign in
     *
     * @param newPassword {@code true} if the bot has just created the panel password
     */
    public void printStartupSetupLink(boolean newPassword) {
        String username = this.caselessProperties.getProperty("paneluser", "panel");

        if ((!newPassword && !ConfigLogins.isPasswordless(this.caselessProperties)) || this.store.hasAny(username)) {
            return;
        }

        try {
            String token = this.createSetupLink(username);
            tv.phantombot.console.out.println();
            if (newPassword) {
                tv.phantombot.console.out.println("Or open this link within 24 hours to add a passkey instead. The panel login then signs in with passkeys only "
                        + "(panelpasswordless) and the password above is removed:");
            } else {
                tv.phantombot.console.out.println("The panel login " + username + " signs in with passkeys only (panelpasswordless) and has no passkey yet");
                tv.phantombot.console.out.println("Open this link within 24 hours to add one. It works once, and a new one is made each time the bot starts or its settings are saved:");
            }
            this.printSetupLink(token);
            tv.phantombot.console.out.println("Passkeys need the panel on http://localhost with usehttps set to false, or on HTTPS with a trusted certificate");
            tv.phantombot.console.out.println();
        } catch (IllegalArgumentException ex) {
            tv.phantombot.console.err.println("Unable to make a passkey setup link for " + username + ": " + ex.getMessage());
        }
    }

    /**
     * Finds the main login from botlogin.txt if a request carries a passkey session of it
     *
     * @param headers the request headers
     * @return the {@link PanelUser} of the main login; {@code null} if the request has no valid session of it
     */
    public PanelUser mainLoginSessionUser(HttpHeaders headers) {
        PanelSession session = this.sessions.find(headers);
        PanelUser user = session == null ? null : session.getUser();

        return user != null && user.isConfigUser() && this.canUse(user) ? user : null;
    }

    /**
     * Finds the panel user a setup link was made for
     *
     * @param token the token of the link
     * @param origin the {@code Origin} of the request, which the passkey is tied to
     * @return the {@link PanelUser}
     * @throws IllegalArgumentException if the link does not work, or the request has no {@code Origin}
     */
    public PanelUser setupLinkUser(String token, String origin) {
        if (origin == null) {
            throw new IllegalArgumentException("Missing Origin");
        }

        PasskeyStore.SetupLink link = this.store.findLink(Digest.sha256(token));
        PanelUser user = link == null ? null : this.users.findByName(link.username());

        if (link == null || link.expires() < System.currentTimeMillis() || user == null || !this.canUse(user)) {
            throw new IllegalArgumentException("This setup link has expired or was already used. Ask for a new one");
        }

        if (!user.isEnabled()) {
            throw new IllegalArgumentException("This panel user is disabled. Ask an admin to enable it, then open the link again");
        }

        return user;
    }

    /**
     * Checks if a panel user can use passkeys. Of the logins from botlogin.txt only the main one can, because the
     * websocket tokens of the others are handed out without a password and would let anyone register a passkey.
     * The main one can not either while a database user has the same name, because passkeys are stored by
     * username and a passkey of that user would otherwise sign in as the main login
     *
     * @param user the {@link PanelUser}
     * @return {@code true} if the user can register passkeys and sign in with them
     */
    public boolean canUse(PanelUser user) {
        if (!user.isConfigUser()) {
            return true;
        }

        return user.getUsername().equalsIgnoreCase(this.caselessProperties.getProperty("paneluser", "panel"))
                && !this.users.isStored(user.getUsername());
    }

    /**
     * Calculates the primary key of a passkey
     *
     * @param credentialId the credential ID
     * @return SHA-256 of the credential ID as a hex-encoded string
     */
    static String hashCredentialId(byte[] credentialId) {
        return String.format("%064x", new BigInteger(1, Digest.sha256(credentialId)));
    }
}
