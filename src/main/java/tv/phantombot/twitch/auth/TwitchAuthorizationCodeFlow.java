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
package tv.phantombot.twitch.auth;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.util.TimeZone;

import org.json.JSONObject;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.config.CaselessProperties.Transaction;

/**
 * Provider for Twitch Authorization Code Grant Flow (User Tokens): refreshes the bot and broadcaster tokens
 *
 * @author gmt2001
 */
@Component
public final class TwitchAuthorizationCodeFlow {

    private static final long REFRESH_INTERVAL = 900000L;
    private static final int DEFAULT_EXPIRE_TIME = 15000;
    private boolean timerStarted = false;
    private Instant lastBotRefresh = Instant.MIN;
    private Instant lastBroadcasterRefresh = Instant.MIN;
    private static final Duration minRefreshInterval = Duration.ofMinutes(15);
    private final CaselessProperties caselessProperties;
    private final TwitchTokenEndpoint tokenEndpoint;
    private final TaskScheduler taskScheduler;
    private final ObjectProvider<TwitchValidate> twitchValidateProvider;

    /**
     * Constructor; the refresh timer starts in {@link #start(String, String)}
     *
     * @param caselessProperties the bot's properties, which hold the tokens
     * @param tokenEndpoint asks Twitch for the tokens
     * @param taskScheduler runs the refresh timer
     * @param twitchValidateProvider provides the {@link TwitchValidate}, which is given each new token
     */
    TwitchAuthorizationCodeFlow(CaselessProperties caselessProperties, TwitchTokenEndpoint tokenEndpoint, TaskScheduler taskScheduler,
            ObjectProvider<TwitchValidate> twitchValidateProvider) {
        this.caselessProperties = caselessProperties;
        this.tokenEndpoint = tokenEndpoint;
        this.taskScheduler = taskScheduler;
        this.twitchValidateProvider = twitchValidateProvider;
    }

    public boolean refresh() {
        return this.refresh(true, true);
    }

    public boolean refresh(boolean shouldRefreshBot, boolean shouldRefreshAPI) {
        Transaction refreshTransaction = this.caselessProperties.startTransaction(Transaction.PRIORITY_NORMAL);
        return this.refreshTokens(refreshTransaction, shouldRefreshBot, shouldRefreshAPI);
    }

    public boolean checkAndRefreshTokens() {
        Transaction refreshTransaction = this.caselessProperties.startTransaction(Transaction.PRIORITY_NORMAL);
        boolean bot = false;
        boolean api = false;

        Calendar c = Calendar.getInstance(TimeZone.getTimeZone(ZoneOffset.UTC));
        c.setTimeInMillis(this.caselessProperties.getPropertyAsLong("oauthexpires", 0L));
        c.add(Calendar.MILLISECOND, -((int) REFRESH_INTERVAL) - 1000);
        if (c.before(Calendar.getInstance(TimeZone.getTimeZone(ZoneOffset.UTC)))) {
            bot = true;
        }

        c = Calendar.getInstance(TimeZone.getTimeZone(ZoneOffset.UTC));
        c.setTimeInMillis(this.caselessProperties.getPropertyAsLong("apiexpires", 0L));
        c.add(Calendar.MILLISECOND, -((int) REFRESH_INTERVAL) - 1000);
        if (c.before(Calendar.getInstance(TimeZone.getTimeZone(ZoneOffset.UTC)))) {
            api = true;
        }

        tv.phantombot.console.debug.println("bot=" + (bot ? "t" : "f") + "; api=" + (api ? "t" : "f"));

        return this.refreshTokens(refreshTransaction, bot, api);
    }

    private synchronized boolean refreshTokens(Transaction refreshTransaction, boolean bot, boolean api) {
        boolean changed = false;
        if (bot) {
            boolean botchanged = this.refreshBotOAuth(refreshTransaction);
            changed = changed || botchanged;
        }

        if (api) {
            boolean apichanged = this.refreshAPIOAuth(refreshTransaction);
            changed = changed || apichanged;
        }

        if (changed) {
            refreshTransaction.commit();
            tv.phantombot.console.debug.println("Saved oauth=" + this.caselessProperties.getProperty("oauth") + " refresh=" + this.caselessProperties.getProperty("refresh") + " oauthexpires=" + this.caselessProperties.getProperty("oauthexpires"), "Saved new oauth");
            tv.phantombot.console.debug.println("Saved apioauth=" + this.caselessProperties.getProperty("apioauth") + " apirefresh=" + this.caselessProperties.getProperty("apirefresh") + " apiexpires=" + this.caselessProperties.getProperty("apiexpires"), "Saved new apioauth");
            this.twitchValidateProvider.getObject().updateChatToken(this.caselessProperties.getProperty("oauth"));
            this.twitchValidateProvider.getObject().updateAPIToken(this.caselessProperties.getProperty("apioauth"));
        }

        return changed;
    }

