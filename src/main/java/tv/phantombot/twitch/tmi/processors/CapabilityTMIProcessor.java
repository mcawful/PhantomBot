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

import tv.phantombot.app.BotExit;
import tv.phantombot.twitch.tmi.TMIMessage;
import tv.phantombot.twitch.tmi.TmiContext;

/**
 * Gets the authentication process started by requesting capabilities and sending NICK/PASS
 *
 * @author gmt2001
 */
public final class CapabilityTMIProcessor extends AbstractTMIProcessor {

    public CapabilityTMIProcessor(TmiContext context) {
        super(context, new String[]{"CAP ACK", "CAP NAK", "NOTICE"});
    }

    @Override
    protected void onMessage(TMIMessage item) {
        if (item.command().equals("CAP NAK")) {
            tv.phantombot.console.err.println("Some IRC capabilities were denied: " + item.parameters());
        } else if (item.command().equals("NOTICE")) {
            if (item.parameters().equals("Login authentication failed")) {
                tv.phantombot.console.out.println();
                tv.phantombot.console.out.println("Twitch rejected the bot (chat) OAuth");
                tv.phantombot.console.out.println("Please re-auth the bot from the web panel");
                tv.phantombot.console.out.println("The default url is https://localhost:25000/oauth/");
                tv.phantombot.console.out.println();

                this.tmi().shutdown();
            } else if (item.parameters().equals("Invalid NICK")) {
                tv.phantombot.console.out.println();
                tv.phantombot.console.out.println("Twitch rejected the bot username");
                tv.phantombot.console.out.println("Please check the user= value in botlogin.txt is set to the OAuth user");
                tv.phantombot.console.out.println();

                this.tmi().shutdown();
                BotExit.error();
            }
        }
    }

    /**
     * Starts the authentication process by requesting capabilities and sending NICK/PASS
     */
    @Override
    protected void onOpen() {
        String pass = this.property("oauth");
        if (!pass.toLowerCase().startsWith("oauth:")) {
            pass = "oauth:" + pass;
        }

        this.tmi().sendCommand("CAP REQ", "twitch.tv/commands twitch.tv/membership twitch.tv/tags");
        this.tmi().sendRaw("PASS " + pass);
        this.tmi().sendRaw("NICK " + this.user());
    }
}
