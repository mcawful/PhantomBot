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
package tv.phantombot.web.passkeys;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.web.WebSettings;
import tv.phantombot.util.crypto.Digest;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.panel.user.PanelUserRepository;

/**
 * Checks the setup links of {@link PasskeyService} that the integration tests can not reach: a link that has expired,
 * and that only the hash of a link's token is stored
 *
 * @author mcawful
 */
class PasskeyServiceTest {

    private static final String ORIGIN = "http://localhost:25000";

    private PasskeyStore store;
    private PanelUserRepository users;
    private PanelUser alice;
    private PasskeyService service;

    @BeforeEach
    void setUp() {
        this.store = mock(PasskeyStore.class);
        this.users = mock(PanelUserRepository.class);
        this.alice = mock(PanelUser.class);
        when(this.alice.getUsername()).thenReturn("alice");
        when(this.alice.isEnabled()).thenReturn(true);
        when(this.users.findByName("alice")).thenReturn(this.alice);
        this.service = new PasskeyService(mock(CaselessProperties.class), this.store, new PasskeyVerifier(), mock(PanelSessionStore.class), this.users,
                new WebSettings(mock(CaselessProperties.class)));
    }

    /**
     * A link works until it expires, and then says so
     */
    @Test
    void refusesAnExpiredLink() {
        when(this.store.findLink(Digest.sha256("valid"))).thenReturn(new PasskeyStore.SetupLink("alice", System.currentTimeMillis() + 60000L));
        when(this.store.findLink(Digest.sha256("expired"))).thenReturn(new PasskeyStore.SetupLink("alice", System.currentTimeMillis() - 1L));

        assertSame(this.alice, this.service.setupLinkUser("valid", ORIGIN));
        assertEquals("This setup link has expired or was already used. Ask for a new one",
                assertThrows(IllegalArgumentException.class, () -> this.service.setupLinkUser("expired", ORIGIN)).getMessage());
        assertEquals("Missing Origin", assertThrows(IllegalArgumentException.class, () -> this.service.setupLinkUser("valid", null)).getMessage());
    }

    /**
     * The store gets the SHA-256 of the token, never the token, and the link works for a day
     */
    @Test
    void storesOnlyTheTokenHash() {
        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Long> expires = ArgumentCaptor.forClass(Long.class);
        long before = System.currentTimeMillis();

        String token = this.service.createSetupLink("alice");

        verify(this.store).replaceLink(eq("alice"), hash.capture(), expires.capture());
        assertEquals(Digest.sha256(token), hash.getValue());
        assertFalse(hash.getValue().contains(token));
        assertTrue(expires.getValue() >= before + 86400000L && expires.getValue() <= System.currentTimeMillis() + 86400000L);
    }

    /**
     * A user who does not exist gets no link
     */
    @Test
    void refusesALinkForAnUnknownUser() {
        assertThrows(IllegalArgumentException.class, () -> this.service.createSetupLink("nobody"));
        verify(this.store, never()).replaceLink(eq("nobody"), anyString(), anyLong());
    }
}
