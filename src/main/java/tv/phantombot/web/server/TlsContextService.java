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

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.InvalidKeyException;
import java.security.Key;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.NoSuchProviderException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SignatureException;
import java.security.UnrecoverableKeyException;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.TrustManagerFactory;

import org.springframework.stereotype.Component;

import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import tv.phantombot.scheduling.ExecutorService;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.util.PathValidator;

/**
 * Loads the web server's certificate, from {@code httpsFileName} or the automatic self-signed one, reloads it when its file changes, and
 * renews the self-signed one before it expires
 *
 * @author gmt2001
 * @author mcawful
 */
@Component
public final class TlsContextService {

    private volatile SslContext sslCtx;
    private boolean autoSSL = false;
    private Instant nextAutoSslCheck = Instant.now();
    private Instant lastSslModified = Instant.MIN;
    private Instant lastSslKeyModified = Instant.MIN;
    private static final String AUTOSSLKEYALIAS = "phantombot";
    private static final String AUTOSSLFILE = "./config/selfkey.jks";
    private static final String AUTOSSLPASSWORD = "pbselfsign";
    private boolean regeneratingFailedAutoSsl = false;

    private final BotIdentity botIdentity;
    private WebServerSettings settings;

    /**
     * Constructor
     *
     * @param botIdentity the {@link BotIdentity}, for the self-signed certificate's name
     */
    TlsContextService(BotIdentity botIdentity) {
        this.botIdentity = botIdentity;
    }

    /**
     * Loads the certificate, generating the self-signed one if {@code httpsFileName} is blank and it does not exist yet, and starts watching
     * the files
     *
     * @param settings the web server settings the bot started with
     * @throws IOException if a file can not be read or written
     * @throws NoSuchAlgorithmException if the key store's algorithm is missing
     * @throws CertificateException if the certificate can not be loaded
     * @throws KeyStoreException if the key store can not be read
     * @throws UnrecoverableKeyException if the key can not be read with the password
     */
    void start(WebServerSettings settings) throws IOException, NoSuchAlgorithmException, CertificateException, KeyStoreException, UnrecoverableKeyException {
        this.settings = settings;
        if (settings.httpsFileName().isBlank()) {
            this.autoSSL = true;
            if (!Files.exists(PathValidator.getRealPath(AUTOSSLFILE))) {
                tv.phantombot.console.debug.println("No Auto-SSL File. Generating...");
                this.generateAutoSsl(this.botIdentity.getBotName());
            }
        }

        this.reloadSslContext();

        this.setupSslWatcher();
    }

    /**
     * Indicates if the server uses the automatic self-signed certificate
     *
     * @return {@code true} if it does
     */
    public boolean isAutoSsl() {
        return this.autoSSL;
    }

    /**
     * Indicates if a certificate is loaded
     *
     * @return {@code true} if TLS connections are accepted
     */
    boolean isEnabled() {
        return this.sslCtx != null;
    }

    void generateAutoSsl() {
        this.generateAutoSsl(this.botIdentity.getBotName());
    }

    void generateAutoSsl(boolean forceNew) {
        this.generateAutoSsl(this.botIdentity.getBotName(), forceNew);
    }

    void generateAutoSsl(String botName) {
        this.generateAutoSsl(botName, false);
    }

    private void setupSslWatcher() {
        ExecutorService.scheduleAtFixedRate(() -> {
            String sslFile = this.settings.httpsFileName();
            String sslKeyFile = this.settings.httpsKeyFileName();

            if (sslFile.isBlank()) {
                sslFile = AUTOSSLFILE;
            }

            try {
                Instant lastModified;
                boolean reload = false;
                if (Files.exists(PathValidator.getRealPath(sslFile))) {
                    lastModified = Files.getLastModifiedTime(PathValidator.getRealPath(sslFile)).toInstant();
                    if (lastModified.isAfter(this.lastSslModified)) {
                        if (this.lastSslModified != Instant.MIN) {
                            reload = true;
                        }

                        this.lastSslModified = lastModified;
                    }
                }

                if (!sslKeyFile.isBlank() && Files.exists(PathValidator.getRealPath(sslKeyFile))) {
                    lastModified = Files.getLastModifiedTime(PathValidator.getRealPath(sslKeyFile)).toInstant();
                    if (lastModified.isAfter(this.lastSslKeyModified)) {
                        if (this.lastSslKeyModified != Instant.MIN) {
                            reload = true;
                        }

                        this.lastSslKeyModified = lastModified;
                    }
                }

                if (reload) {
                    try {
                        this.reloadSslContext();
                    } catch (NoSuchAlgorithmException | CertificateException | KeyStoreException | UnrecoverableKeyException ex) {
                        tv.phantombot.console.err.printStackTrace(ex);
                    }
                }
            } catch (IOException ex) {
                tv.phantombot.console.err.printStackTrace(ex);
            }
        }, 1, 30, TimeUnit.SECONDS);
    }

