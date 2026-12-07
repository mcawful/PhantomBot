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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.config.ConfigurationManager;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.twitch.helix.Helix;

/**
 * Refreshes the Twitch tokens at startup, starts the timers that keep them fresh, and validates them
 *
 * @author mcawful
 */
@Component
public final class TwitchAuthService {

    private final TwitchClientCredentialsFlow appFlow;
    private final TwitchAuthorizationCodeFlow authFlow;
    private final BotIdentity botIdentity;
    private final CaselessProperties caselessProperties;
    private final ObjectProvider<Helix> helixProvider;
    private final ObjectProvider<TwitchValidate> twitchValidateProvider;

    /**
     * Constructor
     *
     * @param appFlow the {@link TwitchClientCredentialsFlow}
     * @param authFlow the {@link TwitchAuthorizationCodeFlow}
     * @param botIdentity the {@link BotIdentity}
     * @param caselessProperties the {@link CaselessProperties}
     * @param helixProvider provides the {@link Helix}
     * @param twitchValidateProvider provides the {@link TwitchValidate}
     */
    TwitchAuthService(TwitchClientCredentialsFlow appFlow, TwitchAuthorizationCodeFlow authFlow, BotIdentity botIdentity,
            CaselessProperties caselessProperties, ObjectProvider<Helix> helixProvider, ObjectProvider<TwitchValidate> twitchValidateProvider) {
        this.appFlow = appFlow;
        this.authFlow = authFlow;
        this.botIdentity = botIdentity;
        this.caselessProperties = caselessProperties;
        this.helixProvider = helixProvider;
        this.twitchValidateProvider = twitchValidateProvider;
    }

    /**
     * Refreshes the user tokens if they are about to expire and the app token in any case, and starts the timers that refresh
     * them, if the application credentials are set
     * <p>
     * Reloads the configuration if a user token was refreshed
     */
    public void start() {
        tv.phantombot.console.debug.println("Check and refresh User tokens");
        this.authFlow.start(this.caselessProperties.getProperty("clientid"), this.caselessProperties.getProperty("clientsecret"));
        boolean authflowrefreshed = this.authFlow.checkAndRefreshTokens();
        tv.phantombot.console.debug.println("Check and refresh App token");
        this.appFlow.start(this.caselessProperties.getProperty("clientid"), this.caselessProperties.getProperty("clientsecret"));
        this.appFlow.checkAndRefreshToken(true);
        if (authflowrefreshed) {
            tv.phantombot.console.debug.println("Reload configuration");
            ConfigurationManager.getConfiguration();
        }
    }

    /**
     * Gives the broadcaster token to {@link Helix} and validates each token that is set
     */
    public void validateOAuth() {
        if (!this.caselessProperties.getProperty("apioauth", "").isEmpty()) {
            tv.phantombot.console.debug.println("Validate API OAuth");
            this.helixProvider.getObject().setOAuth(this.caselessProperties.getProperty("apioauth", ""));
            this.twitchValidateProvider.getObject().validateAPI(this.caselessProperties.getProperty("apioauth", ""), "API (apioauth)");
        }

        if (!this.caselessProperties.getProperty("oauth", "").isEmpty()) {
            /* Validate the chat OAUTH token. */
            tv.phantombot.console.debug.println("Validate Chat OAuth");
            this.twitchValidateProvider.getObject().validateChat(this.caselessProperties.getProperty("oauth"), "CHAT (oauth)");

            this.twitchValidateProvider.getObject().checkOAuthInconsistencies(this.botIdentity.getChannelName());
        }

        if (!this.caselessProperties.getProperty("appoauth", "").isEmpty()) {
            /* Validate the chat OAUTH token. */
            tv.phantombot.console.debug.println("Validate App OAuth");
            this.twitchValidateProvider.getObject().validateApp(this.caselessProperties.getProperty("appoauth"), "APP (appoauth)");
        }
    }

    /**
     * Returns the flow that refreshes the bot and broadcaster tokens
     *
     * @return the {@link TwitchAuthorizationCodeFlow}
     */
    public TwitchAuthorizationCodeFlow getAuthFlow() {
        return this.authFlow;
    }

    /**
     * Returns the flow that refreshes the app token
     *
     * @return the {@link TwitchClientCredentialsFlow}
     */
    public TwitchClientCredentialsFlow getAppFlow() {
        return this.appFlow;
    }
}
