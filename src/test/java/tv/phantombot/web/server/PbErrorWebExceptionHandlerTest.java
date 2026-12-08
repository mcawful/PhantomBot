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
import static org.junit.jupiter.api.Assertions.assertNull;

import io.netty.handler.codec.http.HttpResponseStatus;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.handler.ExceptionHandlingWebHandler;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/**
 * Checks that {@link PbErrorWebExceptionHandler} answers with the server's error page, passes other exceptions on, and that the
 * dispatcher turns an exception from a handler into {@code 500 Internal Server Error}
 *
 * @author mcawful
 */
class PbErrorWebExceptionHandlerTest {

    /**
     * Builds a GET request
     *
     * @param path the path
     * @return the exchange
     */
    private static MockServerWebExchange get(String path) {
        return MockServerWebExchange.from(MockServerHttpRequest.get(path));
    }

    /**
     * Checks that the answer is the error page
     *
     * @param exchange the exchange
     * @param status the status
     * @param body the text of the page
     */
    private static void assertErrorPage(MockServerWebExchange exchange, int status, String body) {
        assertEquals(status, exchange.getResponse().getStatusCode().value());
        HttpHeaders headers = exchange.getResponse().getHeaders();
        assertEquals("text/html; charset=UTF-8", headers.getFirst(HttpHeaders.CONTENT_TYPE));
        assertEquals(List.of("no-store", "max-age=0"), headers.get(HttpHeaders.CACHE_CONTROL));
        assertEquals(body.length(), headers.getContentLength());
        assertEquals(body, exchange.getResponse().getBodyAsString().block());
    }

    /**
     * A {@link PbHttpException} is answered with the error page of its status
     */
    @Test
    void answersWithTheErrorPage() {
        MockServerWebExchange exchange = get("/x");
        StepVerifier.create(new PbErrorWebExceptionHandler().handle(exchange, new PbHttpException(HttpResponseStatus.NOT_FOUND))).verifyComplete();
        assertErrorPage(exchange, 404, "404 Not Found");
    }

    /**
     * The detail of a {@link PbHttpException} is shown after the status
     */
    @Test
    void answersWithTheDetail() {
        MockServerWebExchange exchange = get("/x");
        StepVerifier.create(new PbErrorWebExceptionHandler().handle(exchange, new PbHttpException(HttpResponseStatus.FORBIDDEN, "HTTPS Required")))
                .verifyComplete();
        assertErrorPage(exchange, 403, "403 Forbidden<br /><br />HTTPS Required");
    }

    /**
     * Other exceptions are passed on to the next handler
     */
    @Test
    void passesOtherExceptionsOn() {
        MockServerWebExchange exchange = get("/x");
        IllegalStateException ex = new IllegalStateException("made up");
        StepVerifier.create(new PbErrorWebExceptionHandler().handle(exchange, ex)).verifyErrorMatches(e -> e == ex);
        assertNull(exchange.getResponse().getStatusCode());
    }

    /**
     * Nothing is sent once the answer has started
     */
    @Test
    void sendsNothingOnceTheAnswerHasStarted() {
        MockServerWebExchange exchange = get("/x");
        exchange.getResponse().setComplete().block();
        StepVerifier.create(new PbErrorWebExceptionHandler().handle(exchange, new PbHttpException(HttpResponseStatus.NOT_FOUND))).verifyComplete();
        assertFalse(exchange.getResponse().getHeaders().containsHeader(HttpHeaders.CONTENT_TYPE));
    }

    /**
     * An exception thrown by a handler is answered with a 500 error page
     */
    @Test
    void handlerExceptionIsAServerError() {
        String path = "/pberrorhandlertest";
        WebHandlerRegistry registry = new WebHandlerRegistry();
        registry.registerHttpHandler(path, new HttpRequestHandler() {
            @Override
            public HttpRequestHandler register() {
                return this;
            }

            @Override
            public Mono<Void> handleRequest(org.springframework.web.server.ServerWebExchange exchange, byte[] body) {
                throw new IllegalStateException("made up");
            }
        });
        MockServerWebExchange exchange = get(path);
        new ExceptionHandlingWebHandler(new HttpServerPageHandler(registry, new WebSocketFront(registry, new WsSessionRegistry(), null)), List.of(new PbErrorWebExceptionHandler())).handle(exchange).block();
        assertErrorPage(exchange, 500, "500 Internal Server Error");
    }

    /**
     * A path no handler covers is answered with a 404 error page
     */
    @Test
    void missingHandlerIsNotFound() {
        MockServerWebExchange exchange = get("/pberrorhandlertest-none");
        WebHandlerRegistry registry = new WebHandlerRegistry();
        new ExceptionHandlingWebHandler(new HttpServerPageHandler(registry, new WebSocketFront(registry, new WsSessionRegistry(), null)),
                List.of(new PbErrorWebExceptionHandler())).handle(exchange).block();
        assertErrorPage(exchange, 404, "404 Not Found");
    }
}
