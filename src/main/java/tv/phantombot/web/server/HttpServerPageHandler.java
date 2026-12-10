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

import io.netty.handler.codec.DateFormatter;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpStatusClass;
import io.netty.handler.codec.http.QueryStringDecoder;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.channels.AsynchronousFileChannel;
import java.nio.channels.ClosedChannelException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ZeroCopyHttpOutputMessage;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebHandler;
import org.springframework.web.util.DisconnectedClientHelper;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.netty.http.server.HttpServerRequest;
import tv.phantombot.util.PathValidator;

/**
 * Processes HTTP requests and passes them to the appropriate registered final handler
 * <p>
 * Also provides the helpers the handlers use to send responses
 *
 * @author gmt2001
 */
public class HttpServerPageHandler implements WebHandler {

    /**
     * The exchange attribute holding the {@link tv.phantombot.web.panel.user.PanelUser} who signed in, if a panel user signed in
     */
    public static final String ATTR_AUTH_USER = "authUser";
    /**
     * The exchange attribute holding the result of {@link #handlerKey(ServerWebExchange)}; an empty string if no handler was found
     */
    private static final String ATTR_HANDLER_KEY = "pbHandlerKey";
    /**
     * How long browsers may cache a static file, in seconds
     */
    static final int HTTP_CACHE_SECONDS = 3600;
    /**
     * The largest request body that is accepted (64 KiB)
     */
    static final int MAX_BODY_SIZE = 65536;
    /**
     * The size of the buffers a file range, or a file that is compressed, is read with
     */
    private static final int FILE_BUFFER_SIZE = 8192;

    /**
     * The registered handlers
     */
    private final WebHandlerRegistry registry;
    /**
     * Runs the WebSocket connections
     */
    private final WebSocketFront webSocketFront;

    /**
     * Constructor
     *
     * @param registry The registered handlers
     * @param webSocketFront Runs the WebSocket connections
     */
    HttpServerPageHandler(WebHandlerRegistry registry, WebSocketFront webSocketFront) {
        this.registry = registry;
        this.webSocketFront = webSocketFront;
    }

    /**
     * Handles incoming HTTP requests and passes them to the appropriate {@link HttpRequestHandler}
     * <p>
     * WebSocket paths go to {@link WebSocketFront#handle(ServerWebExchange)}. If a handler is not available for the requested path,
     * then {@code 404 NOT FOUND} is sent back to the client. A body over 64 KiB gets {@code 413 REQUEST ENTITY TOO LARGE}, and an exception from the
     * handler {@code 500 INTERNAL SERVER ERROR}; these are sent as a {@link PbHttpException}. A {@code GET} or {@code HEAD} request with no
     * {@code Content-Length} above {@code 0} and no {@code Transfer-Encoding} is given an empty body without reading it
     * <p>
     * The handler is called after Spring Security allowed the request: on the web server's I/O thread if its route marks the request as
     * answered without blocking ({@link WebHandlerRegistry#isNonBlocking(String, ServerWebExchange)}), on the current thread if the
     * request is already on a worker thread, and otherwise on {@link Schedulers#boundedElastic()}
     *
     * @param exchange The exchange
     * @return Completes when the response has been sent
     */
    @Override
    public Mono<Void> handle(ServerWebExchange exchange) {
        String rawUri = rawUri(exchange);

        if (isWebSocketPath(rawUri)) {
            return this.webSocketFront.handle(exchange);
        }

        String method = exchange.getRequest().getMethod().name();
        String path;

        try {
            path = decodedPath(exchange);
        } catch (IllegalArgumentException ex) {
            return Mono.error(new PbHttpException(HttpResponseStatus.BAD_REQUEST));
        }

        String key = handlerKey(exchange, this.registry);
        HttpRequestHandler h = this.registry.getHttpHandler(key);

        if (h == null) {
            return Mono.error(new PbHttpException(HttpResponseStatus.NOT_FOUND));
        }

        boolean nonBlocking = this.registry.isNonBlocking(key, exchange);

        return readBody(exchange)
                .flatMap(body -> Mono.defer(() -> {
                            Mono<Mono<Void>> call = Mono.fromCallable(() -> h.handleRequest(exchange, body));
                            // A request still on the I/O thread is handed to a worker, unless its handler never blocks
                            return nonBlocking || !Schedulers.isInNonBlockingThread() ? call : call.subscribeOn(Schedulers.boundedElastic());
                        })
                        .flatMap(response -> response)
                        .onErrorResume(ex -> {
                            if (ex instanceof PbHttpException) {
                                return Mono.error(ex);
                            }

                            if (exchange.getResponse().isCommitted() || ex instanceof ClosedChannelException
                                    || DisconnectedClientHelper.isClientDisconnectedException(ex)) {
                                // The client left during the response, or already has part of it, so there is nothing to answer
                                tv.phantombot.console.debug.println("Response ended early " + method + ": " + path + " >> " + ex.toString());
                                return Mono.empty();
                            }

                            tv.phantombot.console.err.println("500 " + method + ": " + path + " >> " + ex.toString());
                            tv.phantombot.console.err.printStackTrace(ex);
                            return Mono.error(new PbHttpException(HttpResponseStatus.INTERNAL_SERVER_ERROR));
                        }))
                .onErrorMap(DataBufferLimitException.class, ex -> new PbHttpException(HttpResponseStatus.REQUEST_ENTITY_TOO_LARGE));
    }

