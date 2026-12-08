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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ServerWebExchange;

import tv.phantombot.web.security.WsAuthenticationHandler;

import reactor.core.publisher.Mono;

/**
 * Checks the path rules of {@link WebHandlerRegistry}
 *
 * @author mcawful
 */
class WebHandlerRegistryTest {

    private static HttpRequestHandler http() {
        return new HttpRequestHandler() {
            @Override
            public HttpRequestHandler register() {
                return this;
            }

            @Override
            public Mono<Void> handleRequest(ServerWebExchange exchange, byte[] body) {
                return Mono.empty();
            }
        };
    }

    private static WsFrameHandler ws() {
        return new WsFrameHandler() {
            @Override
            public WsFrameHandler register() {
                return this;
            }

            @Override
            public WsAuthenticationHandler getAuthHandler() {
                return null;
            }

            @Override
            public void handleFrame(WsSession session, String text) {
            }
        };
    }

    /**
     * An HTTP request goes to the longest registered path it starts with; a path no handler covers, or with {@code ..} even after one more
     * decode, goes nowhere
     */
    @Test
    void picksTheLongestHttpPath() {
        WebHandlerRegistry registry = new WebHandlerRegistry();
        HttpRequestHandler root = http();
        HttpRequestHandler panel = http();
        HttpRequestHandler login = http();
        registry.registerHttpHandler("/", root);
        registry.registerHttpHandler("/panel", panel);
        registry.registerHttpHandler("/panel/login", login);

        assertEquals("/", registry.resolveHttpPath("/index.html"));
        assertEquals("/panel", registry.resolveHttpPath("/panel/index.html"));
        assertEquals("/panel", registry.resolveHttpPath("/panelx"));
        assertEquals("/panel/login", registry.resolveHttpPath("/panel/login/index.html"));
        assertSame(login, registry.getHttpHandler(registry.resolveHttpPath("/panel/login/")));
        assertNull(registry.resolveHttpPath("/panel/../config/botlogin.txt"));
        assertNull(registry.resolveHttpPath("/panel/%2e%2e/config/botlogin.txt"));
        assertNull(registry.resolveHttpPath("/panel/%zz"));
        assertNull(registry.resolveHttpPath(null));
        assertNull(registry.getHttpHandler(null));

        registry.deregisterHttpHandler("/panel/login");
        assertEquals("/panel", registry.resolveHttpPath("/panel/login/index.html"));
        registry.deregisterHttpHandler("/");
        assertNull(registry.resolveHttpPath("/index.html"));
    }

    /**
     * Each path keeps the sign-in chain it was registered with; a path registered without one, such as an addon's, and a path no handler
     * covers are open, and a path registered again after it was deregistered takes its new chain
     */
    @Test
    void keepsTheChainOfEachPath() {
        WebHandlerRegistry registry = new WebHandlerRegistry();
        registry.registerHttpHandler("/", http());
        registry.registerHttpHandler("/panel", SignInChain.PANEL, http());
        registry.registerHttpHandler("/panel/login", http());
        registry.registerHttpHandler("/panel/addon", http());
        registry.registerHttpHandler("/setup", SignInChain.SETUP, http());

        assertEquals(SignInChain.PANEL, registry.getHttpChain(registry.resolveHttpPath("/panel/index.html")));
        assertEquals(SignInChain.PANEL, registry.getHttpChain(registry.resolveHttpPath("/panelx")));
        assertEquals(SignInChain.OPEN, registry.getHttpChain(registry.resolveHttpPath("/panel/login/index.html")));
        assertEquals(SignInChain.OPEN, registry.getHttpChain(registry.resolveHttpPath("/panel/addon/x")));
        assertEquals(SignInChain.SETUP, registry.getHttpChain(registry.resolveHttpPath("/setup/")));
        assertEquals(SignInChain.OPEN, registry.getHttpChain(registry.resolveHttpPath("/index.html")));
        assertEquals(SignInChain.OPEN, registry.getHttpChain(null));
        assertEquals(SignInChain.OPEN, registry.getHttpChain("/nothere"));

        registry.deregisterHttpHandler("/setup");
        assertEquals(SignInChain.OPEN, registry.getHttpChain("/setup"));
        registry.registerHttpHandler("/setup", SignInChain.OAUTH, http());
        assertEquals(SignInChain.OAUTH, registry.getHttpChain("/setup"));
        assertThrows(IllegalArgumentException.class, () -> registry.registerHttpHandler("/setup", SignInChain.API, http()));
        assertEquals(SignInChain.OAUTH, registry.getHttpChain("/setup"));
    }

    /**
     * A websocket goes to the longest registered path its raw URI starts with, including the query; a URI with {@code ..} goes nowhere
     */
    @Test
    void picksTheLongestWsPath() {
        WebHandlerRegistry registry = new WebHandlerRegistry();
        WsFrameHandler panel = ws();
        WsFrameHandler login = ws();
        registry.registerWsHandler("/ws/panel", panel);
        registry.registerWsHandler("/ws/panel/login", login);

        assertEquals("/ws/panel", registry.resolveWsPath("/ws/panel?x=1"));
        assertEquals("/ws/panel/login", registry.resolveWsPath("/ws/panel/login"));
        assertSame(login, registry.getWsHandler(registry.resolveWsPath("/ws/panel/login")));
        assertEquals("", registry.resolveWsPath("/ws/nothing"));
        assertEquals("", registry.resolveWsPath("/ws/panel/../alertspolls"));
        assertEquals("/ws/panel", registry.resolveWsPath("/ws/panel/%2e%2e/x"));
        assertNull(registry.getWsHandler(""));
    }

    /**
     * A path can only be registered once, must match its kind, and must stay out of the config folder except the folders the pages use
     */
    @Test
    void refusesDuplicateAndIllegalPaths() {
        WebHandlerRegistry registry = new WebHandlerRegistry();
        HttpRequestHandler first = http();
        registry.registerHttpHandler("/addon", first);

        assertThrows(IllegalArgumentException.class, () -> registry.registerHttpHandler("/addon", http()));
        assertSame(first, registry.getHttpHandler("/addon"));
        assertThrows(IllegalArgumentException.class, () -> registry.registerHttpHandler("/ws/addon", http()));
        assertThrows(IllegalArgumentException.class, () -> registry.registerHttpHandler("/addon/../x", http()));
        assertThrows(IllegalArgumentException.class, () -> registry.registerHttpHandler("/config", http()));
        registry.registerHttpHandler("/config/audio-hooks", http());

        registry.registerWsHandler("/ws/addon", ws());
        assertThrows(IllegalArgumentException.class, () -> registry.registerWsHandler("/ws/addon", ws()));
        assertThrows(IllegalArgumentException.class, () -> registry.registerWsHandler("/addon", ws()));
        assertThrows(IllegalArgumentException.class, () -> registry.registerWsHandler("/ws/../x", ws()));
    }
}
