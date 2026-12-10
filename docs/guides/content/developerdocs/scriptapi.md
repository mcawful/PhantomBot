# Script API

The bot's scripts, the shipped ones under `scripts/` and your own under `scripts/custom/`, run in Rhino, a JavaScript engine for Java. This page lists what the bot gives them: the Java objects on `$`, the hooks a script can bind to, `$api` and `$script`, and the few Java classes of the bot a script may name directly.

The functions the shipped scripts add to `$`, such as `$.say`, `$.bind`, `$.getIniDbString` and `$.registerChatCommand`, are not listed here. Each is described where it is defined, in the files under `scripts/core/` and in `scripts/init.js`.

If a custom script was written for an older version of the bot, see [Updating custom scripts](guide=content/developerdocs/scriptmigration "##guide_link").

&nbsp;

<!-- toc -->

<!-- tocstop -->

&nbsp;

<!-- table -->

## The $ globals

The bot puts these Java objects on `$` for every script. Most are given when the scripts start, before `init.js` loads; the ones about the channel are given after the bot first joins it. Call their public methods as you would in Java:

```javascript
$.bind('twitchOnline', function () {
    $.chat.getSession().say('We are live: ' + $.twitchcache.getStreamStatus());
});
$.eventBus.postAsync(new Packages.tv.phantombot.event.command.CommandEvent($.botName, 'mycommand', ''));
```

The globals given after the channel join are `undefined` until then, so check them with `$.eventSub !== undefined`, or use them in a hook. `$.chat.getSession()` is `null` until the bot connects to chat, which is after the scripts load, so do not call it while a script loads.

The class of each object is listed, so you can read its methods in the bot's source.

<!-- generated globals -->

| Global | Class | Given | What it is |
| :--- | :--- | :--- | :--- |
| `$.inidb` | `tv.phantombot.datastore.DataStore` | At start | The bot's database, as tables of keys and values ($.getIniDbString and the other helpers use it) |
| `$.datastore` | `tv.phantombot.datastore2.Datastore2` | At start | The database through jOOQ, for scripts that need SQL |
| `$.twitch` | `tv.phantombot.twitch.helix.TwitchAPIv5` | At start | Twitch API calls that keep the old v5 response shapes |
| `$.helix` | `tv.phantombot.twitch.helix.Helix` | At start | The Twitch Helix API |
| `$.ytplayer` | `tv.phantombot.web.ytplayer.WsYTHandler` | At start, may be null | The Song Requests player connection, or null when Song Requests (musicenable) is off |
| `$.panelsocketserver` | `tv.phantombot.web.panel.WsPanelHandler` | At start, may be null | The web panel connection, or null when the web server is off |
| `$.alertspollssocket` | `tv.phantombot.web.overlay.WsAlertsPollsHandler` | At start | The alerts and polls overlay connection |
| `$.random` | `java.security.SecureRandom` | At start | A secure random number generator |
| `$.youtube` | `tv.phantombot.integrations.youtube.YouTubeAPIv3` | At start | The YouTube API |
| `$.discordAPI` | `tv.phantombot.discord.DiscordAPI` | At start | The Discord connection |
| `$.streamLabsAPI` | `tv.phantombot.integrations.streamlabs.StreamLabsAPI` | At start | The StreamLabs API |
| `$.twitchcache` | `tv.phantombot.twitch.cache.TwitchCache` | At start | The stream status: live, title, game, viewers and more |
| `$.viewer` | `tv.phantombot.twitch.cache.ViewerCache` | At start | The chatters and what Twitch says about them |
| `$.socialPlatforms` | `tv.phantombot.integrations.social.SocialPlatformRegistry` | At start | The social platforms, such as Bluesky |
| `$.chat` | `tv.phantombot.twitch.tmi.ChatConnectionService` | At start | The Twitch chat connection: getSession().say(...), reconnect() |
| `$.eventBus` | `tv.phantombot.event.EventBus` | At start | Posts events to the bot and to the scripts' hooks |
| `$.twitchValidate` | `tv.phantombot.twitch.auth.TwitchValidate` | At start | The scopes the bot's Twitch tokens have |
| `$.logger` | `tv.phantombot.console.Logger` | At start | Writes the bot's log files |
| `$.jsTimers` | `tv.phantombot.script.JSTimers` | At start | The timers behind the scripts' setTimeout, setInterval and clearTimeout. They are canceled when the bot shuts down, after the shutdown hooks; after that, setTimeout and setInterval return -1 |
| `$.twitchteamscache` | `tv.phantombot.twitch.cache.TwitchTeamsCache` | After the channel join | The channel's Twitch teams |
| `$.emotes` | `tv.phantombot.twitch.emotes.EmotesCache` | After the channel join | The channel's emotes |
| `$.followers` | `tv.phantombot.twitch.cache.FollowersCache` | After the channel join | The channel's followers |
| `$.eventSub` | `tv.phantombot.twitch.eventsub.EventSub` | After the channel join | Twitch EventSub: create subscriptions and read the session id |

