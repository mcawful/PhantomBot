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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.security.GeneralSecurityException;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/**
 * Checks the passkey registration and assertion checks with a simulated authenticator
 *
 * @author mcawful
 */
class PasskeyVerifierTest {

    private static final String ORIGIN = "http://localhost:25000";
    private static final PasskeyVerifier VERIFIER = new PasskeyVerifier();
    private static final int ALL = SimulatedAuthenticator.FLAG_UP | SimulatedAuthenticator.FLAG_UV | SimulatedAuthenticator.FLAG_AT;

    private static byte[] d(JSONObject o, String key) {
        return Base64.getUrlDecoder().decode(o.getString(key));
    }

    private static long register(SimulatedAuthenticator auth, JSONObject r, String challenge, String origin) {
        return VERIFIER.verifyRegistration(d(r, "clientDataJSON"), d(r, "authenticatorData"), d(r, "publicKey"),
                d(r, "id"), challenge, origin);
    }

    private static long assertion(SimulatedAuthenticator auth, JSONObject r, String origin, long stored) {
        return VERIFIER.verifyAssertion(d(r, "clientDataJSON"), d(r, "authenticatorData"), d(r, "signature"),
                auth.publicKey(), origin, stored);
    }

    /**
     * A registration from the simulated authenticator passes, on HTTPS and on {@code http://localhost}
     */
    @Test
    void acceptsRegistration() throws GeneralSecurityException {
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        String challenge = VERIFIER.createChallenge();
        assertEquals(0L, register(auth, auth.create(challenge, ORIGIN), challenge, ORIGIN));
        challenge = VERIFIER.createChallenge();
        assertEquals(0L, register(auth, auth.create(challenge, "https://bot.example.com"), challenge, "https://bot.example.com"));
    }

    /**
     * The client data must be a create ceremony for the expected origin and challenge, not cross-origin
     */
    @Test
    void refusesBadRegistrationClientData() throws GeneralSecurityException {
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        String challenge = VERIFIER.createChallenge();
        byte[] authData = auth.registrationAuthData(ORIGIN, ALL, Base64.getUrlDecoder().decode(auth.id()));
        byte[] id = Base64.getUrlDecoder().decode(auth.id());

        for (byte[] clientData : new byte[][] {
            SimulatedAuthenticator.clientData("webauthn.get", challenge, ORIGIN, false),
            SimulatedAuthenticator.clientData("webauthn.create", challenge, "http://localhost:25001", false),
            SimulatedAuthenticator.clientData("webauthn.create", challenge, ORIGIN, true),
            SimulatedAuthenticator.clientData("webauthn.create", VERIFIER.createChallenge(), ORIGIN, false),
            "not json".getBytes()
        }) {
            assertThrows(IllegalArgumentException.class, () -> VERIFIER.verifyRegistration(clientData, authData, auth.publicKey(), id,
                    challenge, ORIGIN));
        }
    }

    /**
     * Only HTTPS origins and {@code http://localhost} can use passkeys
     */
    @Test
    void refusesOtherOrigins() throws GeneralSecurityException {
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        for (String origin : new String[] {"http://bot.example.com", "http://127.0.0.1:25000", "ftp://localhost", "localhost", "https://"}) {
            String challenge = VERIFIER.createChallenge();
            JSONObject r = auth.create(challenge, "https://bot.example.com", origin);
            assertThrows(IllegalArgumentException.class, () -> register(auth, r, challenge, origin), origin);
        }
    }

    /**
     * A challenge whose tag does not match, or that is not a challenge of this bot, is refused
     */
    @Test
    void refusesForgedChallenges() throws GeneralSecurityException {
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        byte[] real = Base64.getUrlDecoder().decode(VERIFIER.createChallenge());
        real[0] ^= 1;
        for (String challenge : new String[] {SimulatedAuthenticator.b64(real), SimulatedAuthenticator.b64(new byte[40]), "AAAA"}) {
            assertThrows(IllegalArgumentException.class, () -> register(auth, auth.create(challenge, ORIGIN), challenge, ORIGIN), challenge);
        }
    }

