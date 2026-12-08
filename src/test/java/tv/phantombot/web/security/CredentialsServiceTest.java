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
package tv.phantombot.web.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.HttpHeaders;

import tv.phantombot.util.crypto.Digest;

import tv.phantombot.config.BotPropertiesStoredEvent;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.web.panel.user.ConfigLogins;

/**
 * Checks the logins and tokens that {@link CredentialsService} builds from the properties, and the setup and broadcaster tokens
 *
 * @author mcawful
 */
class CredentialsServiceTest {

    private static final String[] KEYS = { "paneluser", "panelpassword", "panelpasswordless", "webauth", "webauthro", "ytauth", "ytauthro", "oauth" };

    @BeforeEach
    void setSettings() {
        CaselessProperties.instance().setProperty("paneluser", "admin");
        CaselessProperties.instance().setProperty("panelpassword", "madeUpPass1");
        CaselessProperties.instance().setProperty("webauth", "madeUpRw1");
        CaselessProperties.instance().setProperty("webauthro", "madeUpRo1");
        CaselessProperties.instance().setProperty("ytauth", "madeUpYt1");
        CaselessProperties.instance().setProperty("ytauthro", "madeUpYtRo1");
        CaselessProperties.instance().setProperty("oauth", "oauth:madeupchat1");
    }

    @AfterEach
    void removeSettings() {
        for (String key : KEYS) {
            CaselessProperties.instance().remove(key);
        }
    }

    /**
     * Makes the service the way Spring does, without the panel logins, which only a settings save asks for
     *
     * @return the service
     */
    private static CredentialsService newCredentials() {
        return new CredentialsService(CaselessProperties.instance(), new StaticListableBeanFactory().getBeanProvider(ConfigLogins.class));
    }

