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

import tv.phantombot.event.irc.channel.IrcChannelLeaveEvent;
import tv.phantombot.twitch.tmi.TMIMessage;
import tv.phantombot.twitch.tmi.TmiContext;

/**
 * Handles the PART IRC command
 *
 * @author gmt2001
 */
public final class PartTMIProcessor extends AbstractTMIProcessor {

    public PartTMIProcessor(TmiContext context) {
        super(context, "PART");
    }

    @Override
    protected void onMessage(TMIMessage item) {
        if (item.nick().equalsIgnoreCase(this.user())) {
            tv.phantombot.console.out.println("Left #" + this.context.twitchSettings().channel().toLowerCase());
        }

        this.context.eventBus().postAsync(new IrcChannelLeaveEvent(this.session(), item.nick()));
        tv.phantombot.console.debug.println("User Left Channel [" + item.nick() + " -> #" + this.context.twitchSettings().channel().toLowerCase() + "]");
    }

}
