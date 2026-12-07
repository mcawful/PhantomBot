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

import org.json.JSONStringer;
import org.springframework.stereotype.Component;
import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.web.server.WsSession;

/**
 * Provides a {@link WsAuthenticationHandler} that allows all requests
 *
 * @author gmt2001
 */
@Component
public class WsNoAuthenticationHandler implements WsAuthenticationHandler {

    /**
     * Gets a handler instance
     *
     * @return An instance of {@link WsNoAuthenticationHandler}
     * @deprecated Inject {@link WsNoAuthenticationHandler} with Spring instead; this method is kept for scripts and for code outside the application context
     */
    @Deprecated
    public static WsNoAuthenticationHandler instance() {
        return PhantomBotApplication.getBean(WsNoAuthenticationHandler.class);
    }

    /**
     * Always returns {@code true}, since this handler is for No Authentication
     *
     * Sends a read-only authentication successful frame on the first received frame from the client, defined as
     * {@code {"authresult": string:"true", "authtype": string:"read"}}
     *
     * @param session The {@link WsSession} of the connection
     * @param text The text of the frame; {@code null} for a binary frame
     * @return {@code true}
     */
    @Override
    public boolean checkAuthorization(WsSession session, String text) {
        session.setAttributeIfAbsent(ATTR_SENT_AUTH_REPLY, Boolean.FALSE);
        session.setAttributeIfAbsent(ATTR_AUTHENTICATED, Boolean.TRUE);

        if (!Boolean.TRUE.equals(session.getAttribute(ATTR_SENT_AUTH_REPLY))) {
            JSONStringer jsonObject = new JSONStringer();
            jsonObject.object().key("authresult").value("true").key("authtype").value("read").endObject();
            session.send(jsonObject.toString());

            session.setAttribute(ATTR_SENT_AUTH_REPLY, Boolean.TRUE);
        }

        return true;
    }

    /**
     * Not supported by this authentication handler
     *
     * @param session The {@link WsSession} of the connection
     * @throws UnsupportedOperationException Always
     */
    @Override
    public void invalidateAuthorization(WsSession session) {
        throw new UnsupportedOperationException("Not supported by this authentication handler.");
    }

    /**
     * Always returns {@code false}, since there is nothing to check
     *
     * @param session The {@link WsSession} of the connection
     * @return {@code false}
     */
    @Override
    public boolean checkAuthorizationHeaders(WsSession session) {
        return false;
    }
}
