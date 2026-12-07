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
package tv.phantombot.console;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jooq.CreateIndexIncludeStep;
import org.jooq.CreateIndexStep;
import org.jooq.CreateTableElementListStep;
import org.jooq.DDLQuery;
import org.jooq.DataType;
import org.jooq.Index;
import org.jooq.Table;
import org.jooq.UniqueKey;
import org.jooq.impl.SQLDataType;
import org.json.JSONException;
import org.json.JSONObject;

import tv.phantombot.app.BotExit;
import tv.phantombot.app.BotInfo;
import tv.phantombot.app.BotState;
import tv.phantombot.app.RuntimeFlags;
import tv.phantombot.datastore.DataStore;
import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.datastore2.H2Store2;
import tv.phantombot.datastore2.MariaDBStore2;
import tv.phantombot.datastore2.MySQLStore2;
import tv.phantombot.datastore2.SQLiteStore2;
import tv.phantombot.integrations.social.SocialItem;
import tv.phantombot.integrations.social.SocialPlatform;
import tv.phantombot.integrations.social.SocialPlatformRegistry;
import tv.phantombot.integrations.social.SocialPostResult;
import tv.phantombot.net.http.HttpRequest;
import tv.phantombot.net.http.HttpResponse;
import tv.phantombot.script.CommandDispatcher;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.twitch.auth.TwitchAuthService;
import tv.phantombot.twitch.tmi.ChatConnectionService;
import tv.phantombot.twitch.tmi.TwitchMessageInterface;
import tv.phantombot.util.RandomStrings;
import tv.phantombot.util.Reflect;
import tv.phantombot.util.TimeZones;
import tv.phantombot.web.passkeys.PanelPasskeyHandler;

import net.engio.mbassy.listener.Handler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.config.CaselessProperties.Transaction;
import tv.phantombot.PhantomBot;
import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.discord.DiscordAPI;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.Listener;
import tv.phantombot.event.console.ConsoleInputEvent;
import tv.phantombot.event.irc.channel.IrcChannelJoinEvent;
import tv.phantombot.event.social.SocialActivityEvent;
import tv.phantombot.event.social.SocialRepostersEvent;
import tv.phantombot.event.twitch.bits.TwitchBitsEvent;
import tv.phantombot.event.twitch.clip.TwitchClipEvent;
import tv.phantombot.event.twitch.follower.TwitchFollowEvent;
import tv.phantombot.event.twitch.offline.TwitchOfflineEvent;
import tv.phantombot.event.twitch.online.TwitchOnlineEvent;
import tv.phantombot.event.twitch.raid.TwitchRaidEvent;
import tv.phantombot.event.twitch.subscriber.TwitchAnonymousSubscriptionGiftEvent;
import tv.phantombot.event.twitch.subscriber.TwitchMassAnonymousSubscriptionGiftedEvent;
import tv.phantombot.event.twitch.subscriber.TwitchPrimeSubscriberEvent;
import tv.phantombot.event.twitch.subscriber.TwitchReSubscriberEvent;
import tv.phantombot.event.twitch.subscriber.TwitchSubscriberEvent;
import tv.phantombot.event.twitch.subscriber.TwitchSubscriptionGiftEvent;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.panel.user.PanelUserHandler;
import tv.phantombot.script.RhinoRuntime;

@Component
public final class ConsoleEventHandler implements Listener {

    private Transaction transaction = null;

    /**
     * Method that returns this instance.
     *
     * @return
     * @deprecated Inject {@link ConsoleEventHandler} with Spring instead; this method is kept for scripts and for code outside the application context
     */
    @Deprecated
    public static ConsoleEventHandler instance() {
        return PhantomBotApplication.getBean(ConsoleEventHandler.class);
    }

    private final BotIdentity botIdentity;
    private final CaselessProperties caselessProperties;
    private final ChatConnectionService chatConnectionService;
    private final CommandDispatcher commandDispatcher;
    private final ObjectProvider<Datastore2> datastore2Provider;
    private final ObjectProvider<DiscordAPI> discordApiProvider;
    private final EventBus eventBus;
    private final ObjectProvider<PhantomBot> phantomBotProvider;
    private final ObjectProvider<SocialPlatformRegistry> socialPlatformRegistryProvider;
    private final ObjectProvider<TwitchAuthService> twitchAuthServiceProvider;

