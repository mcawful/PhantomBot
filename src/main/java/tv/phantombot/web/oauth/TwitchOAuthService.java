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
package tv.phantombot.web.oauth;

import java.nio.charset.Charset;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import org.json.JSONObject;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import io.netty.handler.codec.http.QueryStringDecoder;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.config.CaselessProperties.Transaction;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.twitch.TwitchOAuthReauthorizedEvent;
import tv.phantombot.twitch.auth.TwitchAuthorizationCodeFlow;
import tv.phantombot.twitch.auth.TwitchClientCredentialsFlow;
import tv.phantombot.twitch.auth.TwitchTokenEndpoint;
import tv.phantombot.twitch.auth.TwitchValidate;
import tv.phantombot.twitch.tmi.ChatConnectionService;
import tv.phantombot.web.security.CredentialsService;

/**
 * Carries out the actions of the OAuth pages: checking and saving the Client ID and Secret of the bot's Twitch application, replacing the
 * broadcaster token, and storing the bot or broadcaster token Twitch gives for an authorization code
 * <p>
 * Each action answers with the text the OAuth page reads: the Client ID, the new broadcaster token, {@code false}, or {@code false|} and the
 * reason
 *
 * @author mcawful
 */
@Component
public class TwitchOAuthService {

    /**
     * The lifetime, in seconds, of a token whose answer does not say
     */
    private static final int DEFAULT_EXPIRE_TIME = 15000;
    private final CaselessProperties caselessProperties;
    private final CredentialsService credentials;
    private final TwitchTokenEndpoint tokenEndpoint;
    private final TwitchAuthorizationCodeFlow authFlow;
    private final TwitchClientCredentialsFlow appFlow;
    private final ObjectProvider<TwitchValidate> twitchValidateProvider;
    private final ObjectProvider<ChatConnectionService> chatConnectionProvider;
    private final EventBus eventBus;

    /**
     * Constructor
     *
     * @param caselessProperties the bot's properties, which hold the Client ID, the Secret and the tokens
     * @param credentials holds the broadcaster token
     * @param tokenEndpoint asks Twitch for the tokens
     * @param authFlow refreshes the bot and broadcaster tokens
     * @param appFlow refreshes the app token
     * @param twitchValidateProvider provides the {@link TwitchValidate}, which is given each new token
     * @param chatConnectionProvider provides the chat connection, which is opened again with a new bot token
     * @param eventBus sends the event that a token was authorized
     */
    TwitchOAuthService(CaselessProperties caselessProperties, CredentialsService credentials, TwitchTokenEndpoint tokenEndpoint,
            TwitchAuthorizationCodeFlow authFlow, TwitchClientCredentialsFlow appFlow, ObjectProvider<TwitchValidate> twitchValidateProvider,
            ObjectProvider<ChatConnectionService> chatConnectionProvider, EventBus eventBus) {
        this.caselessProperties = caselessProperties;
        this.credentials = credentials;
        this.tokenEndpoint = tokenEndpoint;
        this.authFlow = authFlow;
        this.appFlow = appFlow;
        this.twitchValidateProvider = twitchValidateProvider;
        this.chatConnectionProvider = chatConnectionProvider;
        this.eventBus = eventBus;
    }

    /**
     * Tells whether the Client ID and Secret are saved
     *
     * @return the Client ID; {@code false} if either is missing
     */
    public String checkIdSecret() {
        /**
         * @botproperty clientid - The Twitch Developer Application Client ID
         * @botpropertycatsort clientid 20 20 Twitch
         */
        /**
         * @botproperty clientsecret - The Twitch Developer Application Client Secret
         * @botpropertycatsort clientsecret 30 20 Twitch
         */
        String data;
        if (this.hasIdAndSecret()) {
            data = this.caselessProperties.getProperty("clientid");
        } else {
            tv.phantombot.console.debug.println("missing id or secret");
            data = "false";
        }

        tv.phantombot.console.debug.println(data);
        return data;
    }

    /**
     * Replaces the broadcaster token
     *
     * @return the new token
     */
    public String resetBroadcasterToken() {
        return this.credentials.rotateBroadcasterToken();
    }