    /**
     * Reads the body of a request, up to 64 KiB
     * <p>
     * A {@code GET} or {@code HEAD} request with no {@code Content-Length} above {@code 0} and no {@code Transfer-Encoding} has no body, so
     * it is not read. Reading it would complete on the I/O thread, even after the sign-in check moved the request to a worker thread
     *
     * @param exchange The exchange
     * @return The body; an empty array if there is none. Fails with {@link DataBufferLimitException} if the body is over 64 KiB
     */
    private static Mono<byte[]> readBody(ServerWebExchange exchange) {
        HttpMethod method = exchange.getRequest().getMethod();
        HttpHeaders headers = exchange.getRequest().getHeaders();

        if ((method.equals(HttpMethod.GET) || method.equals(HttpMethod.HEAD)) && headers.getContentLength() <= 0
                && !headers.containsHeader(HttpHeaders.TRANSFER_ENCODING)) {
            return Mono.just(new byte[0]);
        }

        return DataBufferUtils.join(exchange.getRequest().getBody(), MAX_BODY_SIZE)
                .map(HttpServerPageHandler::toBytes)
                .defaultIfEmpty(new byte[0]);
    }

    /**
     * Copies the content of a {@link DataBuffer} to an array, then releases the buffer
     *
     * @param buffer The buffer
     * @return The content
     */
    private static byte[] toBytes(DataBuffer buffer) {
        try {
            byte[] bytes = new byte[buffer.readableByteCount()];
            buffer.read(bytes);
            return bytes;
        } finally {
            DataBufferUtils.release(buffer);
        }
    }

    /**
     * Determines the registered path of the best {@link HttpRequestHandler} for a request, once per request
     * <p>
     * The first call works it out with {@link WebHandlerRegistry#resolveHttpPath(String)} and keeps it on the exchange; later calls return the
     * kept value. Spring Security and the dispatcher both use this, so a handler registered while a request is passing through can not change
     * which handler the security check and the dispatcher pick
     *
     * @param exchange The exchange
     * @param registry The registered handlers
     * @return The registered path, or {@code null} if none was found
     * @throws IllegalArgumentException If the path can not be decoded
     */
    public static String handlerKey(ServerWebExchange exchange, WebHandlerRegistry registry) {
        String key = exchange.getAttribute(ATTR_HANDLER_KEY);

        if (key == null) {
            key = Objects.requireNonNullElse(registry.resolveHttpPath(decodedPath(exchange)), "");
            exchange.getAttributes().put(ATTR_HANDLER_KEY, key);
        }

        return key.isEmpty() ? null : key;
    }

    /**
     * Gets the URI of a request exactly as the client sent it: the raw path, plus {@code ?} and the raw query if there is one
     *
     * @param exchange The exchange
     * @return The raw URI
     */
    public static String rawUri(ServerWebExchange exchange) {
        try {
            Object nativeRequest = ServerHttpRequestDecorator.getNativeRequest(exchange.getRequest());
            if (nativeRequest instanceof HttpServerRequest request) {
                return request.uri();
            }
        } catch (IllegalArgumentException | IllegalStateException ex) {
            tv.phantombot.console.debug.printStackTrace(ex);
        }

        URI uri = exchange.getRequest().getURI();
        return uri.getRawPath() + (uri.getRawQuery() != null ? "?" + uri.getRawQuery() : "");
    }

    /**
     * Gets the percent-decoded path of a request, without the query
     *
     * @param exchange The exchange
     * @return The decoded path
     * @throws IllegalArgumentException If the path has a malformed escape
     */
    public static String decodedPath(ServerWebExchange exchange) {
        return new QueryStringDecoder(rawUri(exchange)).path();
    }

