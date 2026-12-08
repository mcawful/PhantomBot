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
package tv.phantombot.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.web.WebConfigScripts.Script;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.server.PbHttpException;
import tv.phantombot.web.server.StaticFiles;

/**
 * Checks the generated config scripts: their text, which files name them, that they follow a token change, how they are sent and
 * cached, that they are not served before the bot has its Twitch login, and that the files earlier versions wrote are deleted
 *
 * @author mcawful
 */
class WebConfigScriptsTest {

    private static final String[] FILES = { "web/ytplayer/js/playerConfig.js", "web/playlist/js/playerConfig.js", "web/common/js/wsConfig.js" };
    private static final CredentialsService.Snapshot TOKENS = new CredentialsService.Snapshot("madeUpRw1", "madeUpRo1", "madeUpYt1",
            "madeUpYtRo1", "admin", "digest", null);

    private CredentialsService credentials;
    private BotIdentity botIdentity;
    private WebConfigScripts scripts;

    @BeforeEach
    void makeScripts() {
        this.credentials = mock(CredentialsService.class);
        when(this.credentials.current()).thenReturn(TOKENS);
        this.botIdentity = mock(BotIdentity.class);
        when(this.botIdentity.getChannelName()).thenReturn("madeupchannel");
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("credentials", this.credentials);
        this.scripts = new WebConfigScripts(this.botIdentity, new WebSettings(CaselessProperties.instance()), beans.getBeanProvider(CredentialsService.class));
    }

    @AfterEach
    void removeSettings() throws IOException {
        CaselessProperties.instance().remove("baseport");
        CaselessProperties.instance().remove("usehttps");
        for (String file : FILES) {
            Files.deleteIfExists(Paths.get(file));
        }
    }

    /**
     * Each script names the port, the channel, its token and the scheme, with Windows line ends, as the written files did
     */
    @Test
    void scriptsHoldThePortChannelAndToken() {
        CaselessProperties.instance().setProperty("baseport", "25123");
        CaselessProperties.instance().setProperty("usehttps", "false");

        assertEquals(WebConfigTexts.player(25123, "madeupchannel", "madeUpYt1", "http://"), this.scripts.text(Script.PLAYER));
        assertEquals(WebConfigTexts.playlist(25123, "madeupchannel", "madeUpYtRo1", "http://"), this.scripts.text(Script.PLAYLIST));
        assertEquals(WebConfigTexts.wsConfig(25123, "madeupchannel", "madeUpRo1", "http://"), this.scripts.text(Script.PANEL));
    }

    /**
     * A port or scheme saved after the bot started is not used until a restart
     */
    @Test
    void scriptsKeepThePortTheServerStartedWith() {
        CaselessProperties.instance().setProperty("baseport", "25123");
        CaselessProperties.instance().setProperty("usehttps", "false");
        this.scripts.text(Script.PANEL);

        CaselessProperties.instance().setProperty("baseport", "25124");
        CaselessProperties.instance().setProperty("usehttps", "true");
        assertEquals(WebConfigTexts.wsConfig(25123, "madeupchannel", "madeUpRo1", "http://"), this.scripts.text(Script.PANEL));
    }

    /**
     * Without the settings the scripts name port 25000 and HTTPS
     */
    @Test
    void defaultsArePort25000AndHttps() {
        when(this.botIdentity.getChannelName()).thenReturn("other");

        assertEquals(WebConfigTexts.player(25000, "other", "madeUpYt1", "https://"), this.scripts.text(Script.PLAYER));
        assertEquals(WebConfigTexts.playlist(25000, "other", "madeUpYtRo1", "https://"), this.scripts.text(Script.PLAYLIST));
        assertEquals(WebConfigTexts.wsConfig(25000, "other", "madeUpRo1", "https://"), this.scripts.text(Script.PANEL));
    }

    /**
     * A changed token is in the next script made
     */
    @Test
    void scriptsFollowTheCurrentTokens() {
        when(this.credentials.current()).thenReturn(new CredentialsService.Snapshot("madeUpRw2", "madeUpRo2", "madeUpYt2", "madeUpYtRo2",
                "admin", "digest", null));

        assertEquals(WebConfigTexts.wsConfig(25000, "madeupchannel", "madeUpRo2", "https://"), this.scripts.text(Script.PANEL));
        assertEquals(WebConfigTexts.player(25000, "madeupchannel", "madeUpYt2", "https://"), this.scripts.text(Script.PLAYER));
    }

    /**
     * The three files name their scripts in any letter case and after dot segments; other files, and the same names elsewhere, do not
     */
    @Test
    void findsTheScriptsByTheirFiles() {
        assertEquals(Script.PLAYER, this.scripts.find(Paths.get("./web/ytplayer/js/playerConfig.js")));
        assertEquals(Script.PLAYLIST, this.scripts.find(Paths.get("./web/", "/playlist/js/playerConfig.js")));
        assertEquals(Script.PANEL, this.scripts.find(Paths.get("web/common/js/wsConfig.js").toAbsolutePath()));
        assertEquals(Script.PANEL, this.scripts.find(Paths.get("./web/COMMON/js/WSCONFIG.js")));
        assertEquals(Script.PLAYLIST, this.scripts.find(Paths.get("./web/common/../playlist/js/playerConfig.js")));

        assertNull(this.scripts.find(Paths.get("./web/playlist/js/ytPlaylist.js")));
        assertNull(this.scripts.find(Paths.get("./web/playlist/js/playerConfig.js.map")));
        assertNull(this.scripts.find(Paths.get("./web/common/wsConfig.js")));
        assertNull(this.scripts.find(Paths.get("./config/common/js/wsConfig.js")));
    }

