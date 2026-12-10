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
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.UnrecoverableKeyException;
import java.security.cert.CertificateException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import io.netty.channel.ChannelOption;
import io.netty.channel.ChannelPipeline;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaderValues;
import io.netty.handler.ssl.SslContext;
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
import tv.phantombot.web.WebSettings;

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
     * The server's event loops, used only by this server (not the global ones of Reactor Netty, which the HTTP client uses); made
     * by {@link #start()}
     */
    private LoopResources loopResources;
    /**
     * The server's listener
     */
    private DisposableServer server;
    /**
     * The secondary listener, used for port 80 when the primary listener is port 443
     */
    private DisposableServer server2;

    private boolean sslEnabled = false;

    private final WebSettings webSettings;
    private final TlsContextService tls;
    private final WebHandlerRegistry registry;
    private final WsSessionRegistry sessions;
    private final WebSocketFront webSocketFront;
    private final ObjectProvider<WebFilterChainProxy> securityFilterProvider;

    /**
     * Constructor
     *
     * @param webSettings the web server's settings
     * @param tls loads the certificate
     * @param registry the registered handlers
     * @param sessions the open WebSocket connections
     * @param webSocketFront runs the WebSocket connections
     * @param securityFilterProvider provides Spring Security's filter, when the server is started
     */
    private HTTPWSServer(WebSettings webSettings, TlsContextService tls, WebHandlerRegistry registry, WsSessionRegistry sessions,
            WebSocketFront webSocketFront, ObjectProvider<WebFilterChainProxy> securityFilterProvider) {
        this.securityFilterProvider = securityFilterProvider;
        this.webSettings = webSettings;
        this.tls = tls;
        this.registry = registry;
        this.sessions = sessions;
        this.webSocketFront = webSocketFront;
    }

    /**
     * Loads the certificate, if HTTPS is on, and binds the port of the settings the bot started with. Called once, after
     * {@link #checkPortAvailable(WebServerSettings)}; a failure is printed and leaves the server closed
     */
    public void start() {
        WebServerSettings settings = this.webSettings.startup();
        this.loopResources = LoopResources.create("pbhttpws", LoopResources.DEFAULT_IO_WORKER_COUNT, false);

        try {
            if (settings.useHttps()) {
                this.tls.start(settings);
                this.sslEnabled = true;
            }

            HttpServer httpServer = this.createHttpServer();

            this.server = httpServer.bindAddress(() -> bindAddress(settings.bindIp(), settings.port())).bindNow();

            if (settings.port() == 443) {
                try {
                    this.server2 = httpServer.bindAddress(() -> bindAddress(settings.bindIp(), 80)).bindNow();
                } catch (RuntimeException ex2) {
                    this.server2 = null;
                    tv.phantombot.console.out.println("Unable to bind port 80, going with only 443...");
                    tv.phantombot.console.err.printStackTrace(ex2);
                }
            }
        } catch (IOException | NoSuchAlgorithmException | CertificateException | KeyStoreException | UnrecoverableKeyException | RuntimeException ex) {
            tv.phantombot.console.err.printStackTrace(ex);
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
     * Requests go through the HTTP to HTTPS redirect (only when TLS is on), then Spring Security, then {@link HttpServerPageHandler}.
     * A response is compressed when the client asked for it ({@link HttpServerPageHandler#acceptsCompression(String)}) and the
     * response is not marked {@code Content-Encoding: identity}
     *
     * @return The server
     */
    private HttpServer createHttpServer() {
        List<WebFilter> filters = new ArrayList<>();
        if (this.isTlsEnabled()) {
            filters.add(new HttpSslRedirectHandler());
        }
        filters.add(this.securityFilterProvider.getObject());

        HttpHandler httpHandler = WebHttpHandlerBuilder.webHandler(new HttpServerPageHandler(this.registry, this.webSocketFront)).filters(f -> f.addAll(filters))
                .exceptionHandler(new PbErrorWebExceptionHandler()).build();

        return HttpServer.create()
                .runOn(this.loopResources)
                .childOption(ChannelOption.TCP_NODELAY, true)
                // Only when the client asked for it: while the compression handler is on a connection, files are not sent with sendfile
                .compress((request, response) -> HttpServerPageHandler.acceptsCompression(request.requestHeaders().get(HttpHeaderNames.ACCEPT_ENCODING))
                        && !HttpHeaderValues.IDENTITY.toString().equalsIgnoreCase(response.responseHeaders().get(HttpHeaderNames.CONTENT_ENCODING)))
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
        SslContext sslContext = this.tls.getSslContext();
        if (sslContext != null) {
            pipeline.addFirst(new CatchSslExceptionHandler(this.tls));
            pipeline.addFirst("sslhandler", new HttpOptionalSslHandler(sslContext));
        }

        if (this.webSettings.httpWsServerDebug() && pipeline.get(NettyPipeline.HttpCodec) != null) {
            pipeline.addAfter(NettyPipeline.HttpCodec, "requestlogger", new RequestLogger());
        }
    }

    /**
     * Checks if the server's port is free, and prints why the bot exits if it is not
     * <p>
     * Called before the server is started, so the bot does not exit while its own server holds the port
     *
     * @param settings the web server settings the bot started with
     * @return {@code true} if the port is free
     */
    public static boolean checkPortAvailable(WebServerSettings settings) {
        int port = settings.port();

        if (checkPortAvailable(settings.bindIp(), port)) {
            return true;
        }

        tv.phantombot.console.err.println();
        tv.phantombot.console.err.println();
        tv.phantombot.console.err.println("Port is already in use: " + port);
        tv.phantombot.console.err.println("Ensure that another copy of PhantomBot is not running.");
        tv.phantombot.console.err.println("If another copy is not running, try to change baseport in ./config/botlogin.txt");
        tv.phantombot.console.err.println("PhantomBot will now exit.");
        tv.phantombot.console.err.println();
        tv.phantombot.console.err.println();
        return false;
    }

    private static boolean checkPortAvailable(String bindIp, int port) {
        try ( ServerSocket serverSocket = bindIp.isEmpty() ? new ServerSocket(port) : new ServerSocket(port, 1, java.net.InetAddress.getByName(bindIp))) {
            serverSocket.setReuseAddress(true);
            tv.phantombot.console.debug.println("Port available " + port);
            return true;
        } catch (IOException ex) {
            tv.phantombot.console.debug.println("Port not available " + port);
            tv.phantombot.console.debug.printStackTrace(ex);
            return false;
        }
    }

    /**
     * Indicates if the server reports HTTPS as on: TLS is on, or {@code proxybypasshttps} is set
     *
     * @return {@code true} if it does
     */
    public boolean isSsl() {
        return this.sslEnabled || this.webSettings.proxyBypassHttps();
    }

    /**
     * Indicates if the server accepts TLS connections, that is, if it has an {@link SslContext}
     * <p>
     * Plain HTTP connections are still accepted on the same port, see {@link #isSecureConnection(ServerHttpRequest)}
     *
     * @return {@code true} if TLS is on
     */
    public boolean isTlsEnabled() {
        return this.tls.isEnabled();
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
        return this.tls.isAutoSsl();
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
        this.sessions.closeAll();
        closeListener(this.server);
        closeListener(this.server2);
        if (this.loopResources != null) {
            this.loopResources.disposeLater(Duration.ofSeconds(3), Duration.ofSeconds(5)).subscribe();
        }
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
                tv.phantombot.console.debug.printStackTrace(ex);
            }
        }
    }
}
