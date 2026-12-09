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
package tv.phantombot.twitch.tmi.processors;

import tv.phantombot.event.irc.complete.IrcConnectCompleteEvent;
import tv.phantombot.twitch.tmi.TMIMessage;
import tv.phantombot.twitch.tmi.TmiContext;

/**
 * Handles the 001 numeric message and starts the process of joining the channel
 *
 * @author gmt2001
 */
public final class Numeric001TMIProcessor extends AbstractTMIProcessor {

    public Numeric001TMIProcessor(TmiContext context) {
        super(context, "001");
    }

    @Override
    protected void onMessage(TMIMessage item) {
        tv.phantombot.console.out.println("Authenticated as " + item.channel() + "!" + this.user() + "@" + this.user() + ".tmi.twitch.tv");
        this.context.eventBus().postAsync(new IrcConnectCompleteEvent(this.session()));
        this.tmi().sendRaw("JOIN #" + this.context.twitchSettings().channel().toLowerCase());
    }
}
