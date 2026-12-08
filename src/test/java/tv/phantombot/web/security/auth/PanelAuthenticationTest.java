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
package tv.phantombot.web.security.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.authority.AuthorityUtils;

import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.security.auth.PanelPrincipal.Kind;

/**
 * Checks the token that carries a sign-in through Spring Security
 *
 * @author mcawful
 */
class PanelAuthenticationTest {

    private static List<String> authorities(PanelPrincipal principal) {
        return AuthorityUtils.authorityListToSet(new PanelAuthentication(principal).getAuthorities()).stream().toList();
    }

    /**
     * Before the check the token carries the request, which does not show its headers; it is not authenticated and has no principal
     */
    @Test
    void carriesTheRequestBeforeTheCheck() {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.AUTHORIZATION, "Basic madeUpSecret");
        SignInRequest request = new SignInRequest("GET", "/panel/", "/panel/?a=b", headers);
        PanelAuthentication authentication = new PanelAuthentication(request);

        assertFalse(authentication.isAuthenticated());
        assertSame(request, authentication.getCredentials());
        assertNull(authentication.getPrincipal());
        assertEquals("", authentication.getName());
        assertEquals("SignInRequest[GET /panel/]", request.toString());
    }

    /**
     * After the check the authority names the kind of sign-in, and the name is the panel user's or the kind's, never a secret
     */
    @Test
    void namesTheKindOfSignIn() {
        PanelUser bob = mock(PanelUser.class);
        when(bob.getUsername()).thenReturn("bob");
        PanelUser admin = mock(PanelUser.class);
        when(admin.isConfigUser()).thenReturn(true);

        PanelAuthentication authentication = new PanelAuthentication(new PanelPrincipal(Kind.PANEL_PASSWORD, bob));
        assertTrue(authentication.isAuthenticated());
        assertNull(authentication.getCredentials());
        assertEquals("bob", authentication.getName());
        assertEquals(List.of("PANEL_USER"), authorities(new PanelPrincipal(Kind.PASSKEY_SESSION, bob)));
        assertEquals(List.of("CONFIG_USER"), authorities(new PanelPrincipal(Kind.PASSKEY_SESSION, admin)));
        assertEquals(List.of("MAIN_LOGIN"), authorities(new PanelPrincipal(Kind.MAIN_LOGIN_PASSWORD, null)));
        assertEquals(List.of("SETUP_TOKEN"), authorities(new PanelPrincipal(Kind.SETUP_TOKEN, null)));
        assertEquals(List.of("BROADCASTER_TOKEN"), authorities(new PanelPrincipal(Kind.BROADCASTER_TOKEN, null)));
        assertEquals(List.of("API"), authorities(new PanelPrincipal(Kind.API_TOKEN, null)));
        assertEquals(List.of("API"), authorities(new PanelPrincipal(Kind.API_PASSWORD, null)));
        assertEquals("SETUP_TOKEN", new PanelAuthentication(new PanelPrincipal(Kind.SETUP_TOKEN, null)).getName());
    }
}