    /**
     * Gets the decoded query parameters of a request
     *
     * @param exchange The exchange
     * @return A map of parameter names to their values
     * @throws IllegalArgumentException If the query has a malformed escape
     */
    public static Map<String, List<String>> queryParameters(ServerWebExchange exchange) {
        return new QueryStringDecoder(rawUri(exchange)).parameters();
    }

    /**
     * Indicates if a raw URI is a WebSocket path: it starts with {@code /ws}, followed by the end, a {@code /} or a {@code ?}
     *
     * @param rawUri The raw URI, see {@link #rawUri(ServerWebExchange)}
     * @return {@code true} if the URI is a WebSocket path
     */
    public static boolean isWebSocketPath(String rawUri) {
        return rawUri.startsWith("/ws") && (rawUri.length() == 3 || rawUri.charAt(3) == '/' || rawUri.charAt(3) == '?');
    }

    /**
     * Detects the content MIME type based on the filename or manually provided type extension
     *
     * NOTE: This method ignores everything before the last {@code .} in the filename
     *
     * @param fileNameOrType The filename or type extension to check
     * @return The valid MIME type, or {@code text/plain} if not recognized
     */
    public static String detectContentType(String fileNameOrType) {
        String ext = (fileNameOrType.lastIndexOf('.') == -1 ? fileNameOrType : fileNameOrType.substring(fileNameOrType.lastIndexOf('.') + 1));

        switch (ext) {
            case "aac":
                return "audio/aac";
            case "coffee":
                return "application/vnd.coffeescript";
            case "css":
            case "less":
            case "scss":
                return "text/css; charset=UTF-8";
            case "eot":
                return "application/vnd.ms-fontobject";
            case "form-data":
                return "multipart/form-data";
            case "gif":
                return "image/gif";
            case "htm":
            case "html":
                return "text/html; charset=UTF-8";
            case "ico":
                return "image/x-icon";
            case "jpg":
            case "jpeg":
                return "image/jpeg";
            case "js":
            case "javascript":
                return "application/javascript; charset=UTF-8";
            case "json":
            case "map":
                return "application/json";
            case "md":
                return "text/markdown";
            case "mp3":
                return "audio/mpeg";
            case "mp4":
                return "video/mp4";
            case "oga":
            case "ogg":
                return "audio/ogg";
            case "ogv":
                return "video/ogg";
            case "otf":
                return "font/otf";
            case "pdf":
                return "application/pdf";
            case "png":
                return "image/png";
            case "svg":
                return "image/svg+xml";
            case "ttf":
                return "font/ttf";
            case "webm":
                return "video/webm";
            case "woff":
                return "font/woff";
            case "woff2":
                return "font/woff2";
            case "x-www-form-urlencoded":
                return "application/x-www-form-urlencoded";
            case "xml":
                return "text/xml; charset=UTF-8";
            case "zip":
                return "application/zip";
            default:
                return "text/plain";
        }

    }

    /**
     * Sends a status code only
     *
     * If the value of {@code status} is in the {@code CLIENT ERROR 4xx}, {@code SERVER ERROR 5xx}, or an unknown class, then the standard name of the
     * status code is sent as an HTML page
     *
     * @param exchange The exchange
     * @param status The {@link HttpResponseStatus} to return
     * @return Completes when the response has been sent
     */
    public static Mono<Void> sendHttpResponse(ServerWebExchange exchange, HttpResponseStatus status) {
        return sendHttpResponse(exchange, status, (byte[]) null, null, null);
    }

    /**
     * Sends a response as text/plain
     *
     * If the value of {@code status} is in the {@code CLIENT ERROR 4xx}, {@code SERVER ERROR 5xx}, or an unknown class, then the standard name of the
     * status code is prepended to the content, along with 2 line breaks, and the MIME type is set to {@code text/html}
     *
     * @param exchange The exchange
     * @param status The {@link HttpResponseStatus} to return
     * @param content The content to send
     * @return Completes when the response has been sent
     */
    public static Mono<Void> sendHttpResponse(ServerWebExchange exchange, HttpResponseStatus status, String content) {
        return sendHttpResponse(exchange, status, content.getBytes(StandardCharsets.UTF_8), null, null);
    }

