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
package com.gmt2001.httpwsserver;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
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
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.TrustManagerFactory;

import com.gmt2001.PathValidator;
import com.gmt2001.Console.err;
import com.gmt2001.httpwsserver.x509.SelfSignedX509CertificateGenerator;
import com.gmt2001.util.concurrent.ExecutorService;

import io.netty.channel.ChannelOption;
import io.netty.channel.ChannelPipeline;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaderValues;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.util.IllegalReferenceCountException;
import io.netty.util.ReferenceCounted;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.server.reactive.HttpHandler;
import org.springframework.http.server.reactive.ReactorHttpHandlerAdapter;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.web.server.WebFilterChainProxy;
import org.springframework.stereotype.Component;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.adapter.WebHttpHandlerBuilder;
import reactor.netty.DisposableServer;
import reactor.netty.NettyPipeline;
import reactor.netty.http.server.HttpServer;
import reactor.netty.resources.LoopResources;
import tv.phantombot.CaselessProperties;
import tv.phantombot.PhantomBot;
import tv.phantombot.PhantomBotApplication;

/**
 * Provides a HTTP 1.1 server with WebSocket support
 *
 * @author gmt2001
 */
@Component
public final class HTTPWSServer {

    public static final String HEADER_X_FORWARDED_HOST = "X-Forwarded-Host";
    public static final String HEADER_CF_RAY = "CF-Ray";

    /**
     * Releases a {@link ReferenceCounted} object
     *
     * @param obj The object to release
     */
    public static void releaseObj(ReferenceCounted obj) {
        try {
            if (obj != null && obj.refCnt() > 0) {
                obj.release();
            }
        } catch (IllegalReferenceCountException ex) {
            err.printStackTrace(ex);
        }
    }
    /**
     * The server's event loops, used only by this server (not the global ones of Reactor Netty, which the HTTP client uses)
     */
    private final LoopResources loopResources = LoopResources.create("pbhttpws", LoopResources.DEFAULT_IO_WORKER_COUNT, false);
    /**
     * The server's listener
     */
    private DisposableServer server;
    /**
     * The secondary listener, used for port 80 when the primary listener is port 443
     */
    private DisposableServer server2;

    private boolean sslEnabled = false;
    private boolean autoSSL = false;
    private volatile SslContext sslCtx;
    private Instant nextAutoSslCheck = Instant.now();
    private Instant lastSslModified = Instant.MIN;
    private Instant lastSslKeyModified = Instant.MIN;
    private static final String AUTOSSLKEYALIAS = "phantombot";
    private static final String AUTOSSLFILE = "./config/selfkey.jks";
    private static final String AUTOSSLPASSWORD = "pbselfsign";
    private boolean regeneratingFailedAutoSsl = false;

    /**
     * Gets the server instance
     *
     * @return An initialized {@link HTTPWSServer}
     * @deprecated Inject {@link HTTPWSServer} with Spring instead; this method is kept for scripts and for code outside the application context
     */
    @Deprecated
    public static HTTPWSServer instance() {
        return PhantomBotApplication.getBean(HTTPWSServer.class);
    }

    private final CaselessProperties caselessProperties;
    private final ObjectProvider<PhantomBot> phantomBotProvider;