    /**
     * The files earlier versions wrote are deleted, other files are kept
     */
    @Test
    void deletesTheOldFiles() throws IOException {
        for (String file : FILES) {
            Files.createDirectories(Paths.get(file).getParent());
            Files.writeString(Paths.get(file), "old");
        }
        Path other = Paths.get("web/common/js/other.js");
        Files.writeString(other, "kept");

        this.scripts.deleteOldFiles();

        for (String file : FILES) {
            assertFalse(Files.exists(Paths.get(file)), file);
        }
        assertTrue(Files.exists(other));
        Files.delete(other);
    }

    private static MockServerWebExchange get(String path, String... headers) {
        MockServerHttpRequest.BaseBuilder<?> request = MockServerHttpRequest.get(path);
        for (int i = 0; i < headers.length; i += 2) {
            request.header(headers[i], headers[i + 1]);
        }
        return MockServerWebExchange.from(request);
    }

    /**
     * Before {@link WebConfigScripts#start()} a script is not found; a file that is not a script is left to the caller
     */
    @Test
    void notServedBeforeTheStart() {
        StaticFiles staticFiles = new StaticFiles(this.scripts);
        MockServerWebExchange exchange = get("/common/js/wsConfig.js");

        StepVerifier.create(staticFiles.sendGenerated(exchange, Paths.get("./web/common/js/wsConfig.js"), null))
                .expectErrorMatches(ex -> ex instanceof PbHttpException e && e.status().code() == 404).verify();
        assertNull(staticFiles.sendGenerated(exchange, Paths.get("./web/index.html"), null));
        assertFalse(this.scripts.isStarted());
    }

    /**
     * The open scripts are revalidated on every request with an ETag that follows their text, carry the extra headers, and a matching
     * {@code If-None-Match} gets {@code 304}
     */
    @Test
    void openScriptsAreRevalidated() {
        this.scripts.start();
        StaticFiles staticFiles = new StaticFiles(this.scripts);
        HttpHeaders extra = new HttpHeaders();
        extra.set(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://origin.test");

        MockServerWebExchange first = get("/playlist/js/playerConfig.js");
        Mono<Void> sent = staticFiles.sendGenerated(first, Paths.get("./web/playlist/js/playerConfig.js"), extra);
        StepVerifier.create(sent).verifyComplete();
        HttpHeaders headers = first.getResponse().getHeaders();
        assertEquals(200, first.getResponse().getStatusCode().value());
        assertEquals("private, no-cache, no-transform", headers.getCacheControl());
        assertEquals("http://origin.test", headers.getFirst(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        assertTrue(headers.getContentType().toString().startsWith("application/javascript"), headers.getContentType().toString());
        assertEquals(WebConfigTexts.playlist(25000, "madeupchannel", "madeUpYtRo1", "https://"), first.getResponse().getBodyAsString().block());
        String eTag = headers.getETag();

        MockServerWebExchange again = get("/playlist/js/playerConfig.js", HttpHeaders.IF_NONE_MATCH, eTag);
        StepVerifier.create(staticFiles.sendGenerated(again, Paths.get("./web/playlist/js/playerConfig.js"), null)).verifyComplete();
        assertEquals(304, again.getResponse().getStatusCode().value());

        when(this.credentials.current()).thenReturn(new CredentialsService.Snapshot("madeUpRw2", "madeUpRo2", "madeUpYt2", "madeUpYtRo2",
                "admin", "digest", null));
        MockServerWebExchange changed = get("/playlist/js/playerConfig.js", HttpHeaders.IF_NONE_MATCH, eTag);
        StepVerifier.create(staticFiles.sendGenerated(changed, Paths.get("./web/playlist/js/playerConfig.js"), null)).verifyComplete();
        assertEquals(200, changed.getResponse().getStatusCode().value());
        assertNotEquals(eTag, changed.getResponse().getHeaders().getETag());
    }

    /**
     * The script with the Song Requests player's token is not to be stored
     */
    @Test
    void playerScriptIsNotStored() {
        this.scripts.start();
        StaticFiles staticFiles = new StaticFiles(this.scripts);
        MockServerWebExchange exchange = get("/ytplayer/js/playerConfig.js");

        StepVerifier.create(staticFiles.sendGenerated(exchange, Paths.get("./web/ytplayer/js/playerConfig.js"), null)).verifyComplete();

        assertEquals(200, exchange.getResponse().getStatusCode().value());
        assertTrue(exchange.getResponse().getHeaders().getCacheControl().contains("no-store"), exchange.getResponse().getHeaders().getCacheControl());
        assertNull(exchange.getResponse().getHeaders().getETag());
        assertEquals(WebConfigTexts.player(25000, "madeupchannel", "madeUpYt1", "https://"), exchange.getResponse().getBodyAsString().block());
    }
}