    /**
     * Sends a response as text/plain
     *
     * If the value of {@code status} is in the {@code CLIENT ERROR 4xx}, {@code SERVER ERROR 5xx}, or an unknown class, then the standard name of the
     * status code is prepended to the content, along with 2 line breaks, and the MIME type is set to {@code text/html}
     *
     * @param exchange The exchange
     * @param status The {@link HttpResponseStatus} to return
     * @param content The content to send
     * @return Completes when the response has been sent
     */
    public static Mono<Void> sendHttpResponse(ServerWebExchange exchange, HttpResponseStatus status, byte[] content) {
        return sendHttpResponse(exchange, status, content, null, null);
    }

    /**
     * Sends a response
     *
     * If the value of {@code status} is in the {@code CLIENT ERROR 4xx}, {@code SERVER ERROR 5xx}, or an unknown class, then the standard name of the
     * status code is prepended to the content, along with 2 line breaks, and the MIME type is set to {@code text/html}, unless
     * {@code fileNameOrType} ends with {@code json} or {@code xml}
     *
     * @param exchange The exchange
     * @param status The {@link HttpResponseStatus} to return
     * @param content The content to send
     * @param fileNameOrType The filename or type extension for MIME type detection
     * @return Completes when the response has been sent
     */
    public static Mono<Void> sendHttpResponse(ServerWebExchange exchange, HttpResponseStatus status, String content, String fileNameOrType) {
        return sendHttpResponse(exchange, status, content.getBytes(StandardCharsets.UTF_8), fileNameOrType, null);
    }

    /**
     * Sends a response
     *
     * If the value of {@code status} is in the {@code CLIENT ERROR 4xx}, {@code SERVER ERROR 5xx}, or an unknown class, then the standard name of the
     * status code is prepended to the content, along with 2 line breaks, and the MIME type is set to {@code text/html}, unless
     * {@code fileNameOrType} ends with {@code json} or {@code xml}
     *
     * @param exchange The exchange
     * @param status The {@link HttpResponseStatus} to return
     * @param content The content to send
     * @param fileNameOrType The filename or type extension for MIME type detection
     * @return Completes when the response has been sent
     */
    public static Mono<Void> sendHttpResponse(ServerWebExchange exchange, HttpResponseStatus status, byte[] content, String fileNameOrType) {
        return sendHttpResponse(exchange, status, content, fileNameOrType, null);
    }

    /**
     * Sends a response
     *
     * This method sets the {@code Content-Type} and {@code Content-Length} headers, and {@code Cache-Control: no-store} and
     * {@code Cache-Control: max-age=0}, then the extra headers. A {@code HEAD} request gets the headers only
     *
     * If the value of {@code status} is in the {@code CLIENT ERROR 4xx}, {@code SERVER ERROR 5xx}, or an unknown class, then the standard name of the
     * status code is prepended to the content, along with 2 line breaks if there is content, and the MIME type is set to {@code text/html}, unless
     * {@code fileNameOrType} ends with {@code json} or {@code xml}
     *
     * @param exchange The exchange
     * @param status The {@link HttpResponseStatus} to return
     * @param content The content to send; {@code null} for none
     * @param fileNameOrType The filename or type extension for MIME type detection; {@code null} for text/plain
     * @param extraHeaders Headers to set after the standard ones, replacing any of the same name; {@code null} for none
     * @return Completes when the response has been sent
     */
    public static Mono<Void> sendHttpResponse(ServerWebExchange exchange, HttpResponseStatus status, byte[] content, String fileNameOrType,
            HttpHeaders extraHeaders) {
        boolean isError = status.codeClass() == HttpStatusClass.CLIENT_ERROR || status.codeClass() == HttpStatusClass.SERVER_ERROR || status.codeClass() == HttpStatusClass.UNKNOWN;

        if (content == null) {
            content = new byte[0];
        }

        if (fileNameOrType == null) {
            fileNameOrType = "";
        }

        byte[] body;
        String contentType;

        if (isError && !fileNameOrType.endsWith("json") && !fileNameOrType.endsWith("xml")) {
            byte[] prefix = (status.toString() + (content.length > 0 ? "<br /><br />" : "")).getBytes(StandardCharsets.UTF_8);
            body = Arrays.copyOf(prefix, prefix.length + content.length);
            System.arraycopy(content, 0, body, prefix.length, content.length);
            contentType = detectContentType("html");
        } else {
            body = content;
            contentType = detectContentType(fileNameOrType);
        }

        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatusCode.valueOf(status.code()));
        HttpHeaders headers = response.getHeaders();
        headers.set(HttpHeaders.CONTENT_TYPE, contentType);
        headers.setContentLength(body.length);
        headers.set(HttpHeaders.CACHE_CONTROL, "no-store");
        headers.add(HttpHeaders.CACHE_CONTROL, "max-age=0");

