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
package tv.phantombot.console.commands;

import java.util.List;

import org.json.JSONObject;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tv.phantombot.app.BotExit;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.config.CaselessProperties.Transaction;
import tv.phantombot.integrations.social.SocialPlatform;
import tv.phantombot.integrations.social.SocialPlatformRegistry;
import tv.phantombot.integrations.social.SocialPostResult;
import tv.phantombot.net.http.HttpClient;
import tv.phantombot.net.http.HttpClientResponse;
import tv.phantombot.net.http.URIUtil;
import tv.phantombot.web.panel.user.ConfigLogins;

/**
 * Console commands that ask for settings on the console, save them and stop the bot
 *
 * @author mcawful
 */
@Component
final class SetupConsoleCommands implements ConsoleCommand {

    /**
     * The commands this bean runs
     */
    static final List<String> NAMES = List.of("mysqlsetup", "streamlabssetup", "tipeeestreamsetup", "panelsetup", "ytsetup", "blueskysetup");

    private Transaction transaction = null;
    private final CaselessProperties caselessProperties;
    private final ObjectProvider<SocialPlatformRegistry> socialPlatformRegistryProvider;

    /**
     * Constructor
     *
     * @param caselessProperties the {@link CaselessProperties}
     * @param socialPlatformRegistryProvider provides the {@link SocialPlatformRegistry}
     */
    SetupConsoleCommands(CaselessProperties caselessProperties, ObjectProvider<SocialPlatformRegistry> socialPlatformRegistryProvider) {
        this.caselessProperties = caselessProperties;
        this.socialPlatformRegistryProvider = socialPlatformRegistryProvider;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<String> names() {
        return NAMES;
    }

    /**
     * Starts a new transaction if none is setup
     */
    private void startTransaction() {
        if (transaction == null || transaction.isCommitted()) {
            transaction = this.caselessProperties.startTransaction(Transaction.PRIORITY_MAX);
        }
    }

    /**
     * Finishes previously started transaction.
     * Saving the settings, informing the user
     * and shutting down the bot
     */
    private void finishTransaction() {
        transaction.commit();
        tv.phantombot.console.out.println("");
        tv.phantombot.console.out.println("Changes have been saved, now exiting PhantomBot.");
        tv.phantombot.console.out.println("");
        BotExit.ok();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @SuppressWarnings({ "removal" })
    public void run(String message, String arguments, String[] argument) {
        /**
         * @consolecommand mysqlsetup - Sets up MySQL.
         */
        if (message.equalsIgnoreCase("mysqlsetup")) {
            startTransaction();
            System.out.println("");
            System.out.println("PhantomBot MySQL setup.");
            System.out.println("");

            System.out.print("Please enter your MySQL host name: ");
            String mySqlHost = tv.phantombot.console.in.readLineNotLogged().trim();
            transaction.setProperty("mysqlhost", mySqlHost);

            System.out.print("Please enter your MySQL port: ");
            String mySqlPort = tv.phantombot.console.in.readLineNotLogged().trim();
            transaction.setProperty("mysqlport", mySqlPort);

            System.out.print("Please enter your MySQL db name: ");
            String mySqlName = tv.phantombot.console.in.readLineNotLogged().trim();
            transaction.setProperty("mysqlname", mySqlName);

            System.out.print("Please enter a username for MySQL: ");
            String mySqlUser = tv.phantombot.console.in.readLineNotLogged().trim();
            transaction.setProperty("mysqluser", mySqlUser);

            System.out.print("Please enter a password for MySQL: ");
            String mySqlPass = tv.phantombot.console.in.readLineNotLogged().trim();
            transaction.setProperty("mysqlpass", mySqlPass);

            String dataStoreType = "MySQLStore";
            transaction.setProperty("datastore", dataStoreType);

            tv.phantombot.console.out.println("PhantomBot MySQL setup done, PhantomBot will exit.");
            finishTransaction();
            return;
        }

        /**
         * @consolecommand streamlabssetup - Sets up StreamLabs.
         */
        if (message.equalsIgnoreCase("streamlabssetup")) {
            System.out.println("");
            System.out.println("PhantomBot StreamLabs setup.");
            System.out.println("");

            System.out.println("Please register an application with StreamLabs");
            System.out
                    .println("Instructions are available at https://dev.streamlabs.com/docs/register-your-application");
            System.out.println("Make sure you whitelist the broadcaster");
            System.out.println("You should set the Redirect URI to: http://localhost");

            System.out.println("");
            System.out.print(
                    "From the StreamLabs Application Settings page, please paste or enter your StreamLabs Client ID: ");
            String twitchAlertsClientId = tv.phantombot.console.in.readLineNotLogged().trim();

            System.out.println("");
            System.out.print(
                    "From the StreamLabs Application Settings page, please paste or enter your StreamLabs Client Secret: ");
            String twitchAlertsClientSecret = tv.phantombot.console.in.readLineNotLogged().trim();

            System.out.println("");
            System.out.print(
                    "From the StreamLabs Application Settings page, please paste or enter your StreamLabs Redirect URI: ");
            String twitchAlertsRedirectURI = tv.phantombot.console.in.readLineNotLogged().trim();

            System.out.println("");
            System.out.println("Use this link to authorize to the account you want to read donations from");
            System.out.println(
                    "NOTE: It is normal to see either a blank page, or a browser 'Can not connect' page after approving the authorization");
            System.out.println("");
            System.out.println("https://www.streamlabs.com/api/v1.0/authorize?client_id=" + twitchAlertsClientId
                    + "&redirect_uri=" + twitchAlertsRedirectURI + "&response_type=code&scope=donations.read");
            System.out.println("");
            System.out.println(
                    "Please paste or enter the access code from the URL in your browser's address bar. You can also just paste the entire URL: ");
            String twitchAlertsKickback = tv.phantombot.console.in.readLineNotLogged().trim();

            if (twitchAlertsKickback.contains("code=")) {
                twitchAlertsKickback = twitchAlertsKickback.substring(twitchAlertsKickback.indexOf("code=") + 5);
            }

            if (twitchAlertsKickback.contains("&")) {
                twitchAlertsKickback = twitchAlertsKickback.substring(0, twitchAlertsKickback.indexOf('&'));
            }

            HttpClientResponse res = HttpClient.post(URIUtil.create("https://streamlabs.com/api/v1.0/token"),
                    "grant_type=authorization_code&client_id=" + twitchAlertsClientId + "&client_secret="
                            + twitchAlertsClientSecret
                            + "&redirect_uri=" + twitchAlertsRedirectURI + "&code=" + twitchAlertsKickback);

            if (res.hasException()) {
                System.out.println("PhantomBot StreamLabs setup failed");
                System.err.println(res.exception().getClass().getSimpleName() + ": " + res.exception().getMessage());
            } else if (res.responseCode().code() < 400) {
                JSONObject j = new JSONObject(res.responseBody());
                String twitchAlertsKey = j.getString("access_token");
                startTransaction();
                transaction.setProperty("twitchalertskey", twitchAlertsKey);

                System.out.println("PhantomBot StreamLabs setup done, PhantomBot will exit.");
                finishTransaction();
            } else if (res.responseCode().code() == 400) {
                JSONObject e = new JSONObject(res.responseBody());
                System.out.println("PhantomBot StreamLabs setup failed");
                System.err.println(e.getString("error"));
                System.err.println(e.optString("error_description", "no error description"));
                System.err.println(e.optString("message", "no message"));
            } else {
                System.out.println("PhantomBot StreamLabs setup failed");
                System.err.println(res.responseCode().code());
                System.err.println(res.responseBody());
            }
            return;
        }

        /**
         * @consolecommand tipeeestreamsetup - Sets up TipeeeStream.
         */
        if (message.equalsIgnoreCase("tipeeestreamsetup")) {
            System.out.println("");
            System.out.println("PhantomBot TipeeeStream setup.");
            System.out.println("");

            System.out.print("Please enter your TipeeeStream Api OAuth: ");
            String tipeeeStreamOAuth = tv.phantombot.console.in.readLineNotLogged().trim();
            startTransaction();
            transaction.setProperty("tipeeestreamkey", tipeeeStreamOAuth);

            System.out.println("PhantomBot TipeeeStream setup done, PhantomBot will exit.");
            finishTransaction();
            return;
        }

        /**
         * @consolecommand panelsetup - Sets up the panel.
         */
        if (message.equalsIgnoreCase("panelsetup")) {
            System.out.println("");
            System.out.println("PhantomBot Web Panel setup.");
            System.out.println("Note: Do not use any ascii characters in your username or password.");
            System.out.println("");

            System.out.print("Please enter a username of your choice: ");
            String panelUsername = tv.phantombot.console.in.readLineNotLogged().trim();
            startTransaction();
            transaction.setProperty("paneluser", panelUsername);

            System.out.print("Please enter a password of your choice: ");
            String panelPassword = tv.phantombot.console.in.readLineNotLogged().trim();
            transaction.setProperty("panelpassword", panelPassword);

            if (ConfigLogins.isPasswordless(this.caselessProperties)) {
                System.out.println("panelpasswordless is on, so this password is not used until it is turned off");
            }

            System.out.println("PhantomBot Web Panel setup done, PhantomBot will exit.");
            finishTransaction();
            return;
        }

        /**
         * @consolecommand ytsetup - Sets up YouTube API Key
         */
        if (message.equalsIgnoreCase("ytsetup")) {
            System.out.println("");
            System.out.println("PhantomBot YouTube API Key Setup");
            System.out.println("");
            System.out.println("Please enter the YouTube API key that you have acquired: ");
            String youtubeKey = tv.phantombot.console.in.readLineNotLogged().trim();
            startTransaction();
            transaction.setProperty("youtubekey", youtubeKey);
            System.out.println("PhantomBot YouTube API key setup done, PhantomBot will exit.");
            finishTransaction();
            return;
        }

        /**
         * @consolecommand blueskysetup - Links a Bluesky account with an app password.
         */
        if (message.equalsIgnoreCase("blueskysetup")) {
            SocialPlatform platform = this.socialPlatformRegistryProvider.getObject().get("bluesky");
            System.out.println("");
            System.out.println("PhantomBot Bluesky setup");
            System.out.println("Make an app password in Bluesky under Settings > Privacy and security > App passwords.");
            System.out.println("");
            System.out.print("Please enter the Bluesky handle, such as name.bsky.social: ");
            String handle = tv.phantombot.console.in.readLineNotLogged().trim();
            System.out.print("Please enter the app password (not the account password): ");
            String password = tv.phantombot.console.in.readLineNotLogged().trim();
            System.out.print("Please enter the service address, or leave it empty for bsky.social: ");
            String service = tv.phantombot.console.in.readLineNotLogged().trim();
            SocialPostResult result = platform.link(handle, password, service);

            if (result.success()) {
                System.out.println("Bluesky linked as " + platform.getAccountName() + ".");
            } else {
                System.out.println("Bluesky was not linked: " + (result.detail() != null ? result.detail() : result.error()));
            }
            return;
        }
    }
}
