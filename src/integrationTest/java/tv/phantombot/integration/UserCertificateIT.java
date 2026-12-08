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
package tv.phantombot.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Checks a bot that serves HTTPS with a certificate of its own owner's, given as a JKS or as a PEM certificate and key
 *
 * @author mcawful
 */
class UserCertificateIT {

    /**
     * The certificate's subject, made up for the tests
     */
    private static final String SUBJECT = "CN=phantombot-it.test";
    /**
     * The keystore password, made up for the tests
     */
    private static final String STORE_PASSWORD = "madeUpStore123";
    private static final String ALIAS = "phantombot";

    @TempDir
    static Path certificates;

    /**
     * Makes a self-signed certificate in a JKS with {@code keytool}, as a bot owner would
     *
     * @throws IOException if {@code keytool} can not be run or fails
     * @throws InterruptedException if interrupted
     */
    @BeforeAll
    static void makeCertificate() throws IOException, InterruptedException {
        Path java = Paths.get(ProcessHandle.current().info().command().orElseThrow());
        String keytool = java.resolveSibling(java.getFileName().toString().replace("java", "keytool")).toString();
        Process process = new ProcessBuilder(keytool, "-genkeypair", "-alias", ALIAS, "-keyalg", "RSA", "-keysize", "2048",
                "-dname", SUBJECT, "-validity", "30", "-storetype", "JKS", "-keystore", certificates.resolve("user.jks").toString(),
                "-storepass", STORE_PASSWORD, "-keypass", STORE_PASSWORD)
                .redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), "keytool: " + output);
    }

    /**
     * {@code httpsFileName} names a JKS and {@code httpsPassword} opens it
     *
     * @throws IOException if the bot does not start
     * @throws InterruptedException if interrupted
     */
    @Test
    void servesAJks() throws IOException, InterruptedException {
        try (ThrowawayBot bot = ThrowawayBot.prepare(Map.of("usehttps", "true", "httpsFileName", "./config/user.jks",
                "httpsPassword", STORE_PASSWORD))) {
            Files.copy(certificates.resolve("user.jks"), bot.folder().resolve("config").resolve("user.jks"));
            bot.start();
            assertEquals(SUBJECT, served(bot));
            assertEquals(0, bot.stop(), "Exit status");
        }
    }

    /**
     * {@code httpsFileName} names a PEM certificate and {@code httpsKeyFileName} its PKCS#8 key, with no password
     *
     * @throws IOException if the bot does not start
     * @throws InterruptedException if interrupted
     * @throws GeneralSecurityException if the keystore can not be read
     */
    @Test
    void servesAPemPair() throws IOException, InterruptedException, GeneralSecurityException {
        KeyStore store = KeyStore.getInstance("JKS");
        try (InputStream in = Files.newInputStream(certificates.resolve("user.jks"))) {
            store.load(in, STORE_PASSWORD.toCharArray());
        }
        Certificate certificate = store.getCertificate(ALIAS);
        Key key = store.getKey(ALIAS, STORE_PASSWORD.toCharArray());

        try (ThrowawayBot bot = ThrowawayBot.prepare(Map.of("usehttps", "true", "httpsFileName", "./config/user.crt",
                "httpsKeyFileName", "./config/user.key"))) {
            Path config = bot.folder().resolve("config");
            Files.writeString(config.resolve("user.crt"), pem("CERTIFICATE", certificate.getEncoded()), StandardCharsets.US_ASCII);
            Files.writeString(config.resolve("user.key"), pem("PRIVATE KEY", key.getEncoded()), StandardCharsets.US_ASCII);
            bot.start();
            assertEquals(SUBJECT, served(bot));
            assertEquals(0, bot.stop(), "Exit status");
        }
    }

    /**
     * Returns the subject of the certificate the bot serves
     */
    private static String served(ThrowawayBot bot) throws IOException, InterruptedException {
        HttpResponse<Void> response = bot.client().send(HttpRequest.newBuilder(bot.uri("/presence")).timeout(Duration.ofSeconds(5)).build(),
                HttpResponse.BodyHandlers.discarding());
        assertEquals(200, response.statusCode(), "Status");
        X509Certificate served = (X509Certificate) response.sslSession().orElseThrow().getPeerCertificates()[0];
        return served.getSubjectX500Principal().getName();
    }

    private static String pem(String type, byte[] der) {
        return "-----BEGIN " + type + "-----\n" + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der)
                + "\n-----END " + type + "-----\n";
    }
}