    /**
     * Manages generation of the AutoSsl certificate
     *
     * @param botName The bot name to use in the certificates DN
     * @param forceNew If true, forces a brand new key pair to be generated
     */
    void generateAutoSsl(String botName, boolean forceNew) {
        if (!this.autoSSL) {
            return;
        }

        String sslFile = AUTOSSLFILE;
        String sslNewFile = AUTOSSLFILE + ".new";
        String sslPass = AUTOSSLPASSWORD;

        try {
            KeyStore ks = KeyStore.getInstance("JKS");
            ks.load(null, sslPass.toCharArray());
            KeyPair kp = null;

            try {
                if (Files.exists(PathValidator.getRealPath(sslFile))) {
                    try ( InputStream inputStream = Files.newInputStream(PathValidator.getRealPath(sslFile))) {
                        ks.load(inputStream, sslPass.toCharArray());
                    }
                }

                if (!forceNew) {
                    Key key = ks.getKey(AUTOSSLKEYALIAS, sslPass.toCharArray());
                    if (key instanceof PrivateKey pk) {
                        // Get certificate of public key
                        Certificate cert = ks.getCertificate(AUTOSSLKEYALIAS);

                        // Get public key
                        PublicKey publicKey = cert.getPublicKey();

                        // Return a key pair
                        kp = new KeyPair(publicKey, pk);
                    }
                }
            } catch (IOException | CertificateException | KeyStoreException | NoSuchAlgorithmException | UnrecoverableKeyException ex) {
            }

            try {
                if (kp == null) {
                    kp = SelfSignedX509CertificateGenerator.generateKeyPair(SelfSignedX509CertificateGenerator.RECOMMENDED_KEY_SIZE);
                }

                String dn = SelfSignedX509CertificateGenerator.generateDistinguishedName("PhantomBot." + botName);

                X509Certificate cert = SelfSignedX509CertificateGenerator.generateCertificate(dn, kp,
                        SelfSignedX509CertificateGenerator.RECOMMENDED_VALIDITY_DAYS, SelfSignedX509CertificateGenerator.RECOMMENDED_SIG_ALGO);

                ks.setKeyEntry(AUTOSSLKEYALIAS, kp.getPrivate(), sslPass.toCharArray(), new Certificate[]{cert});

                Files.deleteIfExists(PathValidator.getRealPath(sslNewFile));

                try ( OutputStream outputStream = Files.newOutputStream(PathValidator.getRealPath(sslNewFile))) {
                    ks.store(outputStream, sslPass.toCharArray());
                }

                Files.deleteIfExists(PathValidator.getRealPath(sslFile));
                Files.move(PathValidator.getRealPath(sslNewFile), PathValidator.getRealPath(sslFile), StandardCopyOption.REPLACE_EXISTING);

                this.reloadSslContext();

                this.nextAutoSslCheck = Instant.now().plus(1, ChronoUnit.DAYS);
            } catch (IOException | InvalidKeyException | NoSuchProviderException | SignatureException | CertificateException | UnrecoverableKeyException
                    | KeyStoreException | NoSuchAlgorithmException ex) {
                tv.phantombot.console.err.printStackTrace(ex);
            }
        } catch (IOException | KeyStoreException | NoSuchAlgorithmException | CertificateException ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }

    private void reloadSslContext() throws IOException, NoSuchAlgorithmException, CertificateException, KeyStoreException, UnrecoverableKeyException {
        String sslFile = this.settings.httpsFileName();
        String sslKeyFile = this.settings.httpsKeyFileName();

        if (sslFile.isBlank()) {
            if (Files.exists(PathValidator.getRealPath(AUTOSSLFILE))) {
                tv.phantombot.console.debug.println("Using Auto-SSL");
                try {
                    this.reloadSslContextJKS();
                    this.regeneratingFailedAutoSsl = false;
                } catch (IOException | NoSuchAlgorithmException | CertificateException | KeyStoreException | UnrecoverableKeyException ex) {
                    if (!this.regeneratingFailedAutoSsl) {
                        tv.phantombot.console.debug.println("Replacing corrupt Auto-SSL");
                        this.regeneratingFailedAutoSsl = true;
                        this.generateAutoSsl(true);
                    } else {
                        throw ex;
                    }
                }
            }
        } else if (sslFile.toLowerCase().endsWith(".jks") || sslKeyFile.isBlank()) {
            tv.phantombot.console.debug.println("Using JKS");
            this.reloadSslContextJKS();
        } else {
            tv.phantombot.console.debug.println("Using X.509");
            this.reloadSslContextX509();
        }
    }

    /**
     * Reloads the SslContext using a JKS
     *
     * @throws IOException if a file can not be read or written
     * @throws NoSuchAlgorithmException if the key store's algorithm is missing
     * @throws CertificateException if the certificate can not be loaded
     * @throws KeyStoreException if the key store can not be read
     * @throws UnrecoverableKeyException if the key can not be read with the password
     */
    private void reloadSslContextJKS() throws IOException, NoSuchAlgorithmException, CertificateException, KeyStoreException, UnrecoverableKeyException {
        String sslFile = this.settings.httpsFileName();
        String sslPass = this.settings.httpsPassword();

        if (sslFile.isBlank()) {
            sslFile = AUTOSSLFILE;
            sslPass = AUTOSSLPASSWORD;
        }

        tv.phantombot.console.debug.println("Opening JKS at " + sslFile);

        KeyStore ks = KeyStore.getInstance("JKS");
        try ( InputStream inputStream = Files.newInputStream(PathValidator.getRealPath(sslFile))) {
            ks.load(inputStream, sslPass.toCharArray());

            KeyManagerFactory kmf = KeyManagerFactory.getInstance("SunX509");
            kmf.init(ks, sslPass.toCharArray());

            TrustManagerFactory tmf = TrustManagerFactory.getInstance("SunX509");
            tmf.init(ks);

            tv.phantombot.console.debug.println("Building context with KMF/TMF");
            this.sslCtx = SslContextBuilder.forServer(kmf).trustManager(tmf).build();
        }
    }

    /**
     * Reloads the SslContext using an X509 Certificate
     *
     * @throws IOException if a file can not be read or written
     * @throws NoSuchAlgorithmException if the key store's algorithm is missing
     * @throws CertificateException if the certificate can not be loaded
     * @throws KeyStoreException if the key store can not be read
     * @throws UnrecoverableKeyException if the key can not be read with the password
     */
    private void reloadSslContextX509() throws IOException, NoSuchAlgorithmException, CertificateException, KeyStoreException, UnrecoverableKeyException {
        String sslFile = this.settings.httpsFileName();
        String sslKeyFile = this.settings.httpsKeyFileName();
        String sslPass = this.settings.httpsPassword();
        tv.phantombot.console.debug.println("Opening chain PEM at " + sslFile);
        try ( InputStream inputStreamX = Files.newInputStream(PathValidator.getRealPath(sslFile))) {
            tv.phantombot.console.debug.println("Opening key PEM at " + sslKeyFile);
            try ( InputStream inputStreamK = Files.newInputStream(PathValidator.getRealPath(sslKeyFile))) {
                tv.phantombot.console.debug.println("Building context with streams");
                this.sslCtx = SslContextBuilder.forServer(inputStreamX, inputStreamK, sslPass.isBlank() ? null : sslPass).build();
            }
        }
    }

    /**
     * Checks if the AutoSsl certificate requires renewal, and triggers it
     */
    private void renewAutoSsl() {
        String sslFile = AUTOSSLFILE;
        String sslPass = AUTOSSLPASSWORD;

        try {
            if (!Files.exists(PathValidator.getRealPath(sslFile))) {
                tv.phantombot.console.debug.println("Auto-SSL JKS missing, generating a new one...");
                this.generateAutoSsl();
            } else {
                KeyStore ks = KeyStore.getInstance("JKS");
                boolean shouldGenerate = false;
                try ( InputStream inputStream = Files.newInputStream(PathValidator.getRealPath(sslFile))) {
                    ks.load(inputStream, sslPass.toCharArray());
                    Key key = ks.getKey(AUTOSSLKEYALIAS, sslPass.toCharArray());
                    if (key instanceof PrivateKey) {
                        // Get certificate of public key
                        X509Certificate cert = (X509Certificate) ks.getCertificate(AUTOSSLKEYALIAS);
                        this.nextAutoSslCheck = Instant.now().plus(1, ChronoUnit.DAYS);

                        if (Instant.now().plus(29, ChronoUnit.DAYS).isAfter(cert.getNotAfter().toInstant())) {
                            tv.phantombot.console.debug.println("Auto-SSL JKS expiration approaching, renewing...");
                            shouldGenerate = true;
                        }
                    }
                }

                if (shouldGenerate) {
                    this.generateAutoSsl();
                }
            }
        } catch (UnrecoverableKeyException | KeyStoreException | NoSuchAlgorithmException | CertificateException | IOException ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }

    /**
     * Triggers an AutoSsl renewal check, if enabled, and returns the current SslContext
     *
     * @return the current SslContext
     */
    SslContext getSslContext() {
        if (this.autoSSL && Instant.now().isAfter(this.nextAutoSslCheck)) {
            this.renewAutoSsl();
        }

        return this.sslCtx;
    }
}
