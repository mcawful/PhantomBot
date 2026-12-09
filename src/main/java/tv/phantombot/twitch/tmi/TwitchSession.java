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

import tv.phantombot.app.BotState;
import tv.phantombot.scheduling.ExecutorService;
import tv.phantombot.util.ratelimit.ExponentialBackoff;

import java.nio.channels.NotYetConnectedException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

public class TwitchSession extends MessageQueue {

    private final String botName;
    private final TmiContext context;
    private final ReentrantLock reconnectLock = new ReentrantLock();
    private final ExponentialBackoff backoff = new ExponentialBackoff(1000L, 900000L);
    private boolean isJoined = false;

    /**
     * Class constructor.
     *
     * @param context what the session needs from the rest of the bot, which also gives the channel and bot names
     */
    public TwitchSession(TmiContext context) {
        super(context.channelName());
        this.botName = context.botName();
        this.context = context;

        ExecutorService.schedule(() -> {
            if (!this.isJoined) {
                tv.phantombot.console.warn.println("Failed to connect to TMI and join #" + this.getChannelName() + ", reconnecting...");
                this.reconnect();
            }
        }, 20, TimeUnit.SECONDS);
        tv.phantombot.console.debug.println("Started the initial connection failure timer");
    }

    public void doSubscribe() {
        this.subscribe(this);
    }

    /**
     * Method that returns the channel name
     *
     * @return channelName
     */
    public String getChannelName() {
        return this.channelName;
    }

    public void joinSuccess() {
        this.isJoined = true;
    }

    /**
     * Method that returns the bot name.
     *
     * @return botName
     */
    public String getBotName() {
        return this.botName;
    }

    public int getWrites() {
        return this.context.tmi().rateLimiter().limit() - this.context.tmi().rateLimiter().currentTokens();
    }

    private void send(String message, boolean isretry) {
        try {
            if (this.context.tmi().connected() && this.isJoined) {
                this.context.tmi().sendPrivMessage(this.getChannelName(), message);
                this.backoff.ResetIn(Duration.ofSeconds(30));
            } else {
                if (!isretry) {
                    try {
                        tv.phantombot.console.warn.println("Tried to send message before connecting to Twitch, trying again in 5 seconds...");
                        Thread.sleep(5000);
                        this.send(message, true);
                    } catch (InterruptedException ex2) {
                    }
                }
            }
        } catch (NotYetConnectedException ex) {
            if (!isretry) {
                try {
                    tv.phantombot.console.warn.println("Tried to send message before connecting to Twitch, trying again in 5 seconds...");
                    Thread.sleep(5000);
                    this.send(message, true);
                    return;
                } catch (InterruptedException ex2) {
                }
            }
            tv.phantombot.console.err.println("Failed to send message to Twitch [NotYetConnectedException]: " + ex.getMessage());
            tv.phantombot.console.err.printStackTrace(ex);
        } catch (Exception ex) {
            tv.phantombot.console.err.println("Failed to send message to Twitch [" + ex.getClass().getSimpleName() + "]: " + ex.getMessage());
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }

    /**
     * Method that sends channel message.
     *
     * @param message
     */
    public void send(String message) {
        this.send(message, false);
    }

    /**
     * Method that will do the moderation check of the bot.
     */
    public void getModerationStatus() {
        this.setAllowSendMessages(false);
        this.context.tmi().sendRaw("PART #" + this.getChannelName());
        try {
            Thread.sleep(500);
        } catch (InterruptedException ex) {
        }
        this.context.tmi().sendRaw("JOIN #" + this.getChannelName());
    }

    /**
     * Method that handles reconnecting with Twitch.
     */
    public void reconnect() {
        // Do not try to send messages anymore.
        this.setAllowSendMessages(false);
        if (BotState.isExiting()) {
            return;
        }

        this.isJoined = false;

        if (this.reconnectLock.tryLock()) {
            try {
                if (!this.backoff.GetIsBackingOff()) {
                    this.backoff.CancelReset();
                    this.quitIRC();
                    tv.phantombot.console.out.println("Delaying next connection attempt to prevent spam, " + (this.backoff.GetNextInterval() / 1000) + " seconds...");
                    tv.phantombot.console.warn.println("Delaying next reconnect " + (this.backoff.GetNextInterval() / 1000) + " seconds...", true);
                    this.backoff.BackoffAsync(() -> {
                        this.context.tmi().reconnect();
                        ExecutorService.schedule(() -> {
                            if (!this.isJoined) {
                                tv.phantombot.console.warn.println("Failed to connect to TMI and join #" + this.getChannelName() + ", reconnecting...");
                                this.reconnect();
                            }
                        }, 15, TimeUnit.SECONDS);
                    });
                }
            } finally {
                this.reconnectLock.unlock();
            }
        }
    }

    @Override
    public void onNext(Message message) {
        if (this.isAllowedToSend) {
            if (!this.context.tmi().rateLimiter().isTokenAvailable()) {
                long time = Instant.now().until(this.context.tmi().rateLimiter().nextReset(), ChronoUnit.MILLIS);
                tv.phantombot.console.warn.println("Message limit of (" + this.context.tmi().rateLimiter().limit() + ") has been reached. Messages will be sent again in " + time + "ms");
            }

            this.context.tmi().rateLimiter().waitAndRun(() -> {
                this.send(message.getMessage());
                tv.phantombot.console.out.println("[CHAT] " + message.getMessage());
            });
        }

        if (Instant.now().isAfter(this.nextReminder)) {
            if ((!this.isAllowedToSend || this.context.twitchValidate().hasOAuthInconsistencies(this.context.channelName()))) {

                this.context.twitchValidate().checkOAuthInconsistencies(this.context.channelName());

                if (!this.isAllowedToSend) {
                    tv.phantombot.console.warn.println("WARNING: May not be a moderator");
                }
            }

            this.nextReminder = Instant.now().plusMillis(REMINDER_INTERVAL);
        }

        this.context.tmi().rateLimiter().waitAndRun(() -> {
            this.subscription.request(1);
        });
    }

    @Override
    public void onComplete() {
        this.close();
    }

    public void quitIRC() {
        this.context.tmi().shutdown();
    }

    /**
     * Method that stops everything for TwitchWSIRC, there's no going back after this.
     */
    @Override
    @SuppressWarnings("ConvertToTryWithResources")
    public void close() {
        // Kill the message queue.
        this.kill();

        this.quitIRC();

        super.close();
    }
}