    /**
     * A challenge of another verifier, such as one handed out before the bot restarted, is refused
     */
    @Test
    void refusesAChallengeOfAnotherVerifier() throws GeneralSecurityException {
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        String challenge = new PasskeyVerifier().createChallenge();
        assertThrows(IllegalArgumentException.class, () -> register(auth, auth.create(challenge, ORIGIN), challenge, ORIGIN));
    }

    /**
     * The authenticator data must hash the right host, carry the user present and verified flags and the attested credential
     */
    @Test
    void refusesBadRegistrationAuthData() throws GeneralSecurityException {
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        byte[] id = Base64.getUrlDecoder().decode(auth.id());
        byte[] other = id.clone();
        other[0] ^= 1;
        String challenge = VERIFIER.createChallenge();
        byte[] clientData = SimulatedAuthenticator.clientData("webauthn.create", challenge, ORIGIN, false);
        byte[] truncated = auth.registrationAuthData(ORIGIN, ALL, id);
        truncated = java.util.Arrays.copyOf(truncated, 37 + 18 + 4);

        for (byte[] authData : new byte[][] {
            auth.registrationAuthData("https://other.example.com", ALL, id),
            auth.registrationAuthData(ORIGIN, ALL & ~SimulatedAuthenticator.FLAG_UP, id),
            auth.registrationAuthData(ORIGIN, ALL & ~SimulatedAuthenticator.FLAG_UV, id),
            auth.registrationAuthData(ORIGIN, ALL & ~SimulatedAuthenticator.FLAG_AT, id),
            auth.registrationAuthData(ORIGIN, ALL, other),
            truncated,
            new byte[36]
        }) {
            assertThrows(IllegalArgumentException.class, () -> VERIFIER.verifyRegistration(clientData, authData, auth.publicKey(), id,
                    challenge, ORIGIN));
        }
    }

    /**
     * P-256 and RSA keys of 2048 bits are accepted; other curves and smaller RSA keys are not
     */
    @Test
    void checksKeyTypes() throws GeneralSecurityException {
        SimulatedAuthenticator rsa = new SimulatedAuthenticator(SimulatedAuthenticator.generate("RSA", null, 2048));
        String challenge = VERIFIER.createChallenge();
        assertEquals(0L, register(rsa, rsa.create(challenge, ORIGIN), challenge, ORIGIN));

        for (SimulatedAuthenticator auth : new SimulatedAuthenticator[] {
            new SimulatedAuthenticator(SimulatedAuthenticator.generate("RSA", null, 1024)),
            new SimulatedAuthenticator(SimulatedAuthenticator.generate("EC", new ECGenParameterSpec("secp384r1"), 0))
        }) {
            String c = VERIFIER.createChallenge();
            assertThrows(IllegalArgumentException.class, () -> register(auth, auth.create(c, ORIGIN), c, ORIGIN));
        }
    }

    /**
     * An assertion passes once; the same challenge is refused the second time
     */
    @Test
    void acceptsAssertionOnce() throws GeneralSecurityException {
        for (SimulatedAuthenticator auth : new SimulatedAuthenticator[] {
            new SimulatedAuthenticator(), new SimulatedAuthenticator(SimulatedAuthenticator.generate("RSA", null, 2048))
        }) {
            JSONObject r = auth.get(VERIFIER.createChallenge(), ORIGIN);
            assertEquals(0L, assertion(auth, r, ORIGIN, 0L));
            assertThrows(IllegalArgumentException.class, () -> assertion(auth, r, ORIGIN, 0L));
        }
    }