    /**
     * Saves the Client ID and Secret, and starts the timers that refresh the tokens
     * <p>
     * Both are saved trimmed, the Secret without what comes before a dot or from {@code New} on, as a copy from the Twitch console may hold
     *
     * @param body the form with {@code clientid} and {@code clientsecret}
     * @return the Client ID as sent; {@code false} if either is missing or blank
     */
    public String saveIdSecret(byte[] body) {
        Map<String, List<String>> parameters = parameters(body);
        String data;
        if (!parameters.containsKey("clientid") || !parameters.containsKey("clientsecret") || parameters.get("clientid").get(0).isBlank()
                || parameters.get("clientsecret").get(0).isBlank()) {
            tv.phantombot.console.debug.println("missing parameter");
            tv.phantombot.console.debug.println(!parameters.containsKey("clientid") + " " + !parameters.containsKey("clientsecret"));
            try {
                tv.phantombot.console.debug.println(parameters.get("clientid").get(0).isBlank() + " " + parameters.get("clientsecret").get(0).isBlank());
            } catch (NullPointerException ex) {
            }
            data = "false";
        } else {
            String secret = parameters.get("clientsecret").get(0);
            if (secret.contains(".")) {
                secret = secret.substring(secret.indexOf(".") + 1);
            }
            if (secret.contains("New")) {
                secret = secret.substring(0, secret.indexOf("New"));
            }
            Transaction newTransaction = this.caselessProperties.startTransaction(Transaction.PRIORITY_HIGH);
            newTransaction.setProperty("clientid", parameters.get("clientid").get(0).trim());
            newTransaction.setProperty("clientsecret", secret.trim());
            newTransaction.commit();
            data = parameters.get("clientid").get(0);
            this.authFlow.start(this.caselessProperties.getProperty("clientid"), this.caselessProperties.getProperty("clientsecret"));
            this.appFlow.start(this.caselessProperties.getProperty("clientid"), this.caselessProperties.getProperty("clientsecret"));
        }

        tv.phantombot.console.debug.println(data, "Try save idsecret");
        return data;
    }

