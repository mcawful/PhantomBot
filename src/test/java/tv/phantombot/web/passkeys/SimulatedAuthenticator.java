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

import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;

import org.json.JSONObject;

/**
 * A passkey authenticator in software, answering as a browser does for {@code navigator.credentials.create()}
 * and {@code navigator.credentials.get()}. Shared by the unit and integration tests
 *
 * @author mcawful
 */
public final class SimulatedAuthenticator {

    /**
     * User present
     */
    public static final int FLAG_UP = 0x01;
    /**
     * User verified
     */
    public static final int FLAG_UV = 0x04;
    /**
     * Attested credential data included
     */
    public static final int FLAG_AT = 0x40;

    private final KeyPair keys;
    private final byte[] credentialId = new byte[16];
    /**
     * The signature counter sent with the next assertion
     */
    public long counter = 0L;

    /**
     * An authenticator with a new P-256 key
     *
     * @throws GeneralSecurityException if P-256 is not available
     */
    public SimulatedAuthenticator() throws GeneralSecurityException {
        this(generate("EC", new ECGenParameterSpec("secp256r1"), 0));
    }

    /**
     * An authenticator with the given key pair
     *
     * @param keys the key pair
     */
    public SimulatedAuthenticator(KeyPair keys) {
        this.keys = keys;
        new SecureRandom().nextBytes(this.credentialId);
    }

    /**
     * Generates a key pair
     *
     * @param algorithm {@code EC} or {@code RSA}
     * @param ecSpec the curve, for {@code EC}
     * @param rsaBits the key size, for {@code RSA}
     * @return the key pair
     * @throws GeneralSecurityException if the key can not be made
     */
    public static KeyPair generate(String algorithm, ECGenParameterSpec ecSpec, int rsaBits) throws GeneralSecurityException {
        KeyPairGenerator gen = KeyPairGenerator.getInstance(algorithm);
        if (ecSpec != null) {
            gen.initialize(ecSpec);
        } else {
            gen.initialize(rsaBits);
        }
        return gen.generateKeyPair();
    }

    /**
     * Encodes bytes as base64url without padding
     *
     * @param data the bytes
     * @return the text
     */
    public static String b64(byte[] data) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(data);
    }

    /**
     * Returns the credential ID
     *
     * @return the credential ID, base64url encoded
     */
    public String id() {
        return b64(this.credentialId);
    }

    /**
     * Returns the public key in SubjectPublicKeyInfo form
     *
     * @return the public key
     */
    public byte[] publicKey() {
        return this.keys.getPublic().getEncoded();
    }

    /**
     * Builds {@code clientDataJSON}
     *
     * @param type {@code webauthn.create} or {@code webauthn.get}
     * @param challenge the challenge
     * @param origin the origin the browser reports
     * @param crossOrigin the {@code crossOrigin} value
     * @return the raw client data
     */
    public static byte[] clientData(String type, String challenge, String origin, boolean crossOrigin) {
        return new JSONObject().put("type", type).put("challenge", challenge).put("origin", origin)
                .put("crossOrigin", crossOrigin).toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Builds the authenticator data of a registration
     *
     * @param rpOrigin the origin whose host is hashed as the relying party ID
     * @param flags the flags
     * @param credentialId the attested credential ID
     * @return the raw authenticator data
     */
    public byte[] registrationAuthData(String rpOrigin, int flags, byte[] credentialId) {
        ByteBuffer authData = ByteBuffer.allocate(32 + 1 + 4 + 16 + 2 + credentialId.length + 4);
        authData.put(rpIdHash(rpOrigin)).put((byte) flags).putInt(0).put(new byte[16]).putShort((short) credentialId.length)
                .put(credentialId).put(new byte[] {(byte) 0xa0, 0, 0, 0});
        return authData.array();
    }

    /**
     * Builds the authenticator data of an assertion
     *
     * @param rpOrigin the origin whose host is hashed as the relying party ID
     * @param flags the flags
     * @param signCount the signature counter
     * @return the raw authenticator data
     */
    public static byte[] assertionAuthData(String rpOrigin, int flags, long signCount) {
        ByteBuffer authData = ByteBuffer.allocate(37);
        authData.put(rpIdHash(rpOrigin)).put((byte) flags).putInt((int) signCount);
        return authData.array();
    }

    /**
     * Signs authenticator data and client data as an authenticator does
     *
     * @param authData the authenticator data
     * @param clientData the client data
     * @return the signature
     * @throws GeneralSecurityException if signing fails
     */
    public byte[] sign(byte[] authData, byte[] clientData) throws GeneralSecurityException {
        Signature sig = Signature.getInstance(this.keys.getPublic() instanceof ECPublicKey ? "SHA256withECDSA" : "SHA256withRSA");
        sig.initSign(this.keys.getPrivate());
        sig.update(authData);
        sig.update(MessageDigest.getInstance("SHA-256").digest(clientData));
        return sig.sign();
    }

    /**
     * The response to {@code navigator.credentials.create()} on an origin
     *
     * @param challenge the challenge
     * @param origin the origin
     * @return the fields the panel sends: {@code id}, {@code clientDataJSON}, {@code authenticatorData}, {@code publicKey}
     */
    public JSONObject create(String challenge, String origin) {
        return this.create(challenge, origin, origin);
    }

    /**
     * The response to {@code navigator.credentials.create()}, with the client data reporting another origin
     *
     * @param challenge the challenge
     * @param origin the origin whose host is the relying party ID
     * @param clientOrigin the origin in the client data
     * @return the fields the panel sends
     */
    public JSONObject create(String challenge, String origin, String clientOrigin) {
        return new JSONObject().put("id", this.id())
                .put("clientDataJSON", b64(clientData("webauthn.create", challenge, clientOrigin, false)))
                .put("authenticatorData", b64(this.registrationAuthData(origin, FLAG_UP | FLAG_UV | FLAG_AT, this.credentialId)))
                .put("publicKey", b64(this.publicKey()));
    }

    /**
     * The response to {@code navigator.credentials.get()} on an origin
     *
     * @param challenge the challenge
     * @param origin the origin
     * @return the fields the login page sends: {@code id}, {@code clientDataJSON}, {@code authenticatorData}, {@code signature}
     * @throws GeneralSecurityException if signing fails
     */
    public JSONObject get(String challenge, String origin) throws GeneralSecurityException {
        byte[] clientData = clientData("webauthn.get", challenge, origin, false);
        byte[] authData = assertionAuthData(origin, FLAG_UP | FLAG_UV, this.counter);
        return new JSONObject().put("id", this.id()).put("clientDataJSON", b64(clientData))
                .put("authenticatorData", b64(authData)).put("signature", b64(this.sign(authData, clientData)));
    }

    private static byte[] rpIdHash(String origin) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(URI.create(origin).getHost().getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