<!-- end generated -->

### Values

These globals hold a text or a true/false value, as it was when it was given. `$.twitchCacheReady` is the one the bot sets again later.

<!-- generated values -->

| Global | Type | What it is |
| :--- | :--- | :--- |
| `$.botName` | `String` | The bot's Twitch login name |
| `$.channelName` | `String` | The name of the channel the bot joins |
| `$.ownerName` | `String` | The channel owner's name, in lower case |
| `$.twitchCacheReady` | `Boolean` | Whether the stream status has its first data; set again when it has |
| `$.isNightly` | `Boolean` | Whether this is a nightly build |
| `$.version` | `String` | The bot's version |
| `$.changed` | `Boolean` | Whether the bot was set up for the first time on this start |
| `$.hasDiscordToken` | `Boolean` | Whether a Discord bot token is set |

<!-- end generated -->

## Hooks

A script runs code when something happens by binding a function to a hook:

```javascript
$.bind('ircChannelMessage', function (event) {
    $.consoleLn(event.getSender() + ': ' + event.getMessage());
});
```

Each hook is named after an event class: its simple name without `Event`, starting with a lower case letter. The function gets the event object, whose methods are in the class listed. `init.js` also has the `initReady` hook, which runs once every script has loaded.

<!-- generated hooks -->

