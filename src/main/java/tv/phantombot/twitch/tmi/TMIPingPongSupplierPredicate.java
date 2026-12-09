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
package tv.phantombot.twitch.tmi;

import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketFrame;
import tv.phantombot.event.irc.IrcPongEvent;
import tv.phantombot.net.websocket.PingPongSupplierPredicate;

/**
 * Supplier and Predicate for TMI PING/PONG commands
 *
 * @author gmt2001
 */
public final class TMIPingPongSupplierPredicate implements PingPongSupplierPredicate {

    /**
     * Gives the debug settings and the event bus
     */
    private final TmiContext context;

    /**
     * Constructor
     *
     * @param context gives the debug settings and the event bus
     */
    public TMIPingPongSupplierPredicate(TmiContext context) {
        this.context = context;
    }

    @Override
    public WebSocketFrame get() {
        if (this.context.debugSettings().ircDebug()) {
            tv.phantombot.console.debug.println("<PING");
        }
        return new TextWebSocketFrame("PING");
    }

    @Override
    public boolean test(WebSocketFrame t) {
        if (t instanceof TextWebSocketFrame tframe) {
            boolean result = tframe.text().lines().anyMatch(message -> message.startsWith("PONG"));

            if (result) {
                this.context.eventBus().postAsync(new IrcPongEvent(null));
            }

            return result;
        }

        return false;
    }
}
