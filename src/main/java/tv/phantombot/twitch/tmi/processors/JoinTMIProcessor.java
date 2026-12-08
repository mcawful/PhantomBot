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

import tv.phantombot.event.EventBus;
import tv.phantombot.event.irc.channel.IrcChannelJoinEvent;
import tv.phantombot.event.irc.complete.IrcJoinCompleteEvent;
import tv.phantombot.twitch.tmi.TMIMessage;

/**
 * Handles the JOIN IRC command
 *
 * @author gmt2001
 */
public final class JoinTMIProcessor extends AbstractTMIProcessor {

    public JoinTMIProcessor() {
        super("JOIN");
    }

    @Override
    protected void onMessage(TMIMessage item) {
        if (item.nick().equalsIgnoreCase(this.user())) {
            tv.phantombot.console.out.println("Joined #" + TWITCH_SETTINGS.channel().toLowerCase());
            this.session().joinSuccess();
            EventBus.instance().postAsync(new IrcJoinCompleteEvent(this.session()));
            this.session().setAllowSendMessages(true);
        }

        EventBus.instance().postAsync(new IrcChannelJoinEvent(this.session(), item.nick()));
        tv.phantombot.console.debug.println("User Joined Channel [" + item.nick() + " -> #" + TWITCH_SETTINGS.channel().toLowerCase() + "]");
    }

}
