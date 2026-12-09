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

import tv.phantombot.event.irc.channel.IrcChannelJoinEvent;
import tv.phantombot.twitch.tmi.TMIMessage;
import tv.phantombot.twitch.tmi.TmiContext;

/**
 * Handles the numeric 353 IRC command
 *
 * @author gmt2001
 */
public final class Numeric353TMIProcessor extends AbstractTMIProcessor {

    public Numeric353TMIProcessor(TmiContext context) {
        super(context, "353");
    }

    @Override
    protected void onMessage(TMIMessage item) {
        String[] nicks = item.parameters().split(" ");

        for (String nick : nicks) {
            if (!nick.equalsIgnoreCase(this.user())) {
                this.context.eventBus().postAsync(new IrcChannelJoinEvent(this.session(), nick));
                tv.phantombot.console.debug.println("User Joined Channel [" + nick + " -> #" + this.context.twitchSettings().channel().toLowerCase() + "]");
            }
        }
    }

}
