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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import net.engio.mbassy.listener.Handler;
import tv.phantombot.app.StopCoordinator;
import tv.phantombot.app.StopCoordinator.Step;
import tv.phantombot.event.Listener;
import tv.phantombot.event.command.CommandEvent;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.twitch.eventsub.EventSub;

/**
 * Holds the chat session and the connection to Twitch chat (TMI), and closes them when the bot stops
 *
 * @author mcawful
 */
@Component
public final class ChatConnectionService implements Listener {

    private final BotIdentity botIdentity;
    private final ObjectProvider<EventSub> eventSubProvider;
    private final TmiContext tmiContext;
    private volatile TwitchSession session = null;
    private volatile TwitchMessageInterface tmi = null;

    /**
     * Constructor; registers the step that closes the connection
     *
     * @param botIdentity the {@link BotIdentity}
     * @param eventSubProvider provides the {@link EventSub}
     * @param stopCoordinator the {@link StopCoordinator}
     * @param tmiContext what the session and the connection need from the rest of the bot
     */
    ChatConnectionService(BotIdentity botIdentity, ObjectProvider<EventSub> eventSubProvider, StopCoordinator stopCoordinator,
            TmiContext tmiContext) {
        this.botIdentity = botIdentity;
        this.eventSubProvider = eventSubProvider;
        this.tmiContext = tmiContext;

        stopCoordinator.register(Step.CHAT, this::close);
    }

    /**
     * Creates the chat session and connects to Twitch chat
     */
    public void connect() {
        /* Start a session instance and then connect to WS-IRC @ Twitch. */
        tv.phantombot.console.debug.println("Init Session");
        this.session = new TwitchSession(this.tmiContext);
        this.session.doSubscribe();

        tv.phantombot.console.debug.println("Init TMI");
        this.tmi = new TwitchMessageInterface(this.tmiContext);
    }

    /**
     * Returns the chat session
     *
     * @return the session; {@code null} until {@link #connect()} has run
     */
    public TwitchSession getSession() {
        return this.session;
    }

    /**
     * Returns the connection to Twitch chat
     *
     * @return the {@link TwitchMessageInterface}; {@code null} until {@link #connect()} has run
     */
    public TwitchMessageInterface getTMI() {
        return this.tmi;
    }

    /**
     * Reconnects the chat session, the connection to Twitch chat and EventSub
     */
    public void reconnect() {
        if (this.session != null) {
            tv.phantombot.console.debug.println("Reconnect session");
            this.session.reconnect();
        }

        if (this.tmi != null) {
            tv.phantombot.console.debug.println("Reconnect TMI");
            this.tmi.reconnect();
        }

        tv.phantombot.console.debug.println("Reconnect EventSub");
        this.eventSubProvider.getObject().reconnect();
    }

    /**
     * Sends a ping to Twitch chat when the {@code pbinternalping} command is run
     *
     * @param event the command
     */
    @Handler
    public void command(CommandEvent event) {
        if (event.getCommand().equals("pbinternalping")) {
            event.handeled();
            if (this.tmi != null && this.tmi.connected()) {
                this.tmi.sendPing();
            }
        }
    }

    /**
     * Closes the chat session or, if there is none, the connection to Twitch chat
     */
    private void close() {
        /* Gonna need a way to pass this to all channels */
        if (this.session != null) {
            tv.phantombot.console.debug.println("Close session");
            this.session.close();
        } else if (this.tmi != null) {
            tv.phantombot.console.debug.println("Close TMI");
            this.tmi.shutdown();
        }
    }
}
