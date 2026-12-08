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

import java.util.List;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.AuthorityUtils;

/**
 * The sign-in of a web request: before the check, the {@link SignInRequest} to check; after it, the {@link PanelPrincipal} who signed in
 * <p>
 * The authorities only name the kind of sign-in: {@code PANEL_USER}, {@code CONFIG_USER}, {@code MAIN_LOGIN}, {@code SETUP_TOKEN},
 * {@code BROADCASTER_TOKEN} or {@code API}. What a panel user may do is checked by the handlers
 *
 * @author mcawful
 */
public final class PanelAuthentication extends AbstractAuthenticationToken {

    private static final long serialVersionUID = 1L;
    private final transient SignInRequest request;
    private final transient PanelPrincipal principal;

    /**
     * Constructor for a request that has not been checked yet
     *
     * @param request the request to check
     */
    public PanelAuthentication(SignInRequest request) {
        super(List.of());
        this.request = request;
        this.principal = null;
    }

    /**
     * Constructor for a request that passed its check
     *
     * @param principal who signed in
     */
    public PanelAuthentication(PanelPrincipal principal) {
        super(authorities(principal));
        this.request = null;
        this.principal = principal;
        this.setAuthenticated(true);
    }

    /**
     * Names the kind of a sign-in
     *
     * @param principal who signed in
     * @return the authority
     */
    private static List<GrantedAuthority> authorities(PanelPrincipal principal) {
        String authority = switch (principal.kind()) {
            case PASSKEY_SESSION, PANEL_PASSWORD -> principal.user() != null && principal.user().isConfigUser() ? "CONFIG_USER" : "PANEL_USER";
            case MAIN_LOGIN_PASSWORD -> "MAIN_LOGIN";
            case SETUP_TOKEN -> "SETUP_TOKEN";
            case BROADCASTER_TOKEN -> "BROADCASTER_TOKEN";
            case API_TOKEN, API_PASSWORD -> "API";
        };
        return AuthorityUtils.createAuthorityList(authority);
    }

    /**
     * Gets the request to check, which carries the logins
     *
     * @return the request; {@code null} after the check
     */
    @Override
    public SignInRequest getCredentials() {
        return this.request;
    }

    /**
     * Gets who signed in
     *
     * @return the {@link PanelPrincipal}; {@code null} before the check
     */
    @Override
    public PanelPrincipal getPrincipal() {
        return this.principal;
    }

    /**
     * Names who signed in, without any secret
     *
     * @return the panel user's name, or the kind of sign-in; empty before the check
     */
    @Override
    public String getName() {
        if (this.principal == null) {
            return "";
        }

        return this.principal.user() != null ? this.principal.user().getUsername() : this.principal.kind().name();
    }
}