    /**
     * Class constructor.
     *
     * @param botIdentity the {@link BotIdentity}
     * @param caselessProperties the {@link CaselessProperties}
     * @param chatConnectionService the {@link ChatConnectionService}
     * @param commandDispatcher the {@link CommandDispatcher}
     * @param datastore2Provider provides the {@link Datastore2}
     * @param discordApiProvider provides the {@link DiscordAPI}
     * @param eventBus the {@link EventBus}
     * @param phantomBotProvider provides the {@link PhantomBot}
     * @param socialPlatformRegistryProvider provides the {@link SocialPlatformRegistry}
     * @param twitchAuthServiceProvider provides the {@link TwitchAuthService}
     */
    private ConsoleEventHandler(BotIdentity botIdentity, CaselessProperties caselessProperties, ChatConnectionService chatConnectionService,
            CommandDispatcher commandDispatcher, ObjectProvider<Datastore2> datastore2Provider,
            ObjectProvider<DiscordAPI> discordApiProvider, EventBus eventBus, ObjectProvider<PhantomBot> phantomBotProvider,
            ObjectProvider<SocialPlatformRegistry> socialPlatformRegistryProvider, ObjectProvider<TwitchAuthService> twitchAuthServiceProvider) {
        this.botIdentity = botIdentity;
        this.caselessProperties = caselessProperties;
        this.chatConnectionService = chatConnectionService;
        this.commandDispatcher = commandDispatcher;
        this.datastore2Provider = datastore2Provider;
        this.discordApiProvider = discordApiProvider;
        this.eventBus = eventBus;
        this.phantomBotProvider = phantomBotProvider;
        this.socialPlatformRegistryProvider = socialPlatformRegistryProvider;
        this.twitchAuthServiceProvider = twitchAuthServiceProvider;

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
     * Method that is triggered when the console event fires.
     *
     * @param event
     */
    @SuppressWarnings({ "removal" })
    @Handler
    public void onConsoleInput(ConsoleInputEvent event) throws JSONException {
        // The message said in the console.
        String message = event.getMessage();
        // Arguments of the message string.
        String arguments = "";
        // Split arguments of the message string.
        String[] argument = null;

        // If the message is null, or empty ignore everything below.
        if (message == null || message.isEmpty()) {
            return;
        }

        if (message.startsWith("!")) {
            message = message.substring(1);
        }

        // Check for arguments in the message string.
        if (message.contains(" ")) {
            String messageString = message;
            message = messageString.substring(0, messageString.indexOf(' '));
            arguments = messageString.substring(messageString.indexOf(' ') + 1);
            argument = arguments.split(" ");
        }

        /**
         * @consolecommand forceoauthrefresh - Force a refresh of both Twitch OAuth
         *                 tokens.
         */
        if (message.equalsIgnoreCase("forceoauthrefresh")) {
            this.twitchAuthServiceProvider.getObject().getAuthFlow().refresh();
            return;
        }

        /**
         * @consolecommand raidtest (raiderName) (numViewers) - Tests the raid event.
         */
        if (message.equalsIgnoreCase("raidtest")) {
            String raidName = RandomStrings.generate(8);
            String raidNum = "10";
            if (argument != null && argument.length > 0 && !argument[0].isBlank()) {
                raidName = argument[0];
            }

            if (argument != null && argument.length > 1 && !argument[1].isBlank()) {
                raidNum = argument[1];
            }
            tv.phantombot.console.out
                    .println("Testing Raid Event (Username = " + raidName + ", Viewers = " + raidNum + ")");
            this.eventBus.postAsync(new TwitchRaidEvent(raidName, raidNum));
            return;
        }

        /**
         * @consolecommand checkytquota - This command checks the quota points used by
         *                 YouTube.
         */
        if (message.equalsIgnoreCase("checkytquota")) {
            String ytQuotaDate = this.phantomBotProvider.getObject().getDataStore().GetString("youtubePlayer", "", "quotaDate");
            String ytQuotaPoints = this.phantomBotProvider.getObject().getDataStore().GetString("youtubePlayer", "", "quotaPoints");

            if (ytQuotaDate == null || ytQuotaPoints == null) {
                tv.phantombot.console.out.println("No YouTube Quota Data Found.");
            } else {
                tv.phantombot.console.out
                        .println("YouTube Quota Date (US/Pacific): " + ytQuotaDate + " Points Used: " + ytQuotaPoints);
            }
            return;
        }

        /**
         * @consolecommand exportpoints - This command exports points and time to a CSV
         *                 file.
         */
        if (message.equalsIgnoreCase("exportpoints")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing exportpoints.");

            // Top headers of the CSV file.
            String[] headers = new String[] { "Username", "Seconds", "Points" };
            // All points keys.
            String[] keys = this.phantomBotProvider.getObject().getDataStore().GetKeyList("points", "");
            // Array to store our values.
            List<String[]> values = new ArrayList<>();

            // Loop that gets all points and time.
            for (String key : keys) {
                String[] str = new String[3];
                str[0] = key;
                str[1] = (this.phantomBotProvider.getObject().getDataStore().exists("time", key)
                        ? this.phantomBotProvider.getObject().getDataStore().get("time", key)
                        : "0");
                str[2] = this.phantomBotProvider.getObject().getDataStore().get("points", key);
                values.add(str);
            }

            // Export to CSV.
            this.phantomBotProvider.getObject().toCSV(headers, values, "points_export.csv");
            tv.phantombot.console.out.println("[CONSOLE] Points have been exported to points_export.csv");
            return;
        }

        /**
         * @consolecommand importpoints - This command imports time and points from a
         *                 csv file in format (Username,Seconds,Points)
         */
        if (message.equalsIgnoreCase("importpoints")) {
            if (argument == null || argument.length < 1) {
                tv.phantombot.console.out.println(
                        "Command usage: import  [filename.csv in ./addons/import with header (Username,Seconds,Points)]");
                return;
            }

            File file = new File("./addons/import/" + argument[0]);
            if (!file.exists()) {
                tv.phantombot.console.out
                        .println("File " + argument[0] + " does not exist in the folder ./addons/import");
                return;
            }

            try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
                StringBuilder builder = new StringBuilder();
                String line = reader.readLine(); // ignore first line because its csv format.

                if (!line.equalsIgnoreCase("Username,Seconds,Points")) {
                    tv.phantombot.console.out.println("File format is incorrect: (Username,Seconds,Points)");
                    return;
                }

                while (line != null) {
                    line = reader.readLine();
                    builder.append(line + System.lineSeparator());
                }

                String[] finalStr = builder.toString().split(System.lineSeparator());

                for (int i = 0; i < finalStr.length; i++) {
                    String[] parts = finalStr[i].split(",");
                    String username = parts[0].toLowerCase();
                    int seconds = 0;
                    int points = 0;

                    try {
                        seconds = Integer.parseInt(parts[1]);
                    } catch (NumberFormatException ex) {
                        tv.phantombot.console.out.println("Failed to parse seconds number: " + parts[1]);
                        continue;
                    }

                    try {
                        points = Integer.parseInt(parts[2]);
                    } catch (NumberFormatException ex) {
                        tv.phantombot.console.out.println("Failed to parse points number: " + parts[2]);
                        continue;
                    }

                    this.phantomBotProvider.getObject().getDataStore().incr("points", username, points);
                    this.phantomBotProvider.getObject().getDataStore().incr("time", username, seconds);
                    tv.phantombot.console.out.println(
                            "[IMPORTED] " + username + " -- Points (" + points + ") -- Time (" + seconds + ")");
                }
            } catch (IOException ex) {
                tv.phantombot.console.err.println(ex);
            }
            return;
        }

        /**
         * @consolecommand createcmdlist - Creates a list of all commands with their
         *                 permissions as a CSV.
         */
        if (message.equalsIgnoreCase("createcmdlist")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing createcmdlist.");

            // Headers of the CSV file.
            String[] headers = new String[] { "Command", "Permission", "Module" };
            // All commands.
            String[] keys = this.phantomBotProvider.getObject().getDataStore().GetKeyList("permcom", "");
            // Array to store commands.
            List<String[]> values = new ArrayList<>();

            for (String key : keys) {
                String[] str = new String[3];
                str[0] = ("!" + key);
                str[1] = this.phantomBotProvider.getObject().getDataStore().get("groups",
                        this.phantomBotProvider.getObject().getDataStore().get("permcom", key));
                str[2] = RhinoRuntime.callGlobalExposedScriptMethod("getCommandScript",
                        key.contains(" ") ? key.substring(0, key.indexOf(' ')) : key);
                // If the module is disabled, return.
                if (str[2].contains("Undefined")) {
                    continue;
                }
                values.add(str);
            }

            // Export to CSV
            this.phantomBotProvider.getObject().toCSV(headers, values, "command_list.csv");
            tv.phantombot.console.out.println("[CONSOLE] Command list has been created under command_list.csv");
            return;
        }

        /**
         * @consolecommand botinfo - Prints the bot information in the console.
         */
        if (message.equalsIgnoreCase("botinfo")) {
            tv.phantombot.console.out.println(BotInfo.systemInfo());
            return;
        }

        /**
         * @consolecommand backupdb - Creates a backup of the current database.
         */
        if (message.equalsIgnoreCase("backupdb")) {
            if (!this.datastore2Provider.getObject().supportsBackup()) {
                tv.phantombot.console.err
                        .println("[CONSOLE] Current database type does not support backup/restore from PhantomBot");
                return;
            }

            tv.phantombot.console.out.println("[CONSOLE] Executing backupdb");
            String timestamp = LocalDateTime.now(TimeZones.zoneId())
                    .format(DateTimeFormatter.ofPattern("ddMMyyyy.hhmmss"));

            this.datastore2Provider.getObject().backup("phantombot.manual.backup." + timestamp + ".db");
            tv.phantombot.console.out.println(
                    "[CONSOLE] Created database backup at ./dbbackup/phantombot.manual.backup." + timestamp + ".db");
            return;
        }

        /**
         * @consolecommand restoredb (filename) - Restores a backup of the database.
         */
        if (message.equalsIgnoreCase("restoredb")) {
            if (!this.datastore2Provider.getObject().supportsBackup()) {
                tv.phantombot.console.err
                        .println("[CONSOLE] Current database type does not support backup/restore from PhantomBot");
                return;
            }

            if (argument == null || argument.length == 0 || argument[0].isBlank()) {
                tv.phantombot.console.err
                        .println("[CONSOLE] Please provide a filename in the dbbackup folder to restore from");
                return;
            }

            tv.phantombot.console.out.println("[CONSOLE] Executing restoredb");
            try {
                this.datastore2Provider.getObject().restoreBackup(argument[0]);
            } catch (FileNotFoundException e) {
                tv.phantombot.console.err.println("[CONSOLE] Could not find file " + e.getMessage());
            }
            return;
        }

        /**
         * @consolecommand jointest (userName) - Sends 30 fake join events or one
         *                 specific user for testing.
         */
        if (message.equalsIgnoreCase("jointest")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing jointest");

            if (argument != null && argument.length > 0 && !argument[0].isBlank()) {
                this.eventBus.postAsync(new IrcChannelJoinEvent(this.chatConnectionService.getSession(), argument[0]));
            } else {
                for (int i = 0; i < 30; i++) {
                    this.eventBus.postAsync(new IrcChannelJoinEvent(this.chatConnectionService.getSession(),
                            RandomStrings.generate(8)));
                }
            }
            return;
        }

        /**
         * @consolecommand followertest [username] - Sends a fake follower event.
         */
        if (message.equalsIgnoreCase("followertest")) {
            String user = RandomStrings.generate(10);

            if (argument != null && argument.length > 0 && !argument[0].isBlank()) {
                user = argument[0];
            }

            tv.phantombot.console.out.println("[CONSOLE] Executing followertest (User: " + user + ")");
            this.eventBus.postAsync(
                    new TwitchFollowEvent(user, ZonedDateTime.now().format(DateTimeFormatter.RFC_1123_DATE_TIME)));
            return;
        }

        /**
         * @consolecommand followerstest [amount] - Sends a fake follower events.
         */
        if (message.equalsIgnoreCase("followerstest")) {
            String randomUser = RandomStrings.generate(10);
            int followCount = 5;

            if (argument != null && argument.length > 0 && !argument[0].isBlank()) {
                followCount = Integer.parseInt(argument[0]);
            }

            tv.phantombot.console.out.println(
                    "[CONSOLE] Executing followerstest (Count: " + followCount + ", User: " + randomUser + ")");

            for (int i = 0; i < followCount; i++) {
                this.eventBus.postAsync(new TwitchFollowEvent(randomUser + "_" + i,
                        ZonedDateTime.now().format(DateTimeFormatter.RFC_1123_DATE_TIME)));
            }
            return;
        }

        /**
         * @consolecommand subscribertest (userName) (tier) (months) (message) - Sends a
         *                 fake subscriber events.
         */
        if (message.equalsIgnoreCase("subscribertest")) {
            String randomUser = RandomStrings.generate(10);
            String tier = "1000";
            String months = ((int) (Math.random() * 100.0)) + "";
            String smessage = "No message";
            if (argument != null && argument.length > 0 && !argument[0].isBlank()) {
                randomUser = argument[0];
            }

            if (argument != null && argument.length > 1 && !argument[1].isBlank()) {
                tier = argument[1].equalsIgnoreCase("prime") ? argument[1] : argument[1] + "000";
            }

            if (argument != null && argument.length > 2 && !argument[2].isBlank()) {
                months = argument[2];
            }

            if (argument != null && argument.length > 3 && !argument[3].isBlank()) {
                smessage = arguments.substring(argument[0].length() + argument[1].length() + argument[2].length() + 3);
            }

            tv.phantombot.console.out.println("[CONSOLE] Executing subscribertest (User: " + randomUser + ", tier: "
                    + tier + ", months: " + months + ", message: " + smessage + ")");

            this.eventBus.postAsync(new TwitchSubscriberEvent(randomUser, tier, months, smessage));
            return;
        }

        /**
         * @consolecommand primesubscribertest (userName) (months) - Sends a fake Prime
         *                 subscriber events.
         */
        if (message.equalsIgnoreCase("primesubscribertest")) {
            String randomUser = RandomStrings.generate(10);
            String months = ((int) (Math.random() * 100.0)) + "";
            if (argument != null && argument.length > 0 && !argument[0].isBlank()) {
                randomUser = argument[0];
            }

            if (argument != null && argument.length > 1 && !argument[1].isBlank()) {
                months = argument[1];
            }

            tv.phantombot.console.out.println(
                    "[CONSOLE] Executing primesubscribertest (User: " + randomUser + ", months: " + months + ")");

            this.eventBus.postAsync(new TwitchPrimeSubscriberEvent(randomUser, months));
            this.eventBus.postAsync(new TwitchSubscriberEvent(randomUser, "Prime", months, ""));
            return;
        }

        /**
         * @consolecommand resubscribertest (userName) (tier) (months) (message) - Sends
         *                 a fake re-subscriber events.
         */
        if (message.equalsIgnoreCase("resubscribertest")) {
            String randomUser = RandomStrings.generate(10);
            String tier = "1000";
            String months = ((int) (Math.random() * 100.0)) + "";
            String smessage = "No message";
            if (argument != null && argument.length > 0 && !argument[0].isBlank()) {
                randomUser = argument[0];
            }

            if (argument != null && argument.length > 1 && !argument[1].isBlank()) {
                tier = argument[1].equalsIgnoreCase("prime") ? argument[1] : argument[1] + "000";
            }

            if (argument != null && argument.length > 2 && !argument[2].isBlank()) {
                months = argument[2];
            }

            if (argument != null && argument.length > 3 && !argument[3].isBlank()) {
                smessage = arguments.substring(argument[0].length() + argument[1].length() + argument[2].length() + 3);
            }

            tv.phantombot.console.out.println("[CONSOLE] Executing resubscribertest (User: " + randomUser + ", tier: "
                    + tier + ", months: " + months + ", message: " + smessage + ")");

            this.eventBus.postAsync(new TwitchReSubscriberEvent(randomUser, months, tier, smessage));
            return;
        }

        /**
         * @consolecommand giftsubtest (userName) (tier) (months) - Sends a fake gift
         *                 subscriber events.
         */
        if (message.equalsIgnoreCase("giftsubtest")) {
            String randomUser = RandomStrings.generate(10);
            String tier = "1000";
            String months = ((int) (Math.random() * 100.0)) + "";
            String giftMonths = ((int) (Math.random() * 100.0)) + "";
            if (argument != null && argument.length > 0 && !argument[0].isBlank()) {
                randomUser = argument[0];
            }

            if (argument != null && argument.length > 1 && !argument[1].isBlank()) {
                tier = argument[1].equalsIgnoreCase("prime") ? argument[1] : argument[1] + "000";
            }

            if (argument != null && argument.length > 2 && !argument[2].isBlank()) {
                months = argument[2];
            }

            if (argument != null && argument.length > 3 && !argument[3].isBlank()) {
                giftMonths = argument[3];
            }

            tv.phantombot.console.out.println("[CONSOLE] Executing giftsubtest (User: " + randomUser + ", tier: " + tier
                    + ", months: " + months + ", giftMonths: " + giftMonths + ")");

            this.eventBus.postAsync(new TwitchSubscriptionGiftEvent(this.botIdentity.getChannelName(),
                    randomUser, months, tier, giftMonths));
            return;
        }

        /**
         * @consolecommand massanonsubgifttest (amount) (tier) - Test a mass anonymous
         *                 gift subscription.
         */
        if (message.equalsIgnoreCase("massanonsubgifttest")) {
            String amount = "10";
            String tier = "1000";
            if (argument != null && argument.length > 0 && !argument[0].isBlank()) {
                amount = argument[0];
            }

            if (argument != null && argument.length > 1 && !argument[1].isBlank()) {
                tier = argument[1].equalsIgnoreCase("prime") ? argument[1] : argument[1] + "000";
            }
            tv.phantombot.console.out
                    .println("Testing Mass Anonymous Gift Sub (Amount: " + amount + ", tier: " + tier + ")");
            this.eventBus.postAsync(new TwitchMassAnonymousSubscriptionGiftedEvent(amount, tier));
            return;
        }

        /**
         * @consolecommand masssubgifttest (amount) (tier) - Test a mass sub gift
         *                 subscription.
         */
        if (message.equalsIgnoreCase("masssubgifttest")) {
            int amount = 10;
            String tier = "1000";
            String newLine = System.getProperty("line.separator");
            if (argument != null && argument.length > 0 && !argument[0].isBlank()) {
                amount = Integer.parseInt(argument[0]);
            }

            if (argument != null && argument.length > 1 && !argument[1].isBlank()) {
                tier = argument[1].equalsIgnoreCase("prime") ? argument[1] : argument[1] + "000";
            }
            tv.phantombot.console.out
                    .println("Testing Mass Anonymous Gift Sub (Amount: " + amount + ", tier: " + tier + ")");
            TwitchMessageInterface tmi = this.chatConnectionService.getTMI();

            String messages = "@display-name=testgifter;msg-param-sub-plan=" + tier
                    + ";login=testgifter;msg-id=submysterygift;tmi-sent-ts=" + (System.currentTimeMillis() / 1000L)
                    + ";msg-param-mass-gift-count=" + amount + " :phantombot!phantombot@test USERNOTICE #phantombot :";
            for (int i = 0; i < amount; i++) {
                String recipient = RandomStrings.generate(10).toLowerCase();
                messages += newLine;
                messages += "@display-name=testgifter;msg-param-sub-plan=" + tier
                        + ";login=testgifter;msg-id=subgift;tmi-sent-ts=" + (System.currentTimeMillis() / 1000L)
                        + ";msg-param-recipient-user-name=" + recipient
                        + " :phantombot!phantombot@test USERNOTICE #phantombot :";
            }

            tmi.onMessages(messages);
            return;
        }

        /**
         * @consolecommand anonsubgifttest (userName) (tier) (months) - Test an
         *                 anonymous gift subscription
         */
        if (message.equalsIgnoreCase("anonsubgifttest")) {
            String userName = RandomStrings.generate(8);
            String tier = "1000";
            String months = ((int) (Math.random() * 100.0)) + "";
            String giftMonths = ((int) (Math.random() * 100.0)) + "";
            if (argument != null && argument.length > 0 && !argument[0].isBlank()) {
                userName = argument[0];
            }

            if (argument != null && argument.length > 1 && !argument[1].isBlank()) {
                tier = argument[1].equalsIgnoreCase("prime") ? argument[1] : argument[1] + "000";
            }

            if (argument != null && argument.length > 2 && !argument[2].isBlank()) {
                months = argument[2];
            }

            if (argument != null && argument.length > 3 && !argument[3].isBlank()) {
                giftMonths = argument[3];
            }
            tv.phantombot.console.out.println("Testing Anonymous Gift Sub (Username = " + userName + ", months: " + months
                    + ", tier: " + tier + ", giftMonths: " + giftMonths + ")");
            this.eventBus.postAsync(new TwitchAnonymousSubscriptionGiftEvent(userName, months, tier, giftMonths));
            return;
        }

        /**
         * @consolecommand onlinetest - Sends a fake online event.
         */
        if (message.equalsIgnoreCase("onlinetest")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing onlinetest");

            this.eventBus.postAsync(new TwitchOnlineEvent());
            return;
        }

        /**
         * @consolecommand offlinetest - Sends a fake offline event.
         */
        if (message.equalsIgnoreCase("offlinetest")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing offlinetest");

            this.eventBus.postAsync(new TwitchOfflineEvent());
            return;
        }

        /**
         * @consolecommand cliptest - Sends a fake clip event.
         */
        if (message.equalsIgnoreCase("cliptest")) {
            String randomUser = RandomStrings.generate(10);
            if (argument != null && argument.length > 0 && !argument[0].isBlank()) {
                randomUser = argument[0];
            }

            tv.phantombot.console.out.println("[CONSOLE] Executing cliptest " + randomUser);

            this.eventBus.postAsync(new TwitchClipEvent("https://clips.twitch.tv/ThisIsNotARealClipAtAll",
                    randomUser, "Some title",
                    new org.json.JSONObject(
                            "{\"medium\": \"https://clips-media-assets.twitch.tv/vod-107049351-offset-26-preview-480x272.jpg\", "
                                    + "\"small\": \"https://clips-media-assets.twitch.tv/vod-107049351-offset-26-preview-260x147.jpg\", "
                                    + "\"tiny\": \"https://clips-media-assets.twitch.tv/vod-107049351-offset-26-preview-86x45.jpg\"}")));
            return;
        }

        /**
         * @consolecommand bitstest (user) (amount) (message) - Sends a fake bits event.
         */
        if (message.equalsIgnoreCase("bitstest")) {
            String randomUser = RandomStrings.generate(10);
            String amount = ((int) (Math.random() * 100.0)) + "";
            String smessage = "No message";
            if (argument != null && argument.length > 0 && !argument[0].isBlank()) {
                randomUser = argument[0];
            }

            if (argument != null && argument.length > 1 && !argument[1].isBlank()) {
                amount = argument[1];
            }

            if (argument != null && argument.length > 2 && !argument[2].isBlank()) {
                smessage = arguments.substring(argument[0].length() + argument[1].length() + 2);
            }

            tv.phantombot.console.out.println("[CONSOLE] Executing bitstest (User: " + randomUser + ", amount: " + amount
                    + ", message: " + smessage + ")");

            this.eventBus.postAsync(new TwitchBitsEvent(randomUser, amount, smessage));
            return;
        }

        /**
         * @consolecommand discordreconnect - Reconnects to Discord.
         */
        if (message.equalsIgnoreCase("discordreconnect")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing discordreconnect");

            this.discordApiProvider.getObject().reconnect();
            return;
        }

        /**
         * @consolecommand reconnect - Reconnects to TMI and EventSub.
         */
        if (message.equalsIgnoreCase("reconnect")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing TMI and EventSub reconnect");

            this.chatConnectionService.reconnect();
            return;
        }

        /**
         * @consolecommand debugon - Enables debug mode.
         */
        if (message.equalsIgnoreCase("debugon")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing debugon: Enable Debug Mode");

            RuntimeFlags.setDebugging(true);
            return;
        }

        /**
         * @consolecommand debugoff - Disables debug mode.
         */
        if (message.equalsIgnoreCase("debugoff")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing debugoff: Disable Debug Mode");

            RuntimeFlags.setDebuggingLogOnly(false);
            return;
        }

        /**
         * @consolecommand debuglog - Prints all debug lines to a file.
         */
        if (message.equalsIgnoreCase("debuglog")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing debuglog: Enable Debug Mode - Log Only");

            RuntimeFlags.setDebuggingLogOnly(true);
            return;
        }

        /**
         * @consolecommand exit - Shuts down the bot.
         */
        if (message.equalsIgnoreCase("exit")) {
            tv.phantombot.console.out.println("[CONSOLE] Executing exit");

            BotExit.ok();
            return;
        }

        /**
         * @consolecommand mysqlsetup - Sets up MySQL.
         */
        if (message.equalsIgnoreCase("mysqlsetup")) {
            startTransaction();
            System.out.println("");
            System.out.println("PhantomBot MySQL setup.");
            System.out.println("");

            System.out.print("Please enter your MySQL host name: ");
            String mySqlHost = tv.phantombot.console.in.readLine().trim();
            transaction.setProperty("mysqlhost", mySqlHost);

            System.out.print("Please enter your MySQL port: ");
            String mySqlPort = tv.phantombot.console.in.readLine().trim();
            transaction.setProperty("mysqlport", mySqlPort);

            System.out.print("Please enter your MySQL db name: ");
            String mySqlName = tv.phantombot.console.in.readLine().trim();
            transaction.setProperty("mysqlname", mySqlName);

            System.out.print("Please enter a username for MySQL: ");
            String mySqlUser = tv.phantombot.console.in.readLine().trim();
            transaction.setProperty("mysqluser", mySqlUser);

            System.out.print("Please enter a password for MySQL: ");
            String mySqlPass = tv.phantombot.console.in.readLine().trim();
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
            String twitchAlertsClientId = tv.phantombot.console.in.readLine().trim();

            System.out.println("");
            System.out.print(
                    "From the StreamLabs Application Settings page, please paste or enter your StreamLabs Client Secret: ");
            String twitchAlertsClientSecret = tv.phantombot.console.in.readLine().trim();

            System.out.println("");
            System.out.print(
                    "From the StreamLabs Application Settings page, please paste or enter your StreamLabs Redirect URI: ");
            String twitchAlertsRedirectURI = tv.phantombot.console.in.readLine().trim();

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
            String twitchAlertsKickback = tv.phantombot.console.in.readLine().trim();

            if (twitchAlertsKickback.contains("code=")) {
                twitchAlertsKickback = twitchAlertsKickback.substring(twitchAlertsKickback.indexOf("code=") + 5);
            }

            if (twitchAlertsKickback.contains("&")) {
                twitchAlertsKickback = twitchAlertsKickback.substring(0, twitchAlertsKickback.indexOf('&'));
            }

            HttpResponse res = HttpRequest.getData(HttpRequest.RequestType.POST,
                    "https://streamlabs.com/api/v1.0/token",
                    "grant_type=authorization_code&client_id=" + twitchAlertsClientId + "&client_secret="
                            + twitchAlertsClientSecret
                            + "&redirect_uri=" + twitchAlertsRedirectURI + "&code=" + twitchAlertsKickback,
                    new HashMap<>());

            if (res.success) {
                JSONObject j = new JSONObject(res.content);
                String twitchAlertsKey = j.getString("access_token");
                startTransaction();
                transaction.setProperty("twitchalertskey", twitchAlertsKey);

                System.out.println("PhantomBot StreamLabs setup done, PhantomBot will exit.");
                finishTransaction();
            } else if (res.httpCode == 400) {
                JSONObject e = new JSONObject(res.content);
                System.out.println("PhantomBot StreamLabs setup failed");
                System.err.println(e.getString("error"));
                System.err.println(e.optString("error_description", "no error description"));
                System.err.println(e.optString("message", "no message"));
            } else {
                System.out.println("PhantomBot StreamLabs setup failed");
                System.err.println(res.httpCode);
                System.err.println(res.content);
                System.err.println(res.exception);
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
            String tipeeeStreamOAuth = tv.phantombot.console.in.readLine().trim();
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
            String panelUsername = tv.phantombot.console.in.readLine().trim();
            startTransaction();
            transaction.setProperty("paneluser", panelUsername);

            System.out.print("Please enter a password of your choice: ");
            String panelPassword = tv.phantombot.console.in.readLine().trim();
            transaction.setProperty("panelpassword", panelPassword);

            if (PanelUserHandler.isConfigPasswordless()) {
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
            String youtubeKey = tv.phantombot.console.in.readLine().trim();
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
            String handle = tv.phantombot.console.in.readLine().trim();
            System.out.print("Please enter the app password (not the account password): ");
            String password = tv.phantombot.console.in.readLine().trim();
            System.out.print("Please enter the service address, or leave it empty for bsky.social: ");
            String service = tv.phantombot.console.in.readLine().trim();
            SocialPostResult result = platform.link(handle, password, service);

            if (result.success()) {
                System.out.println("Bluesky linked as " + platform.getAccountName() + ".");
            } else {
                System.out.println("Bluesky was not linked: " + (result.detail() != null ? result.detail() : result.error()));
            }
            return;
        }

        /**
         * @consolecommand reposttest (platform) (accounts) - Sends a fake repost rewards event, by default for Bluesky.
         */
        if (message.equalsIgnoreCase("reposttest")) {
            int first = argument != null && this.socialPlatformRegistryProvider.getObject().get(argument[0]) != null ? 1 : 0;
            SocialPlatform platform = this.socialPlatformRegistryProvider.getObject().get(first == 1 ? argument[0] : "bluesky");
            int count = argument == null ? 0 : argument.length - first;
            String[] accountIds = new String[count];
            String[] accountNames = new String[count];

            for (int i = 0; i < count; i++) {
                String accountId = platform.resolveAccountId(argument[first + i]);
                accountNames[i] = argument[first + i];
                accountIds[i] = accountId != null ? accountId : argument[first + i];
            }

            tv.phantombot.console.out.println("[CONSOLE] Executing reposttest (" + platform.getId() + ", " + String.join(", ", accountNames) + ")");
            this.eventBus.postAsync(new SocialRepostersEvent(platform.getId(), accountIds, accountNames));
            return;
        }

        /**
         * @consolecommand socialtest (platform) (type) (account) (text) - Sends a fake social media activity event, by default a Bluesky mention.
         */
        if (message.equalsIgnoreCase("socialtest")) {
            int first = argument != null && this.socialPlatformRegistryProvider.getObject().get(argument[0]) != null ? 1 : 0;
            SocialPlatform platform = this.socialPlatformRegistryProvider.getObject().get(first == 1 ? argument[0] : "bluesky");
            String type = argument != null && argument.length > first ? argument[first].toLowerCase() : "mention";
            String account = argument != null && argument.length > first + 1 ? argument[first + 1] : "test.bsky.social";
            String text = argument != null && argument.length > first + 2
                    ? String.join(" ", Arrays.copyOfRange(argument, first + 2, argument.length)) : "This is a test";
            String url = platform.getProfileUrl().isEmpty() ? "https://bsky.app" : platform.getProfileUrl();

            tv.phantombot.console.out.println("[CONSOLE] Executing socialtest (" + platform.getId() + ", " + type + ", " + account + ")");
            String pollType = type.equals("post") ? "posts" : type.equals("repost") ? "reposts" : "mentions";
            this.eventBus.postAsync(new SocialActivityEvent(platform.getId(), pollType, new SocialItem(type, "test", "did:example:" + account,
                    account, account, text, url, Instant.now().toString())));
            return;
        }

        /**
         * @consolecommand dumpheap - Creates a heap dump
         */
        if (message.equalsIgnoreCase("dumpheap")) {
            Reflect.dumpHeap();
            tv.phantombot.console.out.println("Heap Dump Completed");
            return;
        }

        /**
         * @consolecommand dumpthreads - Creates a thread dump
         */
        if (message.equalsIgnoreCase("dumpthreads")) {
            Reflect.dumpThreads();
            tv.phantombot.console.out.println("Thread Dump Completed");
            return;
        }

        if (message.equalsIgnoreCase("paneluser")) {
            if (argument == null || argument.length < 2 || argument[0].isBlank() || argument[1].isBlank()) {
                tv.phantombot.console.out.println("Invalid paneluser command");
                tv.phantombot.console.out.println("Usage: paneluser add/delete/enable/disable/resetpassword/resetpermission/setuplink username");
                return;
            }
            /**
             * @consolecommand paneluser add username - Creates a new panel user with full
             *                 access to all panel sections if the user does not exist and
             *                 prints the randomly generated password
             */
            if (argument[0].equalsIgnoreCase("add")) {
                PanelUserHandler.PanelMessage response = PanelUserHandler.createNewUser(argument[1], false);
                tv.phantombot.console.out.println("Password for new user " + argument[1] + " is:");
                tv.phantombot.console.out.println(response.getMessage());
                return;
            }
            /**
             * @consolecommand paneluser delete username - Deletes a panel user if the user
             *                 exists
             */
            else if (argument[0].equalsIgnoreCase("delete")) {
                PanelUserHandler.PanelMessage response = PanelUserHandler.deleteUser(argument[1]);
                tv.phantombot.console.out.println(response.getMessage());
                return;
            }
            /**
             * @consolecommand paneluser enable username - Enables a panel user if the user
             *                 exists
             */
            else if (argument[0].equalsIgnoreCase("enable")) {
                PanelUserHandler.PanelMessage response = PanelUserHandler.editUser(argument[1], null,
                        (Map<String, PanelUserHandler.Permission>) null, true);
                tv.phantombot.console.out.println(response.getMessage());
                return;
            }
            /**
             * @consolecommand paneluser enable username - Disables a panel user if the user
             *                 exists
             */
            else if (argument[0].equalsIgnoreCase("disable")) {
                PanelUserHandler.PanelMessage response = PanelUserHandler.editUser(argument[1], null,
                        (Map<String, PanelUserHandler.Permission>) null, false);
                tv.phantombot.console.out.println(response.getMessage());
                return;
            }
            /**
             * @consolecommand paneluser resetpassword username - Resets a panel users
             *                 password and removes their passkeys if the user exists and
             *                 prints the new and randomly generated password
             */
            else if (argument[0].equalsIgnoreCase("resetpassword")) {
                PanelUserHandler.PanelMessage response = PanelUserHandler.resetPassword(argument[1]);
                tv.phantombot.console.out.println("New password for user " + argument[1] + " is:");
                tv.phantombot.console.out.println(response.getMessage());
                return;
            }
            /**
             * @consolecommand paneluser setuplink username - Prints a one-time link that lets a
             *                 panel user, or the panel login from botlogin.txt, add a passkey
             *                 without signing in. It works once, for 24 hours, and replaces any
             *                 earlier link of the user. Using it removes a temporary password
             *                 the user has not changed yet; for the panel login from botlogin.txt
             *                 it turns panelpasswordless on and removes panelpassword
             */
            else if (argument[0].equalsIgnoreCase("setuplink")) {
                try {
                    String token = PanelPasskeyHandler.createSetupLink(argument[1]);
                    tv.phantombot.console.out.println("Passkey setup link for user " + argument[1] + ", which works once within 24 hours:");
                    PanelPasskeyHandler.printSetupLink(token);

                    if (argument[1].equalsIgnoreCase(this.caselessProperties.getProperty("paneluser", "panel"))) {
                        tv.phantombot.console.out.println("Using this link turns panelpasswordless on and removes panelpassword, so the logins from botlogin.txt "
                                + "no longer accept the password");
                    }
                } catch (IllegalArgumentException ex) {
                    tv.phantombot.console.out.println(ex.getMessage());
                }
                return;
            }
            /**
             * @consolecommand paneluser resetpermission username - Gives a panel user full
             *                 access to all panel sections if the user exists
             */
            else if (argument[0].equalsIgnoreCase("resetpermission")) {
                PanelUser user = PanelUser.LookupByUsername(argument[1]);
                PanelUserHandler.PanelMessage response = PanelUserHandler.editUser(argument[1], null,
                        PanelUserHandler.getFullAccessPermissions(), user == null || user.isEnabled());
                tv.phantombot.console.out.println(response.getMessage());
                return;
            }
            return;
        }

        /**
         * @consolecommand convertdb (old db type) - Converts an existing DB to the
         *                 current DB type. Parameter should be one of: H2, MySQL,
         *                 MariaDB, SQLite
         */
        if (message.equalsIgnoreCase("convertdb")) {
            if (argument == null || argument.length == 0 || argument[0].isBlank()
                    || !List.of("h2", "mysql", "mariadb", "sqlite").contains(argument[0].toLowerCase())) {
                tv.phantombot.console.err.println("[convertdb] Usage: convertdb (oldDBType)");
                tv.phantombot.console.err.println(
                        "[convertdb] Must specify the old DB type to convert from: H2, MySQL, MariaDB, or SQLite");
                return;
            }
            String oldtype = argument[0].trim().toLowerCase();
            String datastoretype = this.caselessProperties.getProperty("datastore", "h2store");
            String datastoretypel = datastoretype.toLowerCase();
            if ((datastoretypel.startsWith("mysql") && oldtype.equals("mariadb"))
                    || (datastoretypel.startsWith("maria") && oldtype.equals("mysql"))) {
                tv.phantombot.console.err.println(
                        "[convertdb] Can not convert directly between MySQL and Maria DB. Please convert to H2 first");
                return;
            }

            if (datastoretypel.startsWith(oldtype)) {
                tv.phantombot.console.err.println("[convertdb] Can not convert " + datastoretype + " to itself");
                return;
            }

            tv.phantombot.console.out.println(
                    "[convertdb] Converting " + oldtype + " to " + datastoretype + ". This may take some time...");

            Datastore2 newdb = this.datastore2Provider.getObject();
            Datastore2 olddb;

            switch (oldtype) {
                case "h2":
                    olddb = new H2Store2();
                    break;
                case "mysql":
                    olddb = new MySQLStore2();
                    break;
                case "mariadb":
                    olddb = new MariaDBStore2();
                    break;
                case "sqlite":
                    olddb = new SQLiteStore2();
                    break;
                default:
                    tv.phantombot.console.err.println("[convertdb] Failed to find a DataStore2 type for " + oldtype);
                    return;
            }

            try {
                if (olddb.supportsBackup()) {
                    try {
                        tv.phantombot.console.out
                                .println("[convertdb] Creating a backup of the " + oldtype + " DB before starting...");
                        olddb.backup();
                    } catch (Exception ex) {
                        tv.phantombot.console.err.printStackTrace(ex);
                    }
                }
                if (newdb.supportsBackup()) {
                    try {
                        tv.phantombot.console.out
                                .println(
                                        "[convertdb] Creating a backup of the " + datastoretype + " DB before starting...");
                        newdb.backup();
                    } catch (Exception ex) {
                        tv.phantombot.console.err.printStackTrace(ex);
                    }
                }
                olddb.tables().stream()
                        .filter(t -> t.getName().toLowerCase().startsWith(DataStore.PREFIX.toLowerCase())
                                || t.getName().toLowerCase().startsWith(Datastore2.PREFIX.toLowerCase()))
                        .forEach(oldtable -> {
                            tv.phantombot.console.out
                                    .println("[convertdb] Converting table " + oldtable.getName() + "...");
                            try {
                                Optional<Table<?>> onewtable = newdb.tables().stream()
                                        .filter(t -> t.getName().equalsIgnoreCase(oldtable.getName())).findFirst();
                                if (!onewtable.isPresent()) {
                                    CreateTableElementListStep cr = newdb.dslContext()
                                            .createTableIfNotExists(oldtable.getName());
                                    org.jooq.Field<?>[] fields = oldtable.fields();
                                    for (org.jooq.Field<?> field : fields) {
                                        DataType<?> type = field.getDataType();
                                        if (type.getSQLDataType() == SQLDataType.VARCHAR && type.length() > 2000) {
                                            cr.column(field.getName(), this.datastore2Provider.getObject().longTextDataType());
                                        } else {
                                            cr.column(field);
                                        }
                                    }
                                    UniqueKey<?> primaryKey = oldtable.getPrimaryKey();
                                    if (primaryKey != null && !primaryKey.getFields().isEmpty()) {
                                        cr = cr.primaryKey(primaryKey.getFields());
                                    }
                                    tv.phantombot.console.debug.println(cr.getSQL());
                                    cr.execute();
                                    List<Index> indexes = oldtable.getIndexes();
                                    if (!indexes.isEmpty()) {
                                        indexes.forEach(index -> {
                                            CreateIndexStep cii;
                                            if (index.getUnique()) {
                                                cii = newdb.dslContext().createUniqueIndexIfNotExists(index.getName());
                                            } else {
                                                cii = newdb.dslContext().createIndexIfNotExists(index.getName());
                                            }
                                            CreateIndexIncludeStep ci = cii.on(oldtable.getName(),
                                                    index.getFields().stream().map(f -> f.getName()).toList());
                                            DDLQuery cid = ci;
                                            if (index.getWhere() != null) {
                                                cid = ci.where(index.getWhere());
                                            }
                                            cid.execute();
                                        });
                                    }
                                    newdb.invalidateTableCache();
                                    onewtable = newdb.tables().stream()
                                            .filter(t -> t.getName().equalsIgnoreCase(oldtable.getName())).findFirst();
                                }
                                final Table<?> newtable = onewtable.get();
                                newdb.dslContext().transaction(c -> {
                                    try {
                                        c.dsl().deleteFrom(newtable).execute();
                                        olddb.dslContext()
                                                .selectFrom(oldtable).fetch().stream().forEach(oldrecord -> {
                                                    try {
                                                        final org.jooq.Record newrecord = newdb.dslContext()
                                                                .newRecord(newtable);
                                                        newrecord.fromArray(oldrecord.intoArray());
                                                        newrecord.changed(true);
                                                        c.dsl().insertInto(newtable).set(newrecord).execute();
                                                    } catch (Exception ex) {
                                                        tv.phantombot.console.err.printStackTrace(ex);
                                                    }
                                                });
                                    } catch (Exception ex) {
                                        tv.phantombot.console.err.printStackTrace(ex);
                                    }
                                });
                            } catch (Exception ex) {
                                tv.phantombot.console.err.printStackTrace(ex);
                            }
                        });
                for (int i = 0; i < 5; i++) {
                    tv.phantombot.console.out.println("");
                    tv.phantombot.console.out.println("[convertdb] Conversion complete...");
                    tv.phantombot.console.out.println("[convertdb] Please restart the bot to load the new data");
                    tv.phantombot.console.out.println("");
                }
            } catch (Exception ex) {
                tv.phantombot.console.err.printStackTrace(ex);
            }

            return;
        }

        String botname;

        if (BotState.isStarted()) {
            if (this.botIdentity.getBotName() != null) {
                botname = this.botIdentity.getBotName();
            } else {
                botname = "__NOBOTNAME";
            }

            // Handle any other commands.
            this.commandDispatcher.handleCommand(botname, event.getMessage());
        }
    }
}