| Hook | Event class |
| :--- | :--- |
| `command` | `tv.phantombot.event.command.CommandEvent` |
| `consoleInput` | `tv.phantombot.event.console.ConsoleInputEvent` |
| `discordChannelCommand` | `tv.phantombot.event.discord.channel.DiscordChannelCommandEvent` |
| `discordChannelJoin` | `tv.phantombot.event.discord.channel.DiscordChannelJoinEvent` |
| `discordChannelMessage` | `tv.phantombot.event.discord.channel.DiscordChannelMessageEvent` |
| `discordChannelPart` | `tv.phantombot.event.discord.channel.DiscordChannelPartEvent` |
| `discordGuildCreate` | `tv.phantombot.event.discord.ready.DiscordGuildCreateEvent` |
| `discordMessageReaction` | `tv.phantombot.event.discord.reaction.DiscordMessageReactionEvent` |
| `discordReady` | `tv.phantombot.event.discord.ready.DiscordReadyEvent` |
| `discordRoleCreated` | `tv.phantombot.event.discord.role.DiscordRoleCreatedEvent` |
| `discordRoleDeleted` | `tv.phantombot.event.discord.role.DiscordRoleDeletedEvent` |
| `discordRoleUpdated` | `tv.phantombot.event.discord.role.DiscordRoleUpdatedEvent` |
| `discordUserAudioChannelJoin` | `tv.phantombot.event.discord.useraudiochannel.DiscordUserAudioChannelJoinEvent` |
| `discordUserAudioChannelPart` | `tv.phantombot.event.discord.useraudiochannel.DiscordUserAudioChannelPartEvent` |
| `emotesCacheUpdated` | `tv.phantombot.event.emotes.EmotesCacheUpdatedEvent` |
| `emotesGet` | `tv.phantombot.event.emotes.EmotesGetEvent` |
| `eventSubAdBreakBegin` | `tv.phantombot.event.eventsub.channel.ad_break.EventSubAdBreakBeginEvent` |
| `eventSubAutomodMessageHold` | `tv.phantombot.event.eventsub.automod.message.EventSubAutomodMessageHoldEvent` |
| `eventSubAutomodMessageUpdate` | `tv.phantombot.event.eventsub.automod.message.EventSubAutomodMessageUpdateEvent` |
| `eventSubChannelCustomPowerUpRedemptionAdd` | `tv.phantombot.event.eventsub.channel.power_ups.redemption.EventSubChannelCustomPowerUpRedemptionAddEvent` |
| `eventSubChannelFollow` | `tv.phantombot.event.eventsub.channel.EventSubChannelFollowEvent` |
| `eventSubChannelModerate` | `tv.phantombot.event.eventsub.channel.EventSubChannelModerateEvent` |
| `eventSubChannelPointsCustomRewardRedemptionAdd` | `tv.phantombot.event.eventsub.channel.channel_points.redemption.EventSubChannelPointsCustomRewardRedemptionAddEvent` |
| `eventSubChannelUpdate` | `tv.phantombot.event.eventsub.channel.EventSubChannelUpdateEvent` |
| `eventSubDisconnected` | `tv.phantombot.event.eventsub.EventSubDisconnectedEvent` |
| `eventSubPredictionBegin` | `tv.phantombot.event.eventsub.channel.prediction.EventSubPredictionBeginEvent` |
| `eventSubPredictionEnd` | `tv.phantombot.event.eventsub.channel.prediction.EventSubPredictionEndEvent` |
| `eventSubPredictionLock` | `tv.phantombot.event.eventsub.channel.prediction.EventSubPredictionLockEvent` |
| `eventSubPredictionProgress` | `tv.phantombot.event.eventsub.channel.prediction.EventSubPredictionProgressEvent` |
| `eventSubRevocation` | `tv.phantombot.event.eventsub.EventSubRevocationEvent` |
| `eventSubStreamOffline` | `tv.phantombot.event.eventsub.stream.EventSubStreamOfflineEvent` |
| `eventSubStreamOnline` | `tv.phantombot.event.eventsub.stream.EventSubStreamOnlineEvent` |
| `eventSubTest` | `tv.phantombot.event.eventsub.EventSubTestEvent` |
| `eventSubWelcome` | `tv.phantombot.event.eventsub.EventSubWelcomeEvent` |
| `ircChannelJoin` | `tv.phantombot.event.irc.channel.IrcChannelJoinEvent` |
| `ircChannelLeave` | `tv.phantombot.event.irc.channel.IrcChannelLeaveEvent` |
| `ircChannelMessage` | `tv.phantombot.event.irc.message.IrcChannelMessageEvent` |
| `ircChannelUserMode` | `tv.phantombot.event.irc.channel.IrcChannelUserModeEvent` |
| `ircChannelUsersUpdate` | `tv.phantombot.event.irc.channel.IrcChannelUsersUpdateEvent` |
| `ircClearchat` | `tv.phantombot.event.irc.clearchat.IrcClearchatEvent` |
| `ircClearmessage` | `tv.phantombot.event.irc.clearchat.IrcClearmessageEvent` |
| `ircConnectComplete` | `tv.phantombot.event.irc.complete.IrcConnectCompleteEvent` |
| `ircJoinComplete` | `tv.phantombot.event.irc.complete.IrcJoinCompleteEvent` |
| `ircModeration` | `tv.phantombot.event.irc.message.IrcModerationEvent` |
| `ircPong` | `tv.phantombot.event.irc.IrcPongEvent` |
| `ircPrivateMessage` | `tv.phantombot.event.irc.message.IrcPrivateMessageEvent` |
| `propertiesLoaded` | `tv.phantombot.event.jvm.PropertiesLoadedEvent` |
| `propertiesReloaded` | `tv.phantombot.event.jvm.PropertiesReloadedEvent` |
| `shutdown` | `tv.phantombot.event.jvm.ShutdownEvent` |
| `socialActivity` | `tv.phantombot.event.social.SocialActivityEvent` |
| `socialReposters` | `tv.phantombot.event.social.SocialRepostersEvent` |
| `streamElements` | `tv.phantombot.event.streamelements.StreamElementsEvent` |
| `streamElementsDonation` | `tv.phantombot.event.streamelements.donate.StreamElementsDonationEvent` |
| `streamElementsDonationInitialized` | `tv.phantombot.event.streamelements.donate.StreamElementsDonationInitializedEvent` |
| `streamLabsDonation` | `tv.phantombot.event.streamlabs.donate.StreamLabsDonationEvent` |
| `streamLabsDonationInitialized` | `tv.phantombot.event.streamlabs.donate.StreamLabsDonationInitializedEvent` |
| `tipeeeStreamDonation` | `tv.phantombot.event.tipeeestream.donate.TipeeeStreamDonationEvent` |
| `tipeeeStreamDonationInitialized` | `tv.phantombot.event.tipeeestream.donate.TipeeeStreamDonationInitializedEvent` |
| `twitchAnonymousSubscriptionGift` | `tv.phantombot.event.twitch.subscriber.TwitchAnonymousSubscriptionGiftEvent` |
| `twitchBits` | `tv.phantombot.event.twitch.bits.TwitchBitsEvent` |
| `twitchBroadcasterType` | `tv.phantombot.event.twitch.TwitchBroadcasterTypeEvent` |
| `twitchClip` | `tv.phantombot.event.twitch.clip.TwitchClipEvent` |
| `twitchFollow` | `tv.phantombot.event.twitch.follower.TwitchFollowEvent` |
| `twitchFollowsInitialized` | `tv.phantombot.event.twitch.follower.TwitchFollowsInitializedEvent` |
| `twitchGameChange` | `tv.phantombot.event.twitch.gamechange.TwitchGameChangeEvent` |
| `twitchMassAnonymousSubscriptionGifted` | `tv.phantombot.event.twitch.subscriber.TwitchMassAnonymousSubscriptionGiftedEvent` |
| `twitchMassSubscriptionGifted` | `tv.phantombot.event.twitch.subscriber.TwitchMassSubscriptionGiftedEvent` |
| `twitchOAuthReauthorized` | `tv.phantombot.event.twitch.TwitchOAuthReauthorizedEvent` |
| `twitchOffline` | `tv.phantombot.event.twitch.offline.TwitchOfflineEvent` |
| `twitchOnline` | `tv.phantombot.event.twitch.online.TwitchOnlineEvent` |
| `twitchPrimeSubscriber` | `tv.phantombot.event.twitch.subscriber.TwitchPrimeSubscriberEvent` |
| `twitchRaid` | `tv.phantombot.event.twitch.raid.TwitchRaidEvent` |
| `twitchReSubscriber` | `tv.phantombot.event.twitch.subscriber.TwitchReSubscriberEvent` |
| `twitchSubscriber` | `tv.phantombot.event.twitch.subscriber.TwitchSubscriberEvent` |
| `twitchSubscriptionGift` | `tv.phantombot.event.twitch.subscriber.TwitchSubscriptionGiftEvent` |
| `twitchTitleChange` | `tv.phantombot.event.twitch.titlechange.TwitchTitleChangeEvent` |
| `twitchUnfollow` | `tv.phantombot.event.twitch.follower.TwitchUnfollowEvent` |
| `twitchUserLoginChanged` | `tv.phantombot.event.twitch.TwitchUserLoginChangedEvent` |
| `webPanelSocketConnect` | `tv.phantombot.event.webpanel.websocket.WebPanelSocketConnectEvent` |
| `webPanelSocketUpdate` | `tv.phantombot.event.webpanel.websocket.WebPanelSocketUpdateEvent` |
| `yTPlayerConnect` | `tv.phantombot.event.ytplayer.YTPlayerConnectEvent` |
| `yTPlayerCurrentId` | `tv.phantombot.event.ytplayer.YTPlayerCurrentIdEvent` |
| `yTPlayerDeleteCurrent` | `tv.phantombot.event.ytplayer.YTPlayerDeleteCurrentEvent` |
| `yTPlayerDeletePlaylistByID` | `tv.phantombot.event.ytplayer.YTPlayerDeletePlaylistByIDEvent` |
| `yTPlayerDeleteSR` | `tv.phantombot.event.ytplayer.YTPlayerDeleteSREvent` |
| `yTPlayerDisconnect` | `tv.phantombot.event.ytplayer.YTPlayerDisconnectEvent` |
| `yTPlayerLoadPlaylist` | `tv.phantombot.event.ytplayer.YTPlayerLoadPlaylistEvent` |
| `yTPlayerRandomize` | `tv.phantombot.event.ytplayer.YTPlayerRandomizeEvent` |
| `yTPlayerRequestCurrentSong` | `tv.phantombot.event.ytplayer.YTPlayerRequestCurrentSongEvent` |
| `yTPlayerRequestPlaylist` | `tv.phantombot.event.ytplayer.YTPlayerRequestPlaylistEvent` |
| `yTPlayerRequestSonglist` | `tv.phantombot.event.ytplayer.YTPlayerRequestSonglistEvent` |
| `yTPlayerSkipSong` | `tv.phantombot.event.ytplayer.YTPlayerSkipSongEvent` |
| `yTPlayerSongRequest` | `tv.phantombot.event.ytplayer.YTPlayerSongRequestEvent` |
| `yTPlayerState` | `tv.phantombot.event.ytplayer.YTPlayerStateEvent` |
| `yTPlayerStealSong` | `tv.phantombot.event.ytplayer.YTPlayerStealSongEvent` |
| `yTPlayerVolume` | `tv.phantombot.event.ytplayer.YTPlayerVolumeEvent` |

