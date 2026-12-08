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
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;
import org.springframework.stereotype.Component;

import tv.phantombot.scheduling.ExecutorService;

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
    private static final Duration minRefreshInterval = Duration.ofMinutes(15);
    private final TwitchTokenEndpoint tokenEndpoint;

    /**
     * Constructor; the refresh timer starts in {@link #start(String, String)}
     *
     * @param tokenEndpoint asks Twitch for the token
     */
    TwitchClientCredentialsFlow(TwitchTokenEndpoint tokenEndpoint) {
        this.tokenEndpoint = tokenEndpoint;
    }

    public boolean refresh() {
        Transaction refreshTransaction = CaselessProperties.instance().startTransaction(Transaction.PRIORITY_NORMAL);
        return this.refreshToken(refreshTransaction);
    }

    public boolean checkAndRefreshToken() {
        return checkAndRefreshToken(false);
    }

    public boolean checkAndRefreshToken(boolean force) {
        Transaction refreshTransaction = CaselessProperties.instance().startTransaction(Transaction.PRIORITY_NORMAL);

        Calendar c = Calendar.getInstance(TimeZone.getTimeZone(ZoneOffset.UTC));
        c.setTimeInMillis(CaselessProperties.instance().getPropertyAsLong("appexpires", 0L));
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
            tv.phantombot.console.debug.println("Saved appoauth=" + CaselessProperties.instance().getProperty("appoauth") + " appexpires=" + CaselessProperties.instance().getProperty("appexpires"), "Saved new app");
            TwitchValidate.instance().updateAppToken(CaselessProperties.instance().getProperty("appoauth"));
        }

        return changed;
    }

    /**
     * Starts the timer that refreshes the token, if the application credentials are set; if the timer is running already,
     * refreshes the token now
     *
     * @param clientid the Client ID of the Twitch application
     * @param clientsecret the Client Secret of the Twitch application
     */
    synchronized void start(String clientid, String clientsecret) {
        if (clientid != null && !clientid.isBlank() && clientsecret != null && !clientsecret.isBlank()) {
            if (this.timerStarted) {
                tv.phantombot.console.debug.println("timer exists");
                this.checkAndRefreshToken(true);
                return;
            }
            tv.phantombot.console.debug.println("starting timer");
            ExecutorService.scheduleAtFixedRate(() -> {
                checkAndRefreshToken();
            }, REFRESH_INTERVAL, REFRESH_INTERVAL, TimeUnit.MILLISECONDS);
            this.timerStarted = true;
        } else {
            tv.phantombot.console.debug.println("not starting");
        }
    }

    private boolean refreshAppOAuth(Transaction refreshTransaction) {
        boolean changed = false;
        boolean minExpired = this.lastRefresh.plus(minRefreshInterval).isBefore(Instant.now());
        if (minExpired) {
            JSONObject result = this.tokenEndpoint.clientCredentials(CaselessProperties.instance().getProperty("clientid"),
                    CaselessProperties.instance().getProperty("clientsecret"));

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