    /**
     * An assertion signed by another key, on another origin, or for a registration ceremony is refused
     */
    @Test
    void refusesBadAssertions() throws GeneralSecurityException {
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        SimulatedAuthenticator other = new SimulatedAuthenticator();
        JSONObject signedByOther = other.get(VERIFIER.createChallenge(), ORIGIN);
        assertThrows(IllegalArgumentException.class, () -> assertion(auth, signedByOther, ORIGIN, 0L));

        JSONObject otherOrigin = auth.get(VERIFIER.createChallenge(), "https://bot.example.com");
        assertThrows(IllegalArgumentException.class, () -> assertion(auth, otherOrigin, ORIGIN, 0L));

        String challenge = VERIFIER.createChallenge();
        byte[] clientData = SimulatedAuthenticator.clientData("webauthn.create", challenge, ORIGIN, false);
        byte[] authData = SimulatedAuthenticator.assertionAuthData(ORIGIN, SimulatedAuthenticator.FLAG_UP | SimulatedAuthenticator.FLAG_UV, 0L);
        byte[] signature = auth.sign(authData, clientData);
        assertThrows(IllegalArgumentException.class, () -> VERIFIER.verifyAssertion(clientData, authData, signature, auth.publicKey(),
                ORIGIN, 0L));

        byte[] notVerified = SimulatedAuthenticator.assertionAuthData(ORIGIN, SimulatedAuthenticator.FLAG_UP, 0L);
        byte[] clientData2 = SimulatedAuthenticator.clientData("webauthn.get", VERIFIER.createChallenge(), ORIGIN, false);
        byte[] signature2 = auth.sign(notVerified, clientData2);
        assertThrows(IllegalArgumentException.class, () -> VERIFIER.verifyAssertion(clientData2, notVerified, signature2,
                auth.publicKey(), ORIGIN, 0L));
    }

    /**
     * An ECDSA signature of two zeroes, which some Java 17 releases accept for any message, is refused
     */
    @Test
    void refusesZeroSignature() throws GeneralSecurityException {
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        JSONObject r = auth.get(VERIFIER.createChallenge(), ORIGIN);
        byte[] zero = {0x30, 0x06, 0x02, 0x01, 0x00, 0x02, 0x01, 0x00};
        assertThrows(IllegalArgumentException.class, () -> VERIFIER.verifyAssertion(d(r, "clientDataJSON"), d(r, "authenticatorData"),
                zero, auth.publicKey(), ORIGIN, 0L));
    }

    /**
     * The counter must go up unless both the stored and the new one are 0
     */
    @Test
    void checksCounter() throws GeneralSecurityException {
        SimulatedAuthenticator auth = new SimulatedAuthenticator();
        auth.counter = 5L;
        JSONObject same = auth.get(VERIFIER.createChallenge(), ORIGIN);
        assertThrows(IllegalArgumentException.class, () -> assertion(auth, same, ORIGIN, 5L));
        auth.counter = 0L;
        JSONObject reset = auth.get(VERIFIER.createChallenge(), ORIGIN);
        assertThrows(IllegalArgumentException.class, () -> assertion(auth, reset, ORIGIN, 5L));
        auth.counter = 6L;
        assertEquals(6L, assertion(auth, auth.get(VERIFIER.createChallenge(), ORIGIN), ORIGIN, 5L));
    }

    /**
     * Base64url values round trip; missing and oversized values are refused; challenges differ
     */
    @Test
    void encodesValues() {
        byte[] data = PasskeyVerifier.randomBytes(30);
        assertArrayEquals(data, PasskeyVerifier.decode(PasskeyVerifier.encode(data), 30));
        assertThrows(IllegalArgumentException.class, () -> PasskeyVerifier.decode(PasskeyVerifier.encode(data), 29));
        assertThrows(IllegalArgumentException.class, () -> PasskeyVerifier.decode(null, 30));
        assertThrows(IllegalArgumentException.class, () -> PasskeyVerifier.decode("", 30));
        assertThrows(IllegalArgumentException.class, () -> PasskeyVerifier.decode("A".repeat(100), 30));
        assertNotEquals(VERIFIER.createChallenge(), VERIFIER.createChallenge());
    }
}
