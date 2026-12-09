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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.reactive.HttpHandler;
import org.springframework.http.server.reactive.ReactorHttpHandlerAdapter;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.adapter.WebHttpHandlerBuilder;

import io.netty.handler.codec.http.HttpResponseStatus;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;
import reactor.netty.resources.LoopResources;

/**
 * Checks which thread {@link HttpServerPageHandler} calls a handler on, on a real Reactor Netty server set up like {@link HTTPWSServer}'s
 *
 * @author mcawful
 */
class WebThreadsTest {

    /**
     * The prefix of the server's I/O threads
     */
    private static final String IO_PREFIX = "webthreadstest";
    /**
     * The name of the worker thread the filter moves {@code /afterworker} to; not a {@code boundedElastic} thread, so a second hand-off
     * would show as a different thread
     */
    private static final String WORKER = "webthreadstest-worker";

    private static LoopResources loopResources;
    private static ExecutorService workerExecutor;
    private static DisposableServer server;
    private static HttpClient client;
    /**
     * The thread each handler last ran on, by path
     */
    private static final Map<String, String> handlerThreads = new ConcurrentHashMap<>();
    /**
     * Whether Reactor counted the thread each handler last ran on as non-blocking, by path
     */
    private static final Map<String, Boolean> handlerNonBlocking = new ConcurrentHashMap<>();

    @BeforeAll
    static void startServer() {
        WebHandlerRegistry registry = new WebHandlerRegistry();
        registry.registerHttpHandler("/fast", SignInChain.OPEN, record("/fast"), exchange -> true);
        registry.registerHttpHandler("/slow", SignInChain.OPEN, record("/slow"));
        registry.registerHttpHandler("/mixed", SignInChain.OPEN, record("/mixed"),
                exchange -> exchange.getRequest().getQueryParams().containsKey("fast"));
        registry.registerHttpHandler("/afterworker", SignInChain.OPEN, record("/afterworker"));
        registry.registerHttpHandler("/echo", SignInChain.OPEN, (exchange, body) -> HttpServerPageHandler.sendHttpResponse(exchange,
                HttpResponseStatus.OK, Integer.toString(body.length)));
        registry.registerHttpHandler("/fastfail", SignInChain.OPEN, (exchange, body) -> {
            throw new IllegalStateException("test failure");
        }, exchange -> true);

        // Moves the request to a worker thread first, as a sign-in check that reads the database does
        workerExecutor = Executors.newSingleThreadExecutor(r -> new Thread(r, WORKER));
        Scheduler workerScheduler = Schedulers.fromExecutorService(workerExecutor);
        WebFilter worker = (exchange, chain) -> exchange.getRequest().getPath().value().startsWith("/afterworker")
                ? Mono.fromCallable(() -> true).subscribeOn(workerScheduler).flatMap(ok -> chain.filter(exchange))
                : chain.filter(exchange);

        HttpHandler httpHandler = WebHttpHandlerBuilder.webHandler(new HttpServerPageHandler(registry, null)).filter(worker)
                .exceptionHandler(new PbErrorWebExceptionHandler()).build();
        loopResources = LoopResources.create(IO_PREFIX, 1, false);
        server = HttpServer.create().host("127.0.0.1").port(0).runOn(loopResources).handle(new ReactorHttpHandlerAdapter(httpHandler))
                .bindNow();
        client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @AfterAll
    static void stopServer() {
        server.disposeNow();
        loopResources.disposeLater().block(Duration.ofSeconds(10));
        workerExecutor.shutdownNow();
    }

    /**
     * Makes a handler that records the thread it runs on
     *
     * @param path the path the handler is registered for
     * @return the handler
     */
    private static HttpRequestHandler record(String path) {
        return (exchange, body) -> {
            handlerThreads.put(path, Thread.currentThread().getName());
            handlerNonBlocking.put(path, Schedulers.isInNonBlockingThread());
            return HttpServerPageHandler.sendHttpResponse(exchange, HttpResponseStatus.OK, "ok");
        };
    }

    /**
     * Sends a request
     *
     * @param method the method
     * @param path the path and query
     * @param body the body; {@code null} to send none
     * @return the response
     */
    private static HttpResponse<String> send(String method, String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path)).timeout(Duration.ofSeconds(10))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void nonBlockingRouteRunsOnTheIoThread() throws Exception {
        assertEquals(200, send("GET", "/fast", null).statusCode());
        assertTrue(handlerThreads.get("/fast").startsWith(IO_PREFIX), handlerThreads.get("/fast"));
        // The rule that hands a request off relies on Reactor counting the I/O threads as non-blocking
        assertTrue(handlerNonBlocking.get("/fast"));
    }

    @Test
    void defaultRouteRunsOnAWorker() throws Exception {
        assertEquals(200, send("GET", "/slow", null).statusCode());
        assertTrue(handlerThreads.get("/slow").startsWith("boundedElastic-"), handlerThreads.get("/slow"));
        assertEquals(Boolean.FALSE, handlerNonBlocking.get("/slow"));
    }

    @Test
    void postToADefaultRouteRunsOnAWorker() throws Exception {
        assertEquals(200, send("POST", "/slow", "a body").statusCode());
        assertTrue(handlerThreads.get("/slow").startsWith("boundedElastic-"), handlerThreads.get("/slow"));
    }

    @Test
    void routeTestIsAskedForEachRequest() throws Exception {
        assertEquals(200, send("GET", "/mixed?fast", null).statusCode());
        assertTrue(handlerThreads.get("/mixed").startsWith(IO_PREFIX), handlerThreads.get("/mixed"));
        assertEquals(200, send("GET", "/mixed", null).statusCode());
        assertTrue(handlerThreads.get("/mixed").startsWith("boundedElastic-"), handlerThreads.get("/mixed"));
    }

    @Test
    void requestAlreadyOnAWorkerStaysThere() throws Exception {
        assertEquals(200, send("GET", "/afterworker", null).statusCode());
        assertEquals(WORKER, handlerThreads.get("/afterworker"));
    }

    @Test
    void getWithABodyStillReadsIt() throws Exception {
        HttpResponse<String> response = send("GET", "/echo", "x".repeat(1000));
        assertEquals(200, response.statusCode());
        assertEquals("1000", response.body());
        assertEquals("0", send("GET", "/echo", null).body());
    }

    @Test
    void getWithABodyOverTheLimitIsRefused() throws Exception {
        assertEquals(413, send("GET", "/echo", "x".repeat(HttpServerPageHandler.MAX_BODY_SIZE + 1)).statusCode());
    }

    @Test
    void failureInANonBlockingHandlerAnswers500() throws Exception {
        assertEquals(500, send("GET", "/fastfail", null).statusCode());
    }
}