    private static HttpHeaders header(String name, String value) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(name, value);
        return headers;
    }

    /**
     * The snapshot holds the tokens; the main login takes the panel password; the API takes the token or the chat login, with or
     * without {@code oauth:}
     */
    @Test
    void buildsTheLoginsFromTheProperties() {
        CredentialsService.Snapshot current = newCredentials().current();

        assertEquals(List.of("madeUpRw1", "madeUpRo1", "madeUpYt1", "madeUpYtRo1"),
                List.of(current.webAuth(), current.webAuthRo(), current.ytAuth(), current.ytAuthRo()));
        assertTrue(current.mainLogin().isAuthorized("admin", Digest.sha256("madeUpPass1")));
        assertFalse(current.mainLogin().isAuthorized("admin", Digest.sha256("wrong")));
        assertEquals("/panel/login/", current.mainLogin().getLoginUri());
        assertEquals("/panel/login/", current.panelLogin().getLoginUri());
        assertTrue(current.apiLogin().isAuthorized(header("webauth", "madeUpRw1")));
        assertTrue(current.apiLogin().isAuthorized(header("password", "madeupchat1")));
        assertTrue(current.apiLogin().isAuthorized(header("password", "oauth:madeupchat1")));
        assertTrue(current.apiLogin().isAuthorized(new HttpHeaders(), Map.of("webauth", List.of("madeUpRw1"))));
        assertFalse(current.apiLogin().isAuthorized(header("webauth", "madeUpRo1")));
    }

    /**
     * Without a chat login, or with an empty one, no API password is accepted, not even an empty one
     *
     * @param oauth the {@code oauth} setting; {@code null} for none
     */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "", "oauth:", " " })
    void acceptsNoApiPasswordWithoutAChatLogin(String oauth) {
        if (oauth == null) {
            CaselessProperties.instance().remove("oauth");
        } else {
            CaselessProperties.instance().setProperty("oauth", oauth);
        }
        CredentialsService.Snapshot current = newCredentials().current();

        assertFalse(current.apiLogin().isAuthorized(header("password", "")));
        assertFalse(current.apiLogin().isAuthorized(header("password", "oauth:")));
        assertFalse(current.apiLogin().isAuthorized(header("password", " ")));
        assertFalse(current.apiLogin().isAuthorized(header("password", "null")));
        assertFalse(current.apiLogin().isAuthorized(header("password", "oauth:null")));
        assertTrue(current.apiLogin().isAuthorized(header("webauth", "madeUpRw1")));
    }

    /**
     * With {@code panelpasswordless} on, the panel password no longer signs in
     */
    @Test
    void refusesThePasswordWhenPasswordless() {
        CaselessProperties.instance().setProperty("panelpasswordless", "true");
        CredentialsService.Snapshot current = newCredentials().current();

        assertFalse(current.mainLogin().isAuthorized("admin", Digest.sha256("madeUpPass1")));
        assertFalse(current.mainLogin().isAuthorized("admin", Digest.sha256("panel")));
    }

    /**
     * Rebuilding after the properties were saved replaces the current snapshot, while the published one keeps its values. The config users,
     * which {@link CredentialsService#onPropertiesStored(BotPropertiesStoredEvent)} also rebuilds, need a running bot and are checked by
     * the integration tests
     */
    @Test
    void rebuildsWhenThePropertiesAreStored() {
        CredentialsService credentials = newCredentials();
        assertNull(credentials.published());
        CredentialsService.Snapshot published = credentials.publish();
        assertSame(credentials.current(), published);

        CaselessProperties.instance().setProperty("webauthro", "madeUpRo2");
        CaselessProperties.instance().setProperty("panelpassword", "madeUpPass2");
        credentials.rebuild();

        assertEquals("madeUpRo2", credentials.current().webAuthRo());
        assertEquals("madeUpRo1", credentials.published().webAuthRo());
        assertTrue(credentials.current().mainLogin().isAuthorized("admin", Digest.sha256("madeUpPass2")));
        assertFalse(credentials.current().mainLogin().isAuthorized("admin", Digest.sha256("madeUpPass1")));
    }

    /**
     * A new setup token replaces the old one, and the login page names the reason
     */
    @Test
    void rotatesTheSetupToken() {
        CredentialsService credentials = newCredentials();
        HttpBasicAuthenticationHandler first = credentials.setupTokenLogin();
        assertEquals("/panel/login/?message=A+login+for+the+Setup+page+is+available+in+the+console", first.getLoginUri());

        String token = credentials.rotateSetupToken(true);
        assertEquals(20, token.length());
        assertNotSame(first, credentials.setupTokenLogin());
        assertEquals("/panel/login/?message=The+panel+login+is+disabled+for+the+Setup+page%0AA+login+for+the+Setup+page+is+available+in+the+console",
                credentials.setupTokenLogin().getLoginUri());
        assertTrue(credentials.setupTokenLogin().isAuthorized("Token", Digest.sha256(token)));
        assertTrue(credentials.setupTokenLogin().isAuthorized("token", Digest.sha256(token)));
        assertFalse(credentials.setupTokenLogin().isAuthorized("admin", Digest.sha256(token)));
        assertFalse(credentials.setupTokenLogin().isAuthorized("Token", token));
    }

    /**
     * The broadcaster token starts with the login page of the panel and is checked by its digest; after a rotation the old one no longer
     * matches
     */
    @Test
    void rotatesTheBroadcasterToken() {
        CredentialsService credentials = newCredentials();
        assertEquals("/panel/login/", credentials.broadcasterLogin().getLoginUri());

        String token = credentials.rotateBroadcasterToken();
        assertEquals(40, token.length());
        assertEquals("/panel/login", credentials.broadcasterLogin().getLoginUri());
        assertTrue(credentials.isBroadcasterTokenDigest(Digest.sha256(token)));
        assertTrue(credentials.broadcasterLogin().isAuthorized("broadcaster", Digest.sha256(token)));

        String next = credentials.rotateBroadcasterToken();
        assertNotEquals(token, next);
        assertFalse(credentials.isBroadcasterTokenDigest(Digest.sha256(token)));
    }
}
