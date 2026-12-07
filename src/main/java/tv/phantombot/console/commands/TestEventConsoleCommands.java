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

import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tv.phantombot.event.EventBus;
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
import tv.phantombot.integrations.social.SocialItem;
import tv.phantombot.integrations.social.SocialPlatform;
import tv.phantombot.integrations.social.SocialPlatformRegistry;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.twitch.tmi.ChatConnectionService;
import tv.phantombot.twitch.tmi.TwitchMessageInterface;
import tv.phantombot.util.RandomStrings;

/**
 * Console commands that send fake events, for testing alerts and scripts
 *
 * @author mcawful
 */
@Component
final class TestEventConsoleCommands implements ConsoleCommand {

    /**
     * The commands this bean runs
     */
    static final List<String> NAMES = List.of("raidtest", "jointest", "followertest", "followerstest", "subscribertest", "primesubscribertest", "resubscribertest", "giftsubtest", "massanonsubgifttest", "masssubgifttest", "anonsubgifttest", "onlinetest", "offlinetest", "cliptest", "bitstest", "reposttest", "socialtest");

    private final BotIdentity botIdentity;
    private final ChatConnectionService chatConnectionService;
    private final EventBus eventBus;
    private final ObjectProvider<SocialPlatformRegistry> socialPlatformRegistryProvider;

    /**
     * Constructor
     *
     * @param botIdentity the {@link BotIdentity}
     * @param chatConnectionService the {@link ChatConnectionService}
     * @param eventBus the {@link EventBus}
     * @param socialPlatformRegistryProvider provides the {@link SocialPlatformRegistry}
     */
    TestEventConsoleCommands(BotIdentity botIdentity, ChatConnectionService chatConnectionService, EventBus eventBus, ObjectProvider<SocialPlatformRegistry> socialPlatformRegistryProvider) {
        this.botIdentity = botIdentity;
        this.chatConnectionService = chatConnectionService;
        this.eventBus = eventBus;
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
     * {@inheritDoc}
     */
    @Override
    public void run(String message, String arguments, String[] argument) {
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
    }
}