    /**
     * Constructor
     *
     * @param caselessProperties the {@link CaselessProperties}
     * @param phantomBotProvider provides the {@link PhantomBot}
     */
    private HTTPWSServer(CaselessProperties caselessProperties, ObjectProvider<PhantomBot> phantomBotProvider) {
        this.caselessProperties = caselessProperties;
        this.phantomBotProvider = phantomBotProvider;

        /**
         * @botproperty bindip - The IP address the bots webserver runs on. Default all
         * @botpropertycatsort bindip 200 700 HTTP/WS
         * @botpropertyrestart bindip
         */
        /**
         * @botproperty baseport - The port the bots webserver runs on. Default `25000`
         * @botpropertycatsort baseport 20 700 HTTP/WS
         * @botpropertyrestart baseport
         */
        /**
         * @botproperty usehttps - If `true`, the bots webserver uses HTTPS to secure the connection. Default `true`
         * @botpropertycatsort usehttps 30 700 HTTP/WS
         * @botpropertyrestart usehttps
         */
        /**
         * @botproperty httpsFileName - If httpsKeyFileName is unset/blank, a JKS containing the certificate; else, an X509 Certificate in PEM format
         * @botpropertycatsort httpsFileName 40 700 HTTP/WS
         * @botpropertyrestart httpsFileName
         */
        /**
         * @botproperty httpsKeyFileName - The PKCS#8 private key in PEM format for httpsFileName; if unset/blank, httpsFileName is loaded as a JKS
         * @botpropertycatsort httpsKeyFileName 50 700 HTTP/WS
         * @botpropertyrestart httpsKeyFileName
         */
        /**
         * @botproperty httpsPassword - The password, if any, to _httpsFileName_
         * @botpropertycatsort httpsPassword 60 700 HTTP/WS
         * @botpropertyrestart httpsPassword
         */
        String ipOrHostname = this.caselessProperties.getProperty("bindIP", "");
        int port = this.caselessProperties.getPropertyAsInt("baseport", 25000);
        boolean useHttps = this.caselessProperties.getPropertyAsBoolean("usehttps", true);
        String sslFile = this.caselessProperties.getProperty("httpsFileName", "");
        String botName = this.phantomBotProvider.getObject().getBotName();

        try {
            if (useHttps) {
                if (sslFile.isBlank()) {
                    this.autoSSL = true;
                    if (!Files.exists(PathValidator.getRealPath(AUTOSSLFILE))) {
                        com.gmt2001.Console.debug.println("No Auto-SSL File. Generating...");
                        this.generateAutoSsl(botName);
                    }
                }

                this.reloadSslContext();

                this.setupSslWatcher();

                this.sslEnabled = true;
            } else {
                this.sslCtx = null;
            }

            HttpServer httpServer = this.createHttpServer();

            this.server = httpServer.bindAddress(() -> bindAddress(ipOrHostname, port)).bindNow();

            if (port == 443) {
                try {
                    this.server2 = httpServer.bindAddress(() -> bindAddress(ipOrHostname, 80)).bindNow();
                } catch (RuntimeException ex2) {
                    this.server2 = null;
                    com.gmt2001.Console.out.println("Unable to bind port 80, going with only 443...");
                    com.gmt2001.Console.err.printStackTrace(ex2);
                }
            }
        } catch (IOException | NoSuchAlgorithmException | CertificateException | KeyStoreException | UnrecoverableKeyException | RuntimeException ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
            this.loopResources.disposeLater().subscribe();
        }
    }

    /**
     * Gets the address to bind a listener to
     *
     * @param ipOrHostname The IP address or host name to bind to; blank for all interfaces
     * @param port The port
     * @return The address
     */
    private static InetSocketAddress bindAddress(String ipOrHostname, int port) {
        return ipOrHostname.isBlank() ? new InetSocketAddress(port) : new InetSocketAddress(ipOrHostname, port);
    }

    /**
     * Creates the Reactor Netty server, not yet bound
     * <p>
     * Requests go through the HTTP to HTTPS redirect (only when TLS is on), then Spring Security, then {@link HttpServerPageHandler}
     *
     * @return The server
     */
    private HttpServer createHttpServer() {
        List<WebFilter> filters = new ArrayList<>();
        if (this.isTlsEnabled()) {
            filters.add(new HttpSslRedirectHandler());
        }
        filters.add(PhantomBotApplication.getBean(WebFilterChainProxy.class));

        HttpHandler httpHandler = WebHttpHandlerBuilder.webHandler(new HttpServerPageHandler()).filters(f -> f.addAll(filters)).build();

        return HttpServer.create()
                .runOn(this.loopResources)
                .childOption(ChannelOption.TCP_NODELAY, true)
                .compress((request, response) -> !HttpHeaderValues.IDENTITY.toString().equalsIgnoreCase(response.responseHeaders().get(HttpHeaderNames.CONTENT_ENCODING)))
                .doOnChannelInit((connectionObserver, channel, remoteAddress) -> this.initChannel(channel.pipeline()))
                .handle(new ReactorHttpHandlerAdapter(httpHandler));
    }