    /**
     * Asks Twitch for the bot or broadcaster token of an authorization code and stores it; then gives the new tokens to
     * {@link TwitchValidate}, opens the chat connection again and sends a {@link TwitchOAuthReauthorizedEvent}. A new broadcaster token
     * also replaces the broadcaster token of the broadcaster page
     *
     * @param body the form with {@code code}, {@code type} ({@code bot} or {@code broadcaster}) and {@code redirect_uri}
     * @param broadcasterPage {@code true} for the broadcaster page, which only authorizes the broadcaster
     * @return the Client ID; {@code false|invalid input} without a complete form or without a saved Client ID and Secret; {@code false|} and
     * Twitch's reason if Twitch refused
     */
    public String authorize(byte[] body, boolean broadcasterPage) {
        Map<String, List<String>> parameters = parameters(body);
        String data;
        if (!parameters.containsKey("code") || !parameters.containsKey("type") || !parameters.containsKey("redirect_uri")
                || parameters.get("code").get(0).isBlank() || parameters.get("redirect_uri").get(0).isBlank()
                || (!parameters.get("type").get(0).equals("bot") && !parameters.get("type").get(0).equals("broadcaster"))
                || (broadcasterPage && !parameters.get("type").get(0).equals("broadcaster"))
                || !this.hasIdAndSecret()) {
            tv.phantombot.console.debug.println("invalid parameter");
            tv.phantombot.console.debug.println(!parameters.containsKey("code") + " " + !parameters.containsKey("type") + " " + !parameters.containsKey("redirect_uri")
                    + " " + (this.caselessProperties.getProperty("clientsecret") == null) + " " + (this.caselessProperties.getProperty("clientid") == null));
            try {
                tv.phantombot.console.debug.println(parameters.get("code").get(0).isBlank() + " " + parameters.get("type").get(0).isBlank() + " " + parameters.get("redirect_uri").get(0).isBlank()
                        + " " + (!parameters.get("type").get(0).equals("bot") && !parameters.get("type").get(0).equals("broadcaster"))
                        + " " + this.caselessProperties.getProperty("clientid").isBlank()
                        + " " + this.caselessProperties.getProperty("clientsecret").isBlank());
            } catch (NullPointerException ex) {
            }
            data = "false|invalid input";
        } else {
            boolean bot = parameters.get("type").get(0).equals("bot");
            JSONObject result = this.tokenEndpoint.authorizationCode(this.caselessProperties.getProperty("clientid"), this.caselessProperties.getProperty("clientsecret"),
                    parameters.get("code").get(0), parameters.get("redirect_uri").get(0));
            if (result.has("error")) {
                data = "false|" + result.getString("message");
                tv.phantombot.console.err.println(result.toString());
            } else if (!result.has("access_token") || !result.has("refresh_token")) {
                data = "false|invalidJSONResponse" + TwitchTokenEndpoint.withoutTokens(result);
                tv.phantombot.console.err.println(TwitchTokenEndpoint.withoutTokens(result));
            } else {
                Transaction newTransaction = this.caselessProperties.startTransaction(Transaction.PRIORITY_HIGH);
                Calendar c = Calendar.getInstance(TimeZone.getTimeZone(ZoneOffset.UTC));
                c.add(Calendar.SECOND, result.optInt("expires_in", DEFAULT_EXPIRE_TIME));
                newTransaction.setProperty((bot ? "" : "api") + "oauth", "oauth:" + result.getString("access_token"));
                newTransaction.setProperty((bot ? "" : "api") + "refresh", result.getString("refresh_token"));
                newTransaction.setProperty((bot ? "oauth" : "api") + "expires", c.getTimeInMillis() + "");

                if (!bot) {
                    this.credentials.rotateBroadcasterToken();
                }

                if (bot) {
                    tv.phantombot.console.debug.println("New oauth=" + result.getString("access_token") + " refresh=" + result.getString("refresh_token") + " oauthexpires=" + c.getTimeInMillis() + "", "New oauth");
                } else {
                    tv.phantombot.console.debug.println("New apioauth=" + result.getString("access_token") + " apirefresh=" + result.getString("refresh_token") + " apiexpires=" + c.getTimeInMillis() + "", "New apioauth");
                }

                newTransaction.commit();
                this.twitchValidateProvider.getObject().updateChatToken(this.caselessProperties.getProperty("oauth"));
                this.twitchValidateProvider.getObject().updateAPIToken(this.caselessProperties.getProperty("apioauth"));
                this.chatConnectionProvider.getObject().reconnect();

                this.eventBus.postAsync(new TwitchOAuthReauthorizedEvent(!bot));

                if (bot) {
                    tv.phantombot.console.debug.println("Saved oauth=" + this.caselessProperties.getProperty("oauth") + " refresh=" + this.caselessProperties.getProperty("refresh") + " oauthexpires=" + this.caselessProperties.getProperty("oauthexpires"), "Saved oauth");
                } else {
                    tv.phantombot.console.debug.println("Saved apioauth=" + this.caselessProperties.getProperty("apioauth") + " apirefresh=" + this.caselessProperties.getProperty("apirefresh") + " apiexpires=" + this.caselessProperties.getProperty("apiexpires"), "Saved apioauth");
                }
                data = this.caselessProperties.getProperty("clientid");
            }
        }

        tv.phantombot.console.debug.println(data, "Try save oauth");
        return data;
    }

    /**
     * Tells whether the Client ID and Secret are both set
     *
     * @return {@code true} if neither is missing or blank
     */
    private boolean hasIdAndSecret() {
        return this.caselessProperties.getProperty("clientid") != null && !this.caselessProperties.getProperty("clientid").isBlank()
                && this.caselessProperties.getProperty("clientsecret") != null && !this.caselessProperties.getProperty("clientsecret").isBlank();
    }

    /**
     * Reads a form
     *
     * @param body the form
     * @return the fields
     */
    private static Map<String, List<String>> parameters(byte[] body) {
        return new QueryStringDecoder(new String(body, Charset.defaultCharset()), false).parameters();
    }
}