        if (extraHeaders != null) {
            headers.putAll(extraHeaders);
        }

        return writeBody(exchange, body);
    }

    /**
     * Sends a redirect, with an empty text/plain body and the {@code no-store} headers of
     * {@link #sendHttpResponse(ServerWebExchange, HttpResponseStatus, byte[], String, HttpHeaders)}
     *
     * @param exchange The exchange
     * @param status The {@link HttpResponseStatus} to return, such as {@code 303 SEE OTHER}
     * @param location The value of the {@code Location} header
     * @param extraHeaders Headers to set after the standard ones, replacing any of the same name; {@code null} for none
     * @return Completes when the response has been sent
     */
    public static Mono<Void> sendRedirect(ServerWebExchange exchange, HttpResponseStatus status, String location, HttpHeaders extraHeaders) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.LOCATION, location);

        if (extraHeaders != null) {
            headers.putAll(extraHeaders);
        }

        return sendHttpResponse(exchange, status, (byte[]) null, null, headers);
    }

    /**
     * Writes the body of a response whose headers are set; a {@code HEAD} request gets no body
     *
     * @param exchange The exchange
     * @param body The body
     * @return Completes when the response has been sent
     */
    private static Mono<Void> writeBody(ServerWebExchange exchange, byte[] body) {
        ServerHttpResponse response = exchange.getResponse();

        if (isHead(exchange) || body.length == 0) {
            return response.setComplete();
        }

        return response.writeWith(Mono.fromSupplier(() -> response.bufferFactory().wrap(body)));
    }

    /**
     * Indicates if a request is a {@code HEAD} request
     *
     * @param exchange The exchange
     * @return {@code true} if the method is {@code HEAD}
     */
    private static boolean isHead(ServerWebExchange exchange) {
        return HttpMethod.HEAD.equals(exchange.getRequest().getMethod());
    }

    /**
     * Indicates if a client asked for an encoding the server compresses with
     * <p>
     * Matches the values Netty's compressor answers with a compressed body, letter case included: {@code gzip}, {@code deflate}, or
     * any encoding ({@code *}); {@code br} and {@code zstd} need libraries that are not bundled
     *
     * @param acceptEncoding The {@code Accept-Encoding} header; {@code null} if missing
     * @return {@code true} if the response may be compressed
     */
    static boolean acceptsCompression(String acceptEncoding) {
        return acceptEncoding != null && (acceptEncoding.contains("gzip") || acceptEncoding.contains("deflate") || acceptEncoding.contains("*"));
    }
    /**
     * Sends a static file, supporting range requests, conditional requests, zero-copy transfers, and optional compression.
     *
     * @param exchange The exchange
     * @param path The {@link Path} of the file to be served
     * @return Completes when the response has been sent
     * @throws IOException if the file cannot be opened or read
     */
    public static Mono<Void> sendFile(ServerWebExchange exchange, Path path) throws IOException {
        return sendFile(exchange, path, null);
    }

    /**
     * Sends a static file, supporting range requests, conditional requests, zero-copy transfers, and optional compression.
     * <p>
     * Binary files and ranges are sent with {@code Content-Encoding: identity}, so they are not compressed. A text file is compressed
     * when the client asked for it ({@link #acceptsCompression(String)}). Ranges and compressed files are read in 8 KiB pieces; every
     * other file is sent zero-copy (with {@code sendfile} when the connection is not TLS)
     *
     * @param exchange The exchange
     * @param path The {@link Path} of the file to be served
     * @param extraHeaders Extra headers to include in the response; {@code null} for none
     * @return Completes when the response has been sent
     * @throws IOException if the file cannot be opened or read
     */
    public static Mono<Void> sendFile(ServerWebExchange exchange, Path path, HttpHeaders extraHeaders) throws IOException {
        ServerHttpResponse response = exchange.getResponse();
        HttpHeaders headers = response.getHeaders();
        File file = path.toFile();
        long fileLength = file.length();
        long[] range = parseRangeRequest(exchange.getRequest().getHeaders().getFirst(HttpHeaders.RANGE), fileLength);
        boolean isRange = range != null;
        long rangeStart = isRange ? range[0] : 0;
        long rangeEnd = isRange ? range[1] : fileLength - 1;

        if (isRange && (rangeStart < 0 || rangeEnd < rangeStart || rangeEnd >= fileLength)) {
            response.setStatusCode(HttpStatusCode.valueOf(HttpResponseStatus.REQUESTED_RANGE_NOT_SATISFIABLE.code()));
            headers.set(HttpHeaders.CONTENT_RANGE, "bytes */" + fileLength);
            headers.setContentLength(0);
            return response.setComplete();
        }

        response.setStatusCode(HttpStatusCode.valueOf(isRange ? HttpResponseStatus.PARTIAL_CONTENT.code() : HttpResponseStatus.OK.code()));

        //Content header
        String contentType = detectContentType(path.getFileName().toString());
        headers.set(HttpHeaders.CONTENT_TYPE, contentType);
        headers.set(HttpHeaders.ACCEPT_RANGES, "bytes");
        headers.set(HttpHeaders.VARY, "Accept-Encoding");

        if (extraHeaders != null) {
            headers.putAll(extraHeaders);
        }

        //Cache matches send HTTP 304
        long lastModified = file.lastModified();
        if (checkIfClientCacheMatches(exchange, "\"" + fileLength + "-" + lastModified + "\"", lastModified)) {
            return sendNotModified(response);
        }

        // Compute content length and Content-Range if needed
        long contentLen = isRange ? (rangeEnd - rangeStart + 1) : fileLength;
        headers.setContentLength(contentLen);
        if (isRange) {
            headers.set(HttpHeaders.CONTENT_RANGE, "bytes " + rangeStart + "-" + rangeEnd + "/" + fileLength);
        }

        boolean isTextLike = contentType.startsWith("text/")
                || contentType.contains("application/json")
                || contentType.startsWith("application/javascript")
                || contentType.equals("image/svg+xml")
                || contentType.equals("application/x-www-form-urlencoded");

        // For non-text (e.g., video/audio/images) and range request, explicitly disable compression
        if (!isTextLike || isRange) {
            headers.set(HttpHeaders.CONTENT_ENCODING, "identity");
        }

        // Response to HEAD, or an empty file, without content
        if (isHead(exchange) || contentLen == 0) {
            return response.setComplete();
        }

        // A compressed file is read here in larger pieces; Reactor Netty would send it in 1 KiB chunks, each compressed on its own
        boolean compressed = !headers.containsHeader(HttpHeaders.CONTENT_ENCODING)
                && acceptsCompression(exchange.getRequest().getHeaders().getFirst(HttpHeaders.ACCEPT_ENCODING));
        if (!isRange && !compressed && response instanceof ZeroCopyHttpOutputMessage zeroCopyResponse) {
            return zeroCopyResponse.writeWith(path, 0, fileLength);
        }

        return response.writeWith(DataBufferUtils.takeUntilByteCount(DataBufferUtils.readAsynchronousFileChannel(
                () -> AsynchronousFileChannel.open(path, StandardOpenOption.READ), rangeStart, response.bufferFactory(), FILE_BUFFER_SIZE), contentLen));
    }

    /**
     * Sends in-memory content using the same conditional caching headers as {@link #sendFile},
     * with a caller-supplied strong {@code ETag} instead of file size / last-modified, and
     * {@code no-cache} so the client revalidates on every request.
     * <p>
     * A matching {@code If-None-Match} gets {@code 304 NOT MODIFIED}
     *
     * @param exchange The exchange
     * @param content Response body bytes
     * @param fileNameOrType Filename or extension for MIME type detection
     * @param eTag Strong ETag value (quoted), used for {@code ETag} / {@code If-None-Match}
     * @return Completes when the response has been sent
     */
    public static Mono<Void> sendCachedBytes(ServerWebExchange exchange, byte[] content, String fileNameOrType, String eTag) {
        ServerHttpResponse response = exchange.getResponse();
        HttpHeaders headers = response.getHeaders();
        response.setStatusCode(HttpStatusCode.valueOf(HttpResponseStatus.OK.code()));
        headers.set(HttpHeaders.CONTENT_TYPE, detectContentType(fileNameOrType));

        boolean notModified = checkIfClientCacheMatches(exchange, eTag, 0L);
        // In-memory content can change without a file the client can see changing, so always revalidate
        headers.set(HttpHeaders.CACHE_CONTROL, "private, no-cache, no-transform");
        headers.remove(HttpHeaders.EXPIRES);

        if (notModified) {
            return sendNotModified(response);
        }

        headers.setContentLength(content.length);
        return writeBody(exchange, content);
    }

    /**
     * Sends {@code 304 NOT MODIFIED} with no body
     *
     * @param response The response, with its headers set
     * @return Completes when the response has been sent
     */
    private static Mono<Void> sendNotModified(ServerHttpResponse response) {
        response.setStatusCode(HttpStatusCode.valueOf(HttpResponseStatus.NOT_MODIFIED.code()));
        response.getHeaders().setContentLength(0);
        return response.setComplete();
    }

    /**
     * Parses the {@code Range} header of a request
     * <p>
     * A part that is not a number is ignored, leaving the start at {@code 0} or the end at the last byte. The caller must check that the range is
     * satisfiable
     *
     * @param rangeHeader The value of the {@code Range} header; {@code null} if there is none
     * @param fileLength The total length of the file being requested
     * @return {@code null} if the header is missing or does not begin with {@code bytes=}; otherwise a {@code long[]} where index 0 is the start byte
     * and index 1 the end byte of the range
     */
    private static long[] parseRangeRequest(String rangeHeader, long fileLength) {
        if (rangeHeader == null || !rangeHeader.startsWith("bytes=")) {
            return null;
        }

        long rangeStart = 0;
        long rangeEnd = fileLength - 1;
        String spec = rangeHeader.substring("bytes=".length()).trim();
        int dash = spec.indexOf('-');
        if (dash >= 0) {
            String startPart = spec.substring(0, dash).trim();
            String endPart = spec.substring(dash + 1).trim();

            try {
                if (!startPart.isEmpty()) {
                    rangeStart = Long.parseLong(startPart);
                }
                if (!endPart.isEmpty()) {
                    rangeEnd = Long.parseLong(endPart);
                }
                if (startPart.isEmpty() && !endPart.isEmpty()) {
                    // suffix range: bytes=-500  -> last 500 bytes
                    long suffix = Long.parseLong(endPart);
                    if (suffix > fileLength) {
                        suffix = fileLength;
                    }
                    rangeStart = fileLength - suffix;
                    rangeEnd = fileLength - 1;
                }
            } catch (NumberFormatException ignore) {
                // Ignore malformed range parts
            }
        }

        return new long[]{rangeStart, rangeEnd};
    }

    /**
     * Sets the caching headers on a response and checks whether the client's cached version is still valid
     * <p>
     * Sets {@code Date}, {@code Expires}, {@code ETag}, {@code Last-Modified} (if {@code lastModified} is above 0) and
     * {@code Cache-Control: private, max-age=3600, no-transform}. The ETag is to be considered strong
     *
     * @param exchange The exchange
     * @param eTag strong ETag for the representation (quoted)
     * @param lastModified {@code Last-Modified} source; {@code 0} skips {@code If-Modified-Since}
     * @return {@code true} if the client has an up-to-date cache, {@code false} otherwise
     */
    private static boolean checkIfClientCacheMatches(ServerWebExchange exchange, String eTag, long lastModified) {
        HttpHeaders requestHeaders = exchange.getRequest().getHeaders();
        HttpHeaders headers = exchange.getResponse().getHeaders();
        String ifNoneMatch = requestHeaders.getFirst(HttpHeaders.IF_NONE_MATCH);
        String ifModifiedSince = requestHeaders.getFirst(HttpHeaders.IF_MODIFIED_SINCE);

        // Add cache headers
        Calendar time = new GregorianCalendar();
        headers.set(HttpHeaders.DATE, DateFormatter.format(time.getTime()));
        time.add(Calendar.SECOND, HTTP_CACHE_SECONDS);
        headers.set(HttpHeaders.EXPIRES, DateFormatter.format(time.getTime()));
        headers.set(HttpHeaders.ETAG, eTag);
        if (lastModified > 0L) {
            headers.set(HttpHeaders.LAST_MODIFIED, DateFormatter.format(new Date(lastModified)));
        }
        headers.set(HttpHeaders.CACHE_CONTROL, "private, max-age=" + HTTP_CACHE_SECONDS + ", no-transform");

        if (ifNoneMatchHeaderMatches(ifNoneMatch, eTag)) {
            return true;
        } else if (lastModified > 0L && ifModifiedSince != null) {
            Date ifModSinceDate = DateFormatter.parseHttpDate(ifModifiedSince);
            if (ifModSinceDate != null) {
                long ifModSinceTime = ifModSinceDate.getTime();
                if (ifModSinceTime >= (lastModified / 1000) * 1000) {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * Checks an {@code If-None-Match} header against the current ETag
     *
     * @param ifNoneMatch raw {@code If-None-Match} header
     * @param eTag current strong ETag (quoted)
     * @return {@code true} if the header is {@code *} or lists the ETag
     */
    private static boolean ifNoneMatchHeaderMatches(String ifNoneMatch, String eTag) {
        if (ifNoneMatch == null || ifNoneMatch.isEmpty()) {
            return false;
        }
        String trimmed = ifNoneMatch.trim();
        if ("*".equals(trimmed)) {
            return true;
        }
        for (String token : trimmed.split(",")) {
            if (normalizeEtagToken(token).equals(normalizeEtagToken(eTag))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Normalizes an ETag or {@code If-None-Match} token for comparison (weak prefix, optional quotes).
     *
     * @param tag The token
     * @return The token without the weak prefix and quotes
     */
    private static String normalizeEtagToken(String tag) {
        if (tag == null) {
            return "";
        }
        String t = tag.trim();
        if (t.startsWith("W/")) {
            t = t.substring(2).trim();
        }
        if (t.length() >= 2 && t.charAt(0) == '"' && t.charAt(t.length() - 1) == '"') {
            t = t.substring(1, t.length() - 1);
        }
        return t;
    }

    /**
     * Sends a text/plain list of the names in the directory pointed to by {@code p}, one per line
     *
     * @param exchange The exchange
     * @param p The {@link Path} to the directory to list
     * @return Completes when the response has been sent
     */
    public static Mono<Void> listDirectory(ServerWebExchange exchange, Path p) {
        try (Stream<Path> files = Files.list(p)) {
            List<String> listing = files.map(f -> f.getFileName().toString()).toList();

            return sendHttpResponse(exchange, HttpResponseStatus.OK, String.join("\n", listing).getBytes(StandardCharsets.UTF_8), "plain");
        } catch (IOException ex) {
            return Mono.error(new PbHttpException(HttpResponseStatus.INTERNAL_SERVER_ERROR, ex));
        }
    }

    /**
     * Checks if the file or directory pointed to by {@code p} exists, is not hidden, is not a symlink, and is readable
     * <p>
     * Use as: {@code Mono<Void> r = checkFilePermissions(...); if (r != null) return r;}
     *
     * @param exchange The exchange
     * @param p The {@link Path} to the file or directory to check
     * @param directoryAllowed Indicates if directories are allowed. If set to {@code false}, will cause a {@code 403 FORBIDDEN} if {@code p} is a
     * directory
     * @return {@code null} if the checks passed; otherwise a {@link PbHttpException} for {@code 404 NOT FOUND} or {@code 403 FORBIDDEN}
     */
    public static Mono<Void> checkFilePermissions(ServerWebExchange exchange, Path p, boolean directoryAllowed) {
        if (!Files.exists(p)) {
            return Mono.error(new PbHttpException(HttpResponseStatus.NOT_FOUND));
        } else if (!PathValidator.isValidPathWebAuth(p.toString()) || (Files.isDirectory(p) && !directoryAllowed)) {
            return Mono.error(new PbHttpException(HttpResponseStatus.FORBIDDEN));
        }

        return null;
    }

    /**
     * Parses out cookies and converts them to a Map
     * <p>
     * Each {@code Cookie} header is split on {@code "; "}, then each cookie on its first {@code =}, with no decoding. A later cookie replaces an
     * earlier one of the same name; a cookie with no {@code =} maps to {@code null}
     *
     * @param headers The request headers
     * @return A Map of cookies
     */
    public static Map<String, String> parseCookies(HttpHeaders headers) {
        Map<String, String> cookies = new HashMap<>();
        List<String> hcookies = headers.get(HttpHeaders.COOKIE);

        if (hcookies != null) {
            hcookies.forEach(hcookie -> Arrays.asList(hcookie.split("; ")).forEach(scookie -> {
                String[] cookie = scookie.split("=", 2);
                cookies.put(cookie[0], cookie.length == 2 ? cookie[1] : null);
            }));
        }

        return cookies;
    }

    /**
     * Parses out post data and converts it to a Map
     * <p>
     * The body is split on {@code &}, then each pair on its first {@code =}; values are URL-decoded, keys are not. A pair with no {@code =} maps to
     * {@code null}
     *
     * @param body The request body
     * @return A Map of post data
     */
    public static Map<String, String> parsePost(byte[] body) {
        Map<String, String> post = new HashMap<>();

        Stream.of(new String(body, Charset.defaultCharset()).split("&")).forEach(ppost -> {
            String[] spost = ppost.split("=", 2);
            post.put(spost[0], spost.length == 2 ? URLDecoder.decode(spost[1], Charset.defaultCharset()) : null);
        });

        return post;
    }

}