<!-- end generated -->

## $api and $script

`$api` is the script engine, and `$script` is the script that is running. Some of `$api`'s methods take the calling script first; pass `$script` there. Most scripts do not need them: `$.bind` and `$.bot.loadScript` in `init.js` use them for you.

### $api

<!-- generated api -->

| Method | Returns |
| :--- | :--- |
| `exists(String)` | `boolean` |
| `findFiles(String, String)` | `List` |
| `formatEventName(String)` | `String` |
| `getEventNames()` | `List` |
| `getScript(Script, String)` | `Script` |
| `isDirectory(String)` | `boolean` |
| `loadScript(Script, String)` | `void` |
| `loadScriptR(Script, String)` | `Script` |
| `on(Script, String, ScriptEventHandler)` | `void` |
| `reloadScriptR(Script, String)` | `Script` |

<!-- end generated -->

### $script

<!-- generated script -->

| Method | Returns |
| :--- | :--- |
| `destroyables()` | `List` |
| `doDestroyables()` | `void` |
| `getFile()` | `File` |
| `getLastModified()` | `long` |
| `getPath()` | `String` |
| `getRealFileName()` | `String` |
| `isKilled()` | `boolean` |
| `kill()` | `void` |
| `load()` | `void` |
| `reload()` | `void` |
| `reload(boolean)` | `void` |
| `setLastModified(long)` | `void` |