    /**
     * Adds the PhantomBot handlers to the pipeline of a new connection
     * <p>
     * Runs after Reactor Netty has added its own handlers. When TLS is on, {@link HttpOptionalSslHandler} goes first, so a TLS connection is
     * decrypted before the HTTP codec and a plain connection is passed on as it is; {@link CatchSslExceptionHandler} goes right after it
     *
     * @param pipeline The pipeline of the new connection
     */
    private void initChannel(ChannelPipeline pipeline) {
        SslContext sslContext = this.getSslContext();
        if (sslContext != null) {
            pipeline.addFirst(new CatchSslExceptionHandler());
            pipeline.addFirst("sslhandler", new HttpOptionalSslHandler(sslContext));
        }

        /**
         * @botproperty httpwsserverdebug - If `true`, requests at the webserver are logged in `./logs/request`. default `false`
         * @botpropertycatsort httpwsserverdebug 1100 900 Debug
         */
        if (this.caselessProperties.getPropertyAsBoolean("httpwsserverdebug", false) && pipeline.get(NettyPipeline.HttpCodec) != null) {
            pipeline.addAfter(NettyPipeline.HttpCodec, "requestlogger", new RequestLogger());
        }
    }

    /**
     * Checks if the port in {@code baseport} is free, and prints why the bot exits if it is not
     * <p>
     * Called before the server is created, so the bot does not exit while Spring is still creating the server
     *
     * @param caselessProperties the {@link CaselessProperties}
     * @return {@code true} if the port is free
     */
    public static boolean checkPortAvailable(CaselessProperties caselessProperties) {
        int port = caselessProperties.getPropertyAsInt("baseport", 25000);

        if (checkPortAvailable(caselessProperties.getProperty("bindIP", ""), port)) {
            return true;
        }

        com.gmt2001.Console.err.println();
        com.gmt2001.Console.err.println();
        com.gmt2001.Console.err.println("Port is already in use: " + port);
        com.gmt2001.Console.err.println("Ensure that another copy of PhantomBot is not running.");
        com.gmt2001.Console.err.println("If another copy is not running, try to change baseport in ./config/botlogin.txt");
        com.gmt2001.Console.err.println("PhantomBot will now exit.");
        com.gmt2001.Console.err.println();
        com.gmt2001.Console.err.println();
        return false;
    }

    private static boolean checkPortAvailable(String bindIp, int port) {
        try ( ServerSocket serverSocket = bindIp.isEmpty() ? new ServerSocket(port) : new ServerSocket(port, 1, java.net.InetAddress.getByName(bindIp))) {
            serverSocket.setReuseAddress(true);
            com.gmt2001.Console.debug.println("Port available " + port);
            return true;
        } catch (IOException ex) {
            com.gmt2001.Console.debug.println("Port not available " + port);
            com.gmt2001.Console.debug.printStackTrace(ex);
            return false;
        }
    }

    public boolean isSsl() {
        /**
         * @botproperty proxybypasshttps - If `true`, the HTTP server reports SSL is enabled, even if `usessl` is `false`. Default `false`
         * @botpropertycatsort proxybypasshttps 80 700 HTTP/WS
         * @botpropertyrestart proxybypasshttps
         */
        return this.sslEnabled || this.caselessProperties.getPropertyAsBoolean("proxybypasshttps", false);
    }

