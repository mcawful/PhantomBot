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
package tv.phantombot.web.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.KeyPair;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

/**
 * Checks the self-signed certificate the web server makes for itself when no certificate file is set
 *
 * @author mcawful
 */
class SelfSignedX509CertificateGeneratorTest {

    /**
     * The certificate names the host as subject and issuer, lasts the days asked for, uses the algorithm asked for and is
     * signed by its own key
     *
     * @throws Exception if the certificate can not be made
     */
    @Test
    void makesASelfSignedCertificate() throws Exception {
        KeyPair pair = SelfSignedX509CertificateGenerator.generateKeyPair(SelfSignedX509CertificateGenerator.RECOMMENDED_KEY_SIZE);
        String dn = SelfSignedX509CertificateGenerator.generateDistinguishedName("bot.example.test");
        Instant before = Instant.now();

        X509Certificate cert = SelfSignedX509CertificateGenerator.generateCertificate(dn, pair,
                SelfSignedX509CertificateGenerator.RECOMMENDED_VALIDITY_DAYS, SelfSignedX509CertificateGenerator.RECOMMENDED_SIG_ALGO);

        assertEquals(cert.getSubjectX500Principal(), cert.getIssuerX500Principal());
        assertTrue(cert.getSubjectX500Principal().getName().contains("CN=bot.example.test"), cert.getSubjectX500Principal().getName());
        assertEquals(SelfSignedX509CertificateGenerator.RECOMMENDED_SIG_ALGO, cert.getSigAlgName());
        assertEquals(3, cert.getVersion());
        assertEquals(pair.getPublic(), cert.getPublicKey());
        Duration validity = Duration.between(cert.getNotBefore().toInstant(), cert.getNotAfter().toInstant());
        assertEquals(Duration.ofDays(SelfSignedX509CertificateGenerator.RECOMMENDED_VALIDITY_DAYS).toMinutes(), validity.toMinutes());
        assertFalse(cert.getNotBefore().toInstant().isBefore(before.minusSeconds(1)));
        cert.checkValidity();
        cert.verify(pair.getPublic());
    }
}