<!-- end generated -->

## Web socket globals

`$.panelsocketserver`, `$.alertspollssocket` and `$.ytplayer` send messages to the web panel, to the alerts and polls overlay and to the Song Requests player. `$.alertspollssocket` is always there. `$.panelsocketserver` is `null` when the web server is off, and `$.ytplayer` when Song Requests (`musicenable`) is off, so check those two before using them:

```javascript
$.alertspollssocket.alertImage('wave.gif');
if ($.ytplayer !== null) {
    $.ytplayer.pause();
}
```

<!-- generated sockets -->

| Global | Method | Returns |
| :--- | :--- | :--- |
| `$.ytplayer` | `currentId()` | `void` |
| `$.ytplayer` | `getPlayerState()` | `int` |
| `$.ytplayer` | `getVolume()` | `int` |
| `$.ytplayer` | `pause()` | `void` |
| `$.ytplayer` | `play(String, String, String, String, int)` | `void` |
| `$.ytplayer` | `sendJSONToAll(String)` | `void` |
| `$.ytplayer` | `setVolume(int)` | `void` |
| `$.panelsocketserver` | `doAudioHooksUpdate()` | `void` |
| `$.panelsocketserver` | `panelNotification(String, String)` | `void` |
| `$.panelsocketserver` | `panelNotification(String, String, String)` | `void` |
| `$.panelsocketserver` | `panelNotification(String, String, String, Integer)` | `void` |
| `$.panelsocketserver` | `panelNotification(String, String, String, Integer, Integer)` | `void` |
| `$.panelsocketserver` | `panelNotification(String, String, String, Integer, Integer, Boolean)` | `void` |
| `$.panelsocketserver` | `panelNotification(WsSession, String, String, String, Integer, Integer, Boolean)` | `void` |
| `$.panelsocketserver` | `sendAck(String)` | `void` |
| `$.panelsocketserver` | `sendArray(String, List)` | `void` |
| `$.panelsocketserver` | `sendJSONToAll(String)` | `void` |
| `$.panelsocketserver` | `sendObject(String, Map)` | `void` |
| `$.alertspollssocket` | `alertImage(String)` | `void` |
| `$.alertspollssocket` | `alertImage(String, String, boolean, boolean)` | `void` |
| `$.alertspollssocket` | `alertText(String)` | `void` |
| `$.alertspollssocket` | `alertText(String, String)` | `void` |
| `$.alertspollssocket` | `alertText(String, String, float)` | `void` |
| `$.alertspollssocket` | `alertText(String, float)` | `void` |
| `$.alertspollssocket` | `playVideo(String)` | `void` |
| `$.alertspollssocket` | `playVideo(String, boolean)` | `void` |
| `$.alertspollssocket` | `playVideo(String, int)` | `void` |
| `$.alertspollssocket` | `playVideo(String, int, boolean)` | `void` |
| `$.alertspollssocket` | `sendJSONToAll(String)` | `void` |
| `$.alertspollssocket` | `sendMacro(String)` | `void` |
| `$.alertspollssocket` | `stopMedia()` | `void` |
| `$.alertspollssocket` | `stopMedia(String)` | `void` |
| `$.alertspollssocket` | `triggerAudioPanel(String)` | `void` |
| `$.alertspollssocket` | `triggerAudioPanel(String, boolean)` | `void` |
| `$.alertspollssocket` | `triggerAudioPanel(String, float)` | `void` |
| `$.alertspollssocket` | `triggerAudioPanel(String, float, boolean)` | `void` |
| `$.alertspollssocket` | `triggerEmote(String)` | `void` |
| `$.alertspollssocket` | `triggerEmote(String, String)` | `void` |
| `$.alertspollssocket` | `triggerEmote(String, int)` | `void` |
| `$.alertspollssocket` | `triggerEmote(String, int, String)` | `void` |
| `$.alertspollssocket` | `triggerEmote(String, int, String, String)` | `void` |
| `$.alertspollssocket` | `triggerEmote(String, int, String, String, boolean)` | `void` |
| `$.alertspollssocket` | `triggerEmote(String, int, String, boolean)` | `void` |
| `$.alertspollssocket` | `triggerEmoteAnimation(String, int, String, String, int, boolean)` | `void` |
| `$.alertspollssocket` | `triggerEmotes(String)` | `void` |
| `$.alertspollssocket` | `triggerEmotes(String[], String)` | `void` |

