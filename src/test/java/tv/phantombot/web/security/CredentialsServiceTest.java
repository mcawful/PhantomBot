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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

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

    /**
     * The snapshot holds the tokens, the panel login with the digest of its password, and the chat login without {@code oauth:} as the
     * API password; its text leaves the secrets out
     */
    @Test
    void buildsTheLoginsFromTheProperties() {
        CredentialsService.Snapshot current = newCredentials().current();

        assertEquals(List.of("madeUpRw1", "madeUpRo1", "madeUpYt1", "madeUpYtRo1"),
                List.of(current.webAuth(), current.webAuthRo(), current.ytAuth(), current.ytAuthRo()));
        assertEquals("admin", current.panelUser());
        assertEquals(Digest.sha256("madeUpPass1"), current.panelPasswordDigest());
        assertEquals("madeupchat1", current.apiPassword());
        assertFalse(current.toString().contains("madeUp"));
    }

    /**
     * Without a chat login, or with an empty one, there is no API password, so not even an empty one is accepted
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
        assertNull(newCredentials().current().apiPassword());
    }

    /**
     * With {@code panelpasswordless} on, neither the panel password nor the default one is the digest
     */
    @Test
    void refusesThePasswordWhenPasswordless() {
        CaselessProperties.instance().setProperty("panelpasswordless", "true");
        CredentialsService.Snapshot current = newCredentials().current();

        assertNotEquals(Digest.sha256("madeUpPass1"), current.panelPasswordDigest());
        assertNotEquals(Digest.sha256("panel"), current.panelPasswordDigest());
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
        assertEquals(Digest.sha256("madeUpPass2"), credentials.current().panelPasswordDigest());
        assertEquals(Digest.sha256("madeUpPass1"), credentials.published().panelPasswordDigest());
    }

    /**
     * A new setup token replaces the old one, and the login page names the reason. The token is checked by its digest, with the user
     * name in any case
     */
    @Test
    void rotatesTheSetupToken() {
        CredentialsService credentials = newCredentials();
        LoginToken first = credentials.setupToken();
        assertEquals("/panel/login/?message=A+login+for+the+Setup+page+is+available+in+the+console", first.loginUri());

        String token = credentials.rotateSetupToken(true);
        assertEquals(20, token.length());
        assertNotSame(first, credentials.setupToken());
        assertEquals("/panel/login/?message=The+panel+login+is+disabled+for+the+Setup+page%0AA+login+for+the+Setup+page+is+available+in+the+console",
                credentials.setupToken().loginUri());
        assertTrue(credentials.setupToken().matches("Token", Digest.sha256(token)));
        assertTrue(credentials.setupToken().matches("token", Digest.sha256(token)));
        assertFalse(credentials.setupToken().matches("admin", Digest.sha256(token)));
        assertFalse(credentials.setupToken().matches("Token", token));
        assertFalse(credentials.setupToken().matches(null, Digest.sha256(token)));
        assertFalse(first.matches("Token", Digest.sha256(token)));
        assertFalse(credentials.setupToken().toString().contains(credentials.setupToken().digest()));
    }

    /**
     * The broadcaster token starts with the login page of the panel and is checked by its digest; after a rotation the old one no longer
     * matches
     */
    @Test
    void rotatesTheBroadcasterToken() {
        CredentialsService credentials = newCredentials();
        assertEquals("/panel/login/", credentials.broadcasterToken().loginUri());

        String token = credentials.rotateBroadcasterToken();
        assertEquals(40, token.length());
        assertEquals("/panel/login", credentials.broadcasterToken().loginUri());
        assertTrue(credentials.isBroadcasterTokenDigest(Digest.sha256(token)));
        assertTrue(credentials.broadcasterToken().matches("broadcaster", Digest.sha256(token)));

        String next = credentials.rotateBroadcasterToken();
        assertNotEquals(token, next);
        assertFalse(credentials.isBroadcasterTokenDigest(Digest.sha256(token)));
    }
}