    private boolean refreshBotOAuth(Transaction refreshTransaction) {
        boolean changed = false;
        boolean minExpired = this.lastBotRefresh.plus(minRefreshInterval).isBefore(Instant.now());
        if (minExpired && this.caselessProperties.containsKey("refresh") && !this.caselessProperties.getProperty("refresh").isBlank()) {
            JSONObject result = this.tokenEndpoint.refreshToken(this.caselessProperties.getProperty("clientid"), this.caselessProperties.getProperty("clientsecret"),
                    this.caselessProperties.getProperty("refresh"));

            if (result.has("error")) {
                tv.phantombot.console.err.println(result.toString());
            } else if (!result.has("access_token") || !result.has("refresh_token")) {
                tv.phantombot.console.err.println("Failed to refresh Chat (Bot) OAuth, Token or Refresh was missing: " + TwitchTokenEndpoint.withoutTokens(result));
            } else {
                Calendar c = Calendar.getInstance(TimeZone.getTimeZone(ZoneOffset.UTC));
                c.add(Calendar.SECOND, result.optInt("expires_in", DEFAULT_EXPIRE_TIME));
                refreshTransaction.setProperty("oauth", "oauth:" + result.getString("access_token"));
                refreshTransaction.setProperty("refresh", result.getString("refresh_token"));
                refreshTransaction.setProperty("oauthexpires", c.getTimeInMillis() + "");
                this.lastBotRefresh = Instant.now();

                tv.phantombot.console.out.println("Refreshed the bot token");
                tv.phantombot.console.debug.println("New oauth=" + result.getString("access_token") + " refresh=" + result.getString("refresh_token") + " oauthexpires=" + c.getTimeInMillis() + "", "Got new oauth");
                changed = true;
            }
        } else {
            tv.phantombot.console.debug.println("skipped refresh " + (this.caselessProperties.containsKey("refresh") ? "t" : "f")
                    + (this.caselessProperties.containsKey("refresh") && !this.caselessProperties.getProperty("refresh").isBlank() ? "t" : "f")
                    + (minExpired ? "t" : "f"));
        }

        return changed;
    }

    private boolean refreshAPIOAuth(Transaction refreshTransaction) {
        boolean changed = false;
        boolean minExpired = this.lastBroadcasterRefresh.plus(minRefreshInterval).isBefore(Instant.now());
        if (minExpired && this.caselessProperties.containsKey("apirefresh") && !this.caselessProperties.getProperty("apirefresh").isBlank()) {
            JSONObject result = this.tokenEndpoint.refreshToken(this.caselessProperties.getProperty("clientid"), this.caselessProperties.getProperty("clientsecret"),
                    this.caselessProperties.getProperty("apirefresh"));

            if (result.has("error")) {
                tv.phantombot.console.err.println(result.toString());
            } else if (!result.has("access_token") || !result.has("refresh_token")) {
                tv.phantombot.console.err.println("Failed to refresh API (Caster) OAuth, Token or Refresh was missing: " + TwitchTokenEndpoint.withoutTokens(result));
            } else {
                Calendar c = Calendar.getInstance(TimeZone.getTimeZone(ZoneOffset.UTC));
                c.add(Calendar.SECOND, result.optInt("expires_in", DEFAULT_EXPIRE_TIME));
                refreshTransaction.setProperty("apioauth", "oauth:" + result.getString("access_token"));
                refreshTransaction.setProperty("apirefresh", result.getString("refresh_token"));
                refreshTransaction.setProperty("apiexpires", c.getTimeInMillis() + "");
                this.lastBroadcasterRefresh = Instant.now();

                tv.phantombot.console.out.println("Refreshed the broadcaster token");
                tv.phantombot.console.debug.println("New apioauth=" + result.getString("access_token") + " apirefresh=" + result.getString("refresh_token") + " apiexpires=" + c.getTimeInMillis() + "", "Got new apioauth");
                changed = true;
            }
        } else {
            tv.phantombot.console.debug.println("skipped refresh " + (this.caselessProperties.containsKey("apirefresh") ? "t" : "f")
                    + (this.caselessProperties.containsKey("apirefresh") && !this.caselessProperties.getProperty("apirefresh").isBlank() ? "t" : "f")
                    + (minExpired ? "t" : "f"));
        }

        return changed;
    }

    /**
     * Starts the timer that refreshes the tokens every 15 minutes, if the application credentials are set and it is not running yet
     *
     * @param clientid the Client ID of the Twitch application
     * @param clientsecret the Client Secret of the Twitch application
     */
    public synchronized void start(String clientid, String clientsecret) {
        if (this.timerStarted) {
            tv.phantombot.console.debug.println("timer exists");
            return;
        }

        if (clientid != null && !clientid.isBlank() && clientsecret != null && !clientsecret.isBlank()) {
            tv.phantombot.console.debug.println("starting timer");
            this.taskScheduler.scheduleAtFixedRate(this::checkAndRefreshTokens, Instant.now().plusMillis(REFRESH_INTERVAL), Duration.ofMillis(REFRESH_INTERVAL));
            this.timerStarted = true;
        } else {
            tv.phantombot.console.debug.println("not starting");
        }
    }
}