<!-- end generated -->

## Java classes

A script may use any Java class through `Packages`, or `java.` and the other top-level packages Rhino knows, such as `java.util.concurrent.locks.ReentrantLock`, `org.json.JSONObject` or the Discord4J classes.

Of the bot's own classes, those below are part of the script API: helpers that keep no state of the bot, values and constants, and the classes a script creates with `new`, such as events and EventSub subscriptions. Reach everything else of the bot through the `$` globals above. Other classes can still be named through `Packages`, but they are not part of the API and can change in any version. Apart from `SectionVariableValueTable.instance(name)`, scripts no longer get anything of the bot from a static `instance()`.

<!-- generated java -->

| Class or package | What scripts use it for |
| :--- | :--- |
| `tv.phantombot.app.RuntimeFlags` | Whether debug mode and silent script loading are on |
| `tv.phantombot.console.debug` | Lines for the console and the debug log, shown only in debug mode |
| `tv.phantombot.console.err` | Error lines and stack traces for the console and the error log |
| `tv.phantombot.console.out` | Lines for the console and the core log |
| `tv.phantombot.console.warn` | Warning lines for the console and the warning log |
| `tv.phantombot.console.Logger` | Its LogType values, for $.logger.log |
| `tv.phantombot.datastore.SectionVariableValueTable` | A table of sections, keys and values; the greeting system gets its cooldown table with SectionVariableValueTable.instance(name) |
| `tv.phantombot.discord.DiscordAPI.ConnectionState` | The states $.discordAPI.getConnectionState() returns |
| `tv.phantombot.discord.util.EmbedBuilder` | Builds Discord embeds |
| `tv.phantombot.event.*` | Event classes, to create and post with $.eventBus |
| `tv.phantombot.integrations.social.SocialLinkCard` | The link card attached to an automatic social post |
| `tv.phantombot.net.http.HttpClient` | Sends HTTP requests; $.api.request uses it |
| `tv.phantombot.net.http.URIUtil` | Builds a URI from text and logs one that cannot be read |
| `tv.phantombot.script.EmojiProcessor` | Finds emoji in chat messages |
| `tv.phantombot.script.JSFileSystem` | Reads, writes and lists files in the bot folder |
| `tv.phantombot.twitch.eventsub.subscriptions.*` | EventSub subscription types and their values; make one with new and pass it to $.eventSub.create |
| `tv.phantombot.twitch.helix.Helix.CustomRewardRedemptionStatus` | The redemption states $.helix takes |
| `tv.phantombot.twitch.helix.Helix.PredictionStatus` | The prediction states $.helix takes |
| `tv.phantombot.util.DurationString` | Reads and writes durations such as 1h30m |
| `tv.phantombot.util.PathValidator` | Checks that a path stays inside the folders scripts may use |
| `tv.phantombot.util.PatternDetector` | Finds links, emotes and other patterns in chat messages |
| `tv.phantombot.util.Reflect` | The bot's memory use (the stress tools) |
| `tv.phantombot.util.crypto.Digest` | Hashes, and compares secrets in constant time |

<!-- end generated -->

## Changing the API

For contributors: the tests of the bot keep this API from changing by accident. They fail when a script names a class or member that does not exist or a class of the bot that is not on the list above, when a hook name changes, or when a member of a web socket global is removed. They also check that this page matches the bot. The lists they read are in `src/test/resources/contract/`:

- `script-java-allowlist.txt`: the bot's classes scripts may name, with what each is for
- `script-global-descriptions.txt`: the descriptions in the tables of `$` globals
- `event-hooks.txt`: the hook names
- `script-facades.txt`: the members of the web socket globals

After changing a global, a hook or one of these lists, run `./gradlew test -Pupdate.docs` to update the tables on this page.