    /**
     * Indicates if the server accepts TLS connections, that is, if it has an {@link SslContext}
     * <p>
     * Plain HTTP connections are still accepted on the same port, see {@link #isSecureConnection(ServerHttpRequest)}
     *
     * @return {@code true} if TLS is on
     */
    public boolean isTlsEnabled() {
        return this.sslCtx != null;
    }

    /**
     * Indicates if a request came in over a TLS connection
     *
     * @param request The request
     * @return {@code true} if the connection uses TLS
     */
    public static boolean isSecureConnection(ServerHttpRequest request) {
        return request.getSslInfo() != null;
    }

    public boolean isAutoSsl() {
        return this.autoSSL;
    }

    void generateAutoSsl() {
        this.generateAutoSsl(this.phantomBotProvider.getObject().getBotName());
    }

    void generateAutoSsl(boolean forceNew) {
        this.generateAutoSsl(this.phantomBotProvider.getObject().getBotName(), forceNew);
    }

    void generateAutoSsl(String botName) {
        this.generateAutoSsl(botName, false);
    }

    private void setupSslWatcher() {
        ExecutorService.scheduleAtFixedRate(() -> {
            String sslFile = this.caselessProperties.getProperty("httpsFileName", "");
            String sslKeyFile = this.caselessProperties.getProperty("httpsKeyFileName", "");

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
                        com.gmt2001.Console.err.printStackTrace(ex);
                    }
                }
            } catch (IOException ex) {
                com.gmt2001.Console.err.printStackTrace(ex);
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
                com.gmt2001.Console.err.printStackTrace(ex);
            }
        } catch (IOException | KeyStoreException | NoSuchAlgorithmException | CertificateException ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
        }
    }

    private void reloadSslContext() throws IOException, NoSuchAlgorithmException, CertificateException, KeyStoreException, UnrecoverableKeyException {
        String sslFile = this.caselessProperties.getProperty("httpsFileName", "");
        String sslKeyFile = this.caselessProperties.getProperty("httpsKeyFileName", "");

        if (sslFile.isBlank()) {
            if (Files.exists(PathValidator.getRealPath(AUTOSSLFILE))) {
                com.gmt2001.Console.debug.println("Using Auto-SSL");
                try {
                    this.reloadSslContextJKS();
                    this.regeneratingFailedAutoSsl = false;
                } catch (IOException | NoSuchAlgorithmException | CertificateException | KeyStoreException | UnrecoverableKeyException ex) {
                    if (!this.regeneratingFailedAutoSsl) {
                        com.gmt2001.Console.debug.println("Replacing corrupt Auto-SSL");
                        this.regeneratingFailedAutoSsl = true;
                        this.generateAutoSsl(true);
                    } else {
                        throw ex;
                    }
                }
            }
        } else if (sslFile.toLowerCase().endsWith(".jks") || sslKeyFile.isBlank()) {
            com.gmt2001.Console.debug.println("Using JKS");
            this.reloadSslContextJKS();
        } else {
            com.gmt2001.Console.debug.println("Using X.509");
            this.reloadSslContextX509();
        }
    }

    /**
     * Reloads the SslContext using a JKS
     *
     * @throws IOException
     * @throws NoSuchAlgorithmException
     * @throws CertificateException
     * @throws KeyStoreException
     * @throws UnrecoverableKeyException
     */
    private void reloadSslContextJKS() throws IOException, NoSuchAlgorithmException, CertificateException, KeyStoreException, UnrecoverableKeyException {
        String sslFile = this.caselessProperties.getProperty("httpsFileName", "");
        String sslPass = this.caselessProperties.getProperty("httpsPassword", "");

        if (sslFile.isBlank()) {
            sslFile = AUTOSSLFILE;
            sslPass = AUTOSSLPASSWORD;
        }

        com.gmt2001.Console.debug.println("Opening JKS at " + sslFile);

        KeyStore ks = KeyStore.getInstance("JKS");
        try ( InputStream inputStream = Files.newInputStream(PathValidator.getRealPath(sslFile))) {
            ks.load(inputStream, sslPass.toCharArray());

            KeyManagerFactory kmf = KeyManagerFactory.getInstance("SunX509");
            kmf.init(ks, sslPass.toCharArray());

            TrustManagerFactory tmf = TrustManagerFactory.getInstance("SunX509");
            tmf.init(ks);

            com.gmt2001.Console.debug.println("Building context with KMF/TMF");
            this.sslCtx = SslContextBuilder.forServer(kmf).trustManager(tmf).build();
        }
    }

    /**
     * Reloads the SslContext using an X509 Certificate
     *
     * @throws IOException
     * @throws NoSuchAlgorithmException
     * @throws CertificateException
     * @throws KeyStoreException
     * @throws UnrecoverableKeyException
     */
    private void reloadSslContextX509() throws IOException, NoSuchAlgorithmException, CertificateException, KeyStoreException, UnrecoverableKeyException {
        String sslFile = this.caselessProperties.getProperty("httpsFileName", "");
        String sslKeyFile = this.caselessProperties.getProperty("httpsKeyFileName", "");
        String sslPass = this.caselessProperties.getProperty("httpsPassword", "");
        com.gmt2001.Console.debug.println("Opening chain PEM at " + sslFile);
        try ( InputStream inputStreamX = Files.newInputStream(PathValidator.getRealPath(sslFile))) {
            com.gmt2001.Console.debug.println("Opening key PEM at " + sslKeyFile);
            try ( InputStream inputStreamK = Files.newInputStream(PathValidator.getRealPath(sslKeyFile))) {
                com.gmt2001.Console.debug.println("Building context with streams");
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
                com.gmt2001.Console.debug.println("Auto-SSL JKS missing, generating a new one...");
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
                            com.gmt2001.Console.debug.println("Auto-SSL JKS expiration approaching, renewing...");
                            shouldGenerate = true;
                        }
                    }
                }

                if (shouldGenerate) {
                    this.generateAutoSsl();
                }
            }
        } catch (UnrecoverableKeyException | KeyStoreException | NoSuchAlgorithmException | CertificateException | IOException ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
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

    /**
     * Checks if a URI path is legal
     *
     * Paths are considered illegal if: - isWs is {@code true} and the path does not start with {@code /ws} - isWs is {@code false} and the path
     * starts with {@code /ws} - The path contains a {@code ..} - The path attempts to access the {@code /config} directory, unless it is
     * {@code /config/audio-hooks}, {@code /config/clips}, {@code /config/emotes} or {@code /config/gif-alerts}
     *
     * @param path The path to check
     * @param isWs Whether this check is for a WebSocket or not
     * @return {@code false} if the path is illegal; {@code true} otherwise
     */
    static boolean validateUriPath(String path, boolean isWs) {
        return (isWs == path.startsWith("/ws"))
                && !path.contains("..")
                && !(path.startsWith("/config")
                && !path.startsWith("/config/audio-hooks")
                && !path.startsWith("/config/clips")
                && !path.startsWith("/config/emotes")
                && !path.startsWith("/config/gif-alerts"));
    }

    /**
     * Shuts down the server, with a grace period for ongoing requests to finish
     */
    public void close() {
        WebSocketFrameHandler.closeAllWsSessions();
        closeListener(this.server);
        closeListener(this.server2);
        this.loopResources.disposeLater(Duration.ofSeconds(3), Duration.ofSeconds(5)).subscribe();
    }

    /**
     * Closes a listener, waiting up to 5 seconds
     *
     * @param listener The listener; {@code null} does nothing
     */
    private static void closeListener(DisposableServer listener) {
        if (listener != null) {
            try {
                listener.disposeNow(Duration.ofSeconds(5));
            } catch (IllegalStateException ex) {
                com.gmt2001.Console.debug.printStackTrace(ex);
            }
        }
    }
}
