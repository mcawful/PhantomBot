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
 * Provider for Twitch Client Credentials Grant Flow (App Tokens)
 * 
 * @author gmt2001
 */
@Component
public class TwitchClientCredentialsFlow {
    private static final long REFRESH_INTERVAL = 900000L;
    private static final int DEFAULT_EXPIRE_TIME = 15000;
    private boolean timerStarted = false;
    private Instant lastRefresh = Instant.MIN;
    /**
     * The Client ID and Secret the last token was asked for with; a token for others is asked for even within 15 minutes
     */
    private String refreshedWith = null;
    private static final Duration minRefreshInterval = Duration.ofMinutes(15);
    private final CaselessProperties caselessProperties;
    private final TwitchTokenEndpoint tokenEndpoint;
    private final TaskScheduler taskScheduler;
    private final ObjectProvider<TwitchValidate> twitchValidateProvider;

    /**
     * Constructor; the refresh timer starts in {@link #start(String, String)}
     *
     * @param caselessProperties the bot's properties, which hold the token
     * @param tokenEndpoint asks Twitch for the token
     * @param taskScheduler runs the refresh timer
     * @param twitchValidateProvider provides the {@link TwitchValidate}, which is given each new token
     */
    TwitchClientCredentialsFlow(CaselessProperties caselessProperties, TwitchTokenEndpoint tokenEndpoint, TaskScheduler taskScheduler,
            ObjectProvider<TwitchValidate> twitchValidateProvider) {
        this.caselessProperties = caselessProperties;
        this.tokenEndpoint = tokenEndpoint;
        this.taskScheduler = taskScheduler;
        this.twitchValidateProvider = twitchValidateProvider;
    }

    public boolean refresh() {
        Transaction refreshTransaction = this.caselessProperties.startTransaction(Transaction.PRIORITY_NORMAL);
        return this.refreshToken(refreshTransaction);
    }

    public boolean checkAndRefreshToken() {
        return checkAndRefreshToken(false);
    }

    public boolean checkAndRefreshToken(boolean force) {
        Transaction refreshTransaction = this.caselessProperties.startTransaction(Transaction.PRIORITY_NORMAL);

        Calendar c = Calendar.getInstance(TimeZone.getTimeZone(ZoneOffset.UTC));
        c.setTimeInMillis(this.caselessProperties.getPropertyAsLong("appexpires", 0L));
        c.add(Calendar.MILLISECOND, -((int) REFRESH_INTERVAL) - 1000);
        if (!force && c.after(Calendar.getInstance(TimeZone.getTimeZone(ZoneOffset.UTC)))) {
            tv.phantombot.console.debug.println("app=f");
            return false;
        }

        tv.phantombot.console.debug.println("app=t");

        return this.refreshToken(refreshTransaction);
    }

    private synchronized boolean refreshToken(Transaction refreshTransaction) {
        boolean changed = this.refreshAppOAuth(refreshTransaction);

        if (changed) {
            refreshTransaction.commit();
            tv.phantombot.console.debug.println("Saved appoauth=" + this.caselessProperties.getProperty("appoauth") + " appexpires=" + this.caselessProperties.getProperty("appexpires"), "Saved new app");
            this.twitchValidateProvider.getObject().updateAppToken(this.caselessProperties.getProperty("appoauth"));
        }

        return changed;
    }

    /**
     * Starts the timer that refreshes the token every 15 minutes, if the application credentials are set; if the timer is running already,
     * refreshes the token now
     *
     * @param clientid the Client ID of the Twitch application
     * @param clientsecret the Client Secret of the Twitch application
     */
    public synchronized void start(String clientid, String clientsecret) {
        if (clientid != null && !clientid.isBlank() && clientsecret != null && !clientsecret.isBlank()) {
            if (this.timerStarted) {
                tv.phantombot.console.debug.println("timer exists");
                this.checkAndRefreshToken(true);
                return;
            }
            tv.phantombot.console.debug.println("starting timer");
            this.taskScheduler.scheduleAtFixedRate(this::checkAndRefreshToken, Instant.now().plusMillis(REFRESH_INTERVAL), Duration.ofMillis(REFRESH_INTERVAL));
            this.timerStarted = true;
        } else {
            tv.phantombot.console.debug.println("not starting");
        }
    }

    private boolean refreshAppOAuth(Transaction refreshTransaction) {
        boolean changed = false;
        String clientid = this.caselessProperties.getProperty("clientid");
        String clientsecret = this.caselessProperties.getProperty("clientsecret");
        String credentials = clientid + ":" + clientsecret;
        boolean minExpired = this.lastRefresh.plus(minRefreshInterval).isBefore(Instant.now()) || !credentials.equals(this.refreshedWith);
        if (minExpired) {
            JSONObject result = this.tokenEndpoint.clientCredentials(clientid, clientsecret);

            if (result.has("error")) {
                tv.phantombot.console.err.println(result.toString());
            } else if (!result.has("access_token")) {
                tv.phantombot.console.err.println("Failed to refresh App OAuth, Token was missing: " + TwitchTokenEndpoint.withoutTokens(result));
            } else {
                Calendar c = Calendar.getInstance(TimeZone.getTimeZone(ZoneOffset.UTC));
                c.add(Calendar.SECOND, result.optInt("expires_in", DEFAULT_EXPIRE_TIME));
                refreshTransaction.setProperty("appoauth", "oauth:" + result.getString("access_token"));
                refreshTransaction.setProperty("appexpires", c.getTimeInMillis() + "");
                this.lastRefresh = Instant.now();
                this.refreshedWith = credentials;

                tv.phantombot.console.out.println("Refreshed the app token");
                tv.phantombot.console.debug.println("New appoauth=" + result.getString("access_token") + " appexpires=" + c.getTimeInMillis() + "", "Got new appoauth");
                changed = true;
            }
        } else {
            tv.phantombot.console.debug.println("skipped refresh " + (minExpired ? "t" : "f"));
        }

        return changed;
    }
}
