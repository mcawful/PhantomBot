# Updating custom scripts

This version of the bot reorganizes its Java code: the classes moved into packages under `tv.phantombot`, and the bot's services are now Spring beans instead of objects you get from a static `instance()` method. Most custom scripts keep working. A script needs changes only if it names one of the bot's Java classes through `Packages`, or calls `instance()`.

This page lists what changed and what to use instead. The [Script API](guide=content/developerdocs/scriptapi "##guide_link") page describes what scripts can use now.

&nbsp;

<!-- toc -->

<!-- tocstop -->

&nbsp;

<!-- table -->

## What did not change

- The functions the shipped scripts add to `$`, such as `$.say`, `$.bind`, `$.getIniDbString` and `$.registerChatCommand`.
- Every `$` global the bot gave before, with the same name, except `$.isPrerelease`. `$.username` and `$.usernameCache` are now script objects that ask `$.viewer`. They keep the methods the shipped scripts use; the ones they lost are under [Other changes](guide=content/developerdocs/scriptmigration&jumpto=other-changes "##guide_link").
- The hook names, and the event classes with their packages (`tv.phantombot.event`).
- `$api` and `$script`.
- The methods scripts call on `$.panelsocketserver`, `$.alertspollssocket` and `$.ytplayer`, listed under [Web socket globals](guide=content/developerdocs/scriptapi&jumpto=web-socket-globals "##guide_link"). The few that were removed are under [Other changes](guide=content/developerdocs/scriptmigration&jumpto=other-changes "##guide_link").
- The Java standard library and the other libraries, such as `org.json` and Discord4J.
- The `datastore` setting: `H2Store2`, `MySQLStore2`, `MariaDBStore2` and `SQLiteStore2` still work, also written with their old package, such as `com.gmt2001.datastore2.H2Store2`, and so do the older names such as `H2Store` and `SQLite3Store`.

The bot also gives scripts new globals for things they used to reach through `instance()`: `$.chat`, `$.eventBus`, `$.eventSub`, `$.jsTimers`, `$.logger` and `$.twitchValidate`.

## Finding what to change

Search your scripts for these patterns (as regular expressions). Each match needs a look:

- `\b(Packages\.)?com\.(gmt2001|illusionaryone|scaniatv|mcawful)\b`: a class that moved or was removed
- `\b(Packages\.)?tv\.phantombot\.(Caseless\w+|ConfigurationManager|cache|httpserver|panel|scripts|twitch\.api|twitch\.irc|ytplayer)\b`: a class that moved or was removed
- `\b(Packages\.)?tv\.phantombot\.PhantomBot\b`: a method of `PhantomBot` that moved
- `\btv\.phantombot\.discord\.DiscordAPI\.`: a static method of `DiscordAPI`, now on `$.discordAPI`
- `\.instance\(\)`: a static `instance()` that is gone, except on `CaselessProperties`, `EventBus`, `Logger`, the database table classes and `SectionVariableValueTable`
- `\.(create|delete|deleteAll)\(\)`: an EventSub subscription created or deleted on its own
- `\$\.isPrerelease`

Also look up each method under [Other changes](guide=content/developerdocs/scriptmigration&jumpto=other-changes "##guide_link") that your scripts call.

Of the bot's own classes, only a short list of helpers, values and classes a script creates with `new` is part of the script API now; see [Java classes](guide=content/developerdocs/scriptapi&jumpto=java-classes "##guide_link") on the Script API page. Reach everything else through the `$` globals.

To keep one script working on both this version and older ones, test for a global that is new in this version, such as `$.chat`:

```javascript
if ($.chat !== undefined) {
    $.chat.getSession().say('Hello!');
} else {
    Packages.tv.phantombot.PhantomBot.instance().getSession().say('Hello!');
}
```

## Classes you got with instance()

Scripts use the global in the second column. Java code built into the bot gets the object through its constructor, or keeps a static `instance()` where the table says so. A custom datastore driver can not be given objects this way; see [Custom datastores](guide=content/developerdocs/scriptmigration&jumpto=custom-datastores "##guide_link").

<!-- checked singletons -->

| Old class | In scripts | In Java |
| :--- | :--- | :--- |
| `com.gmt2001.JSTimers` | `$.jsTimers` | Inject `tv.phantombot.script.JSTimers` |
| `com.gmt2001.TwitchAPIv5` | `$.twitch` | Inject `tv.phantombot.twitch.helix.TwitchAPIv5` |
| `com.gmt2001.UncaughtExceptionHandler` | Not for scripts | Nothing; the bot sets it at start |
| `com.gmt2001.datastore.DataStore` | `$.inidb` | Inject `tv.phantombot.datastore.DataStore` |
| `com.gmt2001.datastore2.Datastore2` | `$.datastore` | Inject `tv.phantombot.datastore2.Datastore2` |
| `com.gmt2001.datastore2.meta.TableVersion` | Not for scripts | `tv.phantombot.datastore2.meta.TableVersion.instance()`, kept for jOOQ |
| `com.gmt2001.httpwsserver.HTTPWSServer` | Not for scripts | Inject `tv.phantombot.web.server.HTTPWSServer` |
| `com.gmt2001.httpwsserver.auth.WsNoAuthenticationHandler` | Not for scripts | Inject `tv.phantombot.web.security.WsNoAuthenticationHandler` |
| `com.gmt2001.module.ModuleVersionTable` | Not for scripts | `tv.phantombot.module.ModuleVersionTable.instance()`, kept for jOOQ |
| `com.gmt2001.twitch.cache.ViewerCache` | `$.viewer` | Inject `tv.phantombot.twitch.cache.ViewerCache` |
| `com.gmt2001.twitch.eventsub.EventSub` | `$.eventSub` | Inject `tv.phantombot.twitch.eventsub.EventSub` |
| `com.gmt2001.util.Reflect` | `Packages.tv.phantombot.util.Reflect` (static methods only) | Inject `tv.phantombot.util.Reflect` |
| `com.gmt2001.util.RestartRunner` | Not for scripts | Inject `tv.phantombot.app.RestartRunner` |
| `com.illusionaryone.Logger` | `$.logger` | Inject `tv.phantombot.console.Logger`; `instance()` is kept for code that runs before or after Spring |
| `com.illusionaryone.StreamLabsAPI` | `$.streamLabsAPI` | Inject `tv.phantombot.integrations.streamlabs.StreamLabsAPI` |
| `com.illusionaryone.YouTubeAPIv3` | `$.youtube` | Inject `tv.phantombot.integrations.youtube.YouTubeAPIv3` |
| `com.mcawful.PanelPasskeySetupTable` | Not for scripts | `tv.phantombot.web.passkeys.PanelPasskeySetupTable.instance()`, kept for jOOQ |
| `com.mcawful.PanelPasskeyTable` | Not for scripts | `tv.phantombot.web.passkeys.PanelPasskeyTable.instance()`, kept for jOOQ |
| `com.mcawful.social.SocialPlatformRegistry` | `$.socialPlatforms` | Inject `tv.phantombot.integrations.social.SocialPlatformRegistry` |
| `com.mcawful.social.SocialPoller` | Not for scripts | Inject `tv.phantombot.integrations.social.SocialPoller` |
| `com.mcawful.social.bluesky.BlueskyPlatform` | `$.socialPlatforms` | Inject `tv.phantombot.integrations.social.bluesky.BlueskyPlatform` |
| `com.scaniatv.StreamElementsAPIv2` | Not for scripts | Inject `tv.phantombot.integrations.streamelements.StreamElementsAPIv2` |
| `com.scaniatv.TipeeeStreamAPIv1` | Not for scripts | Inject `tv.phantombot.integrations.tipeeestream.TipeeeStreamAPIv1` |
| `tv.phantombot.CaselessCommandLineArguments` | Not for scripts | Inject `tv.phantombot.config.CaselessCommandLineArguments` |
| `tv.phantombot.CaselessProperties` | Not for scripts | Inject `tv.phantombot.config.CaselessProperties`, or the settings class of the area, such as `tv.phantombot.twitch.TwitchSettings`; `instance()` is kept for code that runs before or after Spring |
| `tv.phantombot.PhantomBot` | See the next table | See the next table |
| `tv.phantombot.cache.DonationsCache` | Not for scripts | Inject `tv.phantombot.integrations.streamlabs.DonationsCache` |
| `tv.phantombot.cache.EmotesCache` | `$.emotes` | Inject `tv.phantombot.twitch.emotes.EmotesCache` |
| `tv.phantombot.cache.FollowersCache` | `$.followers` | Inject `tv.phantombot.twitch.cache.FollowersCache` |
| `tv.phantombot.cache.StreamElementsCache` | Not for scripts | Inject `tv.phantombot.integrations.streamelements.StreamElementsCache` |
| `tv.phantombot.cache.TipeeeStreamCache` | Not for scripts | Inject `tv.phantombot.integrations.tipeeestream.TipeeeStreamCache` |
| `tv.phantombot.cache.TwitchCache` | `$.twitchcache` | Inject `tv.phantombot.twitch.cache.TwitchCache` |
| `tv.phantombot.console.ConsoleEventHandler` | Not for scripts | Inject `tv.phantombot.console.commands.ConsoleCommandRegistry`, or add a `tv.phantombot.console.commands.ConsoleCommand` bean |
| `tv.phantombot.discord.DiscordAPI` | `$.discordAPI` | Inject `tv.phantombot.discord.DiscordAPI` |
| `tv.phantombot.event.EventBus` | `$.eventBus` | Inject `tv.phantombot.event.EventBus`; `instance()` is kept for code that runs before or after Spring |
| `tv.phantombot.panel.PanelUser.PanelUserTable` | Not for scripts | `tv.phantombot.web.panel.user.PanelUserTable.instance()`, kept for jOOQ |
| `tv.phantombot.script.ScriptApi` | `$api` | Inject `tv.phantombot.script.ScriptApi` |
| `tv.phantombot.script.ScriptEventManager` | Not for scripts | Inject `tv.phantombot.script.ScriptEventManager` |
| `tv.phantombot.script.ScriptFileWatcher` | Not for scripts | Inject `tv.phantombot.script.ScriptFileWatcher` |
| `tv.phantombot.twitch.api.Helix` | `$.helix` | Inject `tv.phantombot.twitch.helix.Helix` |
| `tv.phantombot.twitch.api.TwitchValidate` | `$.twitchValidate` | Inject `tv.phantombot.twitch.auth.TwitchValidate` |
| `tv.phantombot.twitch.emotes.BttvApiV3` | Not for scripts | Inject `tv.phantombot.twitch.emotes.BttvApiV3` |
| `tv.phantombot.twitch.emotes.FrankerFacezApiV1` | Not for scripts | Inject `tv.phantombot.twitch.emotes.FrankerFacezApiV1` |
| `tv.phantombot.twitch.emotes.SevenTVAPIv3` | Not for scripts | Inject `tv.phantombot.twitch.emotes.SevenTVAPIv3` |

<!-- end checked -->

### PhantomBot

`tv.phantombot.PhantomBot` now only starts and stops the bot. Its other methods moved:

<!-- checked phantombot -->

| Old | In scripts | In Java |
| :--- | :--- | :--- |
| `PhantomBot.instance().getSession()` | `$.chat.getSession()` | `tv.phantombot.twitch.tmi.ChatConnectionService.getSession()` |
| `PhantomBot.instance().getTMI()` | `$.chat.getTMI()` | `tv.phantombot.twitch.tmi.ChatConnectionService.getTMI()` |
| `PhantomBot.instance().reconnect()` | `$.chat.reconnect()` | `tv.phantombot.twitch.tmi.ChatConnectionService.reconnect()` |
| `PhantomBot.instance().getBotName()` | `$.botName` | `tv.phantombot.twitch.BotIdentity.getBotName()` |
| `PhantomBot.instance().getChannelName()` | `$.channelName` | `tv.phantombot.twitch.BotIdentity.getChannelName()` |
| `PhantomBot.instance().hasDiscordToken()` | `$.hasDiscordToken` | `tv.phantombot.twitch.BotIdentity.hasDiscordToken()` |
| `PhantomBot.instance().getDataStore()` | `$.inidb` | Inject `tv.phantombot.datastore.DataStore` |
| `PhantomBot.instance().getProperties()` | Not for scripts | Inject `tv.phantombot.config.CaselessProperties` |
| `PhantomBot.instance().validateOAuth()`, `getAuthFlow()`, `getAppFlow()` | Not for scripts | `tv.phantombot.twitch.auth.TwitchAuthService` |
| `PhantomBot.instance().handleCommand(...)`, `handleCommandSync(...)` | Not for scripts | `tv.phantombot.script.CommandDispatcher` |
| `PhantomBot.instance().reloadProperties()` | Not for scripts | Nothing; the bot reloads them when a `CaselessProperties` transaction is committed |
| `PhantomBot.instance().isNightly()` | `$.isNightly` | `tv.phantombot.app.BotInfo.isNightly()` |
| `PhantomBot.instance().isPrerelease()`, `$.isPrerelease` | Not for scripts | Nothing; no published build set it to true |
| `PhantomBot.getEnableDebugging()` | `Packages.tv.phantombot.app.RuntimeFlags.isDebugging()` | `tv.phantombot.app.RuntimeFlags.isDebugging()` |
| `PhantomBot.getEnableDebuggingLogOnly()` | `Packages.tv.phantombot.app.RuntimeFlags.isDebuggingLogOnly()` | `tv.phantombot.app.RuntimeFlags.isDebuggingLogOnly()` |
| `PhantomBot.getSilentScriptsLoad()` | `Packages.tv.phantombot.app.RuntimeFlags.isSilentScriptsLoad()` | `tv.phantombot.app.RuntimeFlags.isSilentScriptsLoad()` |
| `PhantomBot.getReloadScripts()` | `Packages.tv.phantombot.app.RuntimeFlags.isReloadScripts()` | `tv.phantombot.app.RuntimeFlags.isReloadScripts()` |
| `PhantomBot.getEnableRhinoDebugger()` | Not for scripts | `tv.phantombot.app.RuntimeFlags.isRhinoDebugger()` |
| `PhantomBot.setDebugging(...)`, `setDebuggingLogOnly(...)` | Not for scripts | `tv.phantombot.app.RuntimeFlags.setDebugging(...)`, `setDebuggingLogOnly(...)` |
| `PhantomBot.instance().isExiting()`, `PhantomBot.isInExitState()` | Not for scripts | `tv.phantombot.app.BotState.isExiting()` |
| `PhantomBot.exitOK()`, `exitError()` | Not for scripts | `tv.phantombot.app.BotExit.ok()`, `error()` |
| `PhantomBot.generateRandomString(...)` | Not for scripts | `tv.phantombot.util.RandomStrings.generate(...)` |
| `PhantomBot.getTimeZone()`, `getTimeZoneId()` | Not for scripts | `tv.phantombot.util.TimeZones.name()`, `zoneId()` |
| `PhantomBot.getOsSuffix()` | Not for scripts | `tv.phantombot.app.BotInfo.osSuffix()` |
| `PhantomBot.instance().botVersion()`, `botRevision()`, `getBotInfo()` | `$.version` gives the version; scripts get no revision | `tv.phantombot.app.BotInfo.version()`, `revision()`, `info()` |
| `PhantomBot.instance().setTwitchCacheReady(...)` | Not for scripts | `tv.phantombot.script.ScriptGlobals.setTwitchCacheReady(...)` |

<!-- end checked -->

For example, a script that sent a chat message like this:

```javascript
Packages.tv.phantombot.PhantomBot.instance().getSession().say('Hello!');
```

now sends it like this:

```javascript
$.chat.getSession().say('Hello!');
```

## Other changes

<!-- checked members -->

| Old | Use instead |
| :--- | :--- |
| `subscription.create()`, `delete()`, `deleteAll()` on an EventSub subscription | `$.eventSub.create(subscription)`, `delete(subscription)`, `deleteAll(subscription)` |
| `subscription.isAlreadySubscribed()`, `getExistingSubscription()`, `findMatchingSubscriptionId()` and `findMatchingSubscriptionIds()` on a subscription not yet given to `$.eventSub` | Pass it to `$.eventSub.create(subscription)` first; until then they throw an `IllegalStateException` |
| `Packages.com.gmt2001.twitch.eventsub.subscriptions.Test.sendTestEvent(type, version, payload)` | `$.eventSub.sendTestEvent(type, version, payload)` |
| `$.inidb.CreateIndexes()`, `DropIndexes()`, `canBackup()`, `backupDB(...)`, `dispose()` | Nothing; back up the database with the `backupdb` console command |
| `$.twitch` methods `GetChannelFollows`, `GetChannelSubscriptions`, `GetUser`, `GetUserByID`, `GetUserFollowsChannel`, `GetEmotes`, `getChannelCreatedDate`, `getClipsToday` and `getChannelId`, and `UpdateChannel` with an `oauth` argument | The matching `$.helix` methods; nothing in the bot used them. `UpdateChannel` without `oauth` stays |
| `$.twitch` methods `SetClientID`, `SetOAuth`, `HasOAuth`, `TestAPI`, `UpdateCommunities`, `GetCommunityID`, `GetCommunities`, `getBotVerified`, `GetUserFromOauth`, `GetChatUsers` and `FixFollowedTable` | Nothing; they did nothing, returned fixed values or called Twitch endpoints that are gone |
| `$.helix.getUsersFollows(...)`, `getUsersFollowsAsync(...)` | `$.helix.getChannelFollowers(...)`; Twitch removed the old endpoint |
| `$.username.resolveBot()`, `resolveCaster()`, `getIDBot()`, `getIDCaster()`, `addUser(...)` and `removeUser(...)` | `$.username.resolve(...)` and `$.username.getID(...)` with `$.botName` or `$.channelName`; `addUser` and `removeUser` did nothing |
| `DiscordUtil.getUserWithDiscriminator(...)`, `getUserWithDiscriminatorAsync(...)` and `DiscordEvent.getDiscriminator()` | Nothing; Discord no longer has discriminators. Find a user by name with `$.discordAPI.getUser(...)` |
| `IrcChannelUsersUpdateEvent.getJoins()`, `getParts()` and its constructors without the list of chatters | Nothing; they always gave an empty list. `chatters()` gives the users in chat |
| `$.panelsocketserver` methods `handleDBQuery`, `handleDBKeysQuery`, `handleDBKeysListQuery`, `handleDBKeysByOrderQuery`, `handleDBKeysSearchQuery` and `handleDBValuesByOrderQuery`; `$.ytplayer` methods `handleDBQuery`, `handleDBUpdate` and `handleIsModuleEnabled` | Nothing; they answered the panel and the player, and were not meant for scripts |
| `$.logger`, `$.viewer` and `$.twitchcache` method `onPropertiesReloadedEvent`, `$.logger.onPropertiesLoadedEvent`, `$.eventSub.onTwitchOAuthReauthorizedEvent` and `$.socialPlatforms.onWebPanelSocketUpdateEvent` | Nothing; they were the bot's own event handlers. The log and the viewer cache follow a settings save by themselves |
| `WsAlertsPollsHandler.AUDIO_EXTS` | Java: `tv.phantombot.web.overlay.AudioHookFiles` |
| `$.twitchcache.getViews()` | Nothing; Twitch no longer gives the number, and the `(views)` tag now gives `-1` |
| `$.twitchcache.getViewerCount()` | `$.twitchcache.viewers()` |
| `$.customAPI` results as Java `HttpResponse` objects | Plain script objects with the same fields; `toString()` leaves out a user name and password in the URL, and the body |
| `DiscordAPI.getGuild()`, `getGuildId()`, `getGateway()` and the other static members of `DiscordAPI` | The same methods on `$.discordAPI`; Java code injects `tv.phantombot.discord.DiscordAPI` |
| The static methods of `PanelUserHandler` | Inject `tv.phantombot.web.panel.user.PanelUserService` |
| `WebSocketFrameHandler.registerWsHandler(...)`, `HttpServerPageHandler.registerHttpHandler(...)` and the other static methods of the old web server | Inject `tv.phantombot.web.server.WebHandlerRegistry`; scripts can no longer add web handlers |

<!-- end checked -->

## Classes that were removed

<!-- checked removed -->

| Old class | Use instead |
| :--- | :--- |
| `com.gmt2001.HttpRequest` | Scripts: `$.api.request`. Java: `tv.phantombot.net.http.HttpClient` |
| `com.gmt2001.HttpResponse` | Scripts: `$.api.request`. Java: `tv.phantombot.net.http.HttpClient` |
| `com.gmt2001.datastore.DataStoreConverter` | Nothing; it was not used |
| `com.gmt2001.datastore.H2Store` | `tv.phantombot.datastore2.H2Store2`, under `$.inidb` and `$.datastore` |
| `com.gmt2001.datastore.MariaDBStore` | `tv.phantombot.datastore2.MariaDBStore2`, under `$.inidb` and `$.datastore` |
| `com.gmt2001.datastore.MySQLStore` | `tv.phantombot.datastore2.MySQLStore2`, under `$.inidb` and `$.datastore` |
| `com.gmt2001.datastore.SqliteStore` | `tv.phantombot.datastore2.SQLiteStore2`, under `$.inidb` and `$.datastore` |
| `com.gmt2001.httpwsserver.HTTPWSServerInitializer` | Spring WebFlux; add routes through `tv.phantombot.web.server.WebHandlerRegistry` |
| `com.gmt2001.httpwsserver.WebSocketFrameHandler` | Spring WebFlux; add web sockets through `tv.phantombot.web.server.WebHandlerRegistry` |
| `com.gmt2001.httpwsserver.WsSslErrorHandler` | Spring WebFlux |
| `com.gmt2001.httpwsserver.auth.HttpAuthenticationHandler` | Spring Security; the sign-in chains are in `tv.phantombot.web.server.SignInChain` |
| `com.gmt2001.httpwsserver.auth.HttpBasicAuthenticationHandler` | Spring Security; the sign-in chains are in `tv.phantombot.web.server.SignInChain` |
| `com.gmt2001.httpwsserver.auth.HttpNoAuthenticationHandler` | Spring Security; the sign-in chains are in `tv.phantombot.web.server.SignInChain` |
| `com.gmt2001.httpwsserver.auth.HttpSharedTokenOrPasswordAuthenticationHandler` | Spring Security; the sign-in chains are in `tv.phantombot.web.server.SignInChain` |
| `com.gmt2001.util.GamesListUpdater` | Nothing; it was not used |
| `com.illusionaryone.BTTVAPIv3` | Nothing; the emotes come from `tv.phantombot.twitch.emotes.BttvApiV3` |
| `com.illusionaryone.FrankerZAPIv1` | Nothing; the emotes come from `tv.phantombot.twitch.emotes.FrankerFacezApiV1` |
| `com.mcawful.PanelPasskeyHandler` | `tv.phantombot.web.passkeys.PasskeyService` |
| `com.mcawful.PanelSessionManager` | `tv.phantombot.web.passkeys.PanelSessionStore` |
| `com.scaniatv.CustomAPI` | Scripts: `$.api.request` (`$.customAPI` still works). Java: `tv.phantombot.net.http.HttpClient` |
| `com.scaniatv.LangFileUpdater` | `tv.phantombot.web.panel.LangFileService` |
| `tv.phantombot.cache.SteamCache` | Nothing; it was not used |
| `tv.phantombot.cache.UsernameCache` | Scripts: `$.username`, now a script object that asks `$.viewer`. Java: `tv.phantombot.twitch.cache.ViewerCache` |
| `tv.phantombot.cache.ViewerListCache` | Scripts: `$.viewer`. Java: `tv.phantombot.twitch.cache.ViewerCache` |

<!-- end checked -->

## Classes that moved

Each class below has a new package, and five of them a new name. The methods scripts call on them did not change, except as described above.

<!-- checked moved -->

| Old name | New name |
| :--- | :--- |
| `com.gmt2001.Console.debug` | `tv.phantombot.console.debug` |
| `com.gmt2001.Console.err` | `tv.phantombot.console.err` |
| `com.gmt2001.Console.in` | `tv.phantombot.console.in` |
| `com.gmt2001.Console.logTimestamp` | `tv.phantombot.console.logTimestamp` |
| `com.gmt2001.Console.out` | `tv.phantombot.console.out` |
| `com.gmt2001.Console.warn` | `tv.phantombot.console.warn` |
| `com.gmt2001.JSFileSystem` | `tv.phantombot.script.JSFileSystem` |
| `com.gmt2001.JSTimers` | `tv.phantombot.script.JSTimers` |
| `com.gmt2001.PathValidator` | `tv.phantombot.util.PathValidator` |
| `com.gmt2001.PatternDetector` | `tv.phantombot.util.PatternDetector` |
| `com.gmt2001.TestData` | `tv.phantombot.web.panel.TestData` |
| `com.gmt2001.TwitchAPIv5` | `tv.phantombot.twitch.helix.TwitchAPIv5` |
| `com.gmt2001.UncaughtExceptionHandler` | `tv.phantombot.app.UncaughtExceptionHandler` |
| `com.gmt2001.datastore.DataStore` | `tv.phantombot.datastore.DataStore` |
| `com.gmt2001.datastore.KeyValue` | `tv.phantombot.datastore.KeyValue` |
| `com.gmt2001.datastore.SectionVariableValueRecord` | `tv.phantombot.datastore.SectionVariableValueRecord` |
| `com.gmt2001.datastore.SectionVariableValueTable` | `tv.phantombot.datastore.SectionVariableValueTable` |
| `com.gmt2001.datastore2.Datastore2` | `tv.phantombot.datastore2.Datastore2` |
| `com.gmt2001.datastore2.H2Store2` | `tv.phantombot.datastore2.H2Store2` |
| `com.gmt2001.datastore2.MariaDBStore2` | `tv.phantombot.datastore2.MariaDBStore2` |
| `com.gmt2001.datastore2.MySQLStore2` | `tv.phantombot.datastore2.MySQLStore2` |
| `com.gmt2001.datastore2.SQLiteStore2` | `tv.phantombot.datastore2.SQLiteStore2` |
| `com.gmt2001.datastore2.TableDoesNotExistException` | `tv.phantombot.datastore2.TableDoesNotExistException` |
| `com.gmt2001.datastore2.datatype.AbstractDatabaseMap` | `tv.phantombot.datastore2.datatype.AbstractDatabaseMap` |
| `com.gmt2001.datastore2.datatype.AttachableDataType` | `tv.phantombot.datastore2.datatype.AttachableDataType` |
| `com.gmt2001.datastore2.meta.TableVersion` | `tv.phantombot.datastore2.meta.TableVersion` |
| `com.gmt2001.datastore2.meta.TableVersionRecord` | `tv.phantombot.datastore2.meta.TableVersionRecord` |
| `com.gmt2001.datastore2.record.AttachableRecord` | `tv.phantombot.datastore2.record.AttachableRecord` |
| `com.gmt2001.datastore2.record.Record1` | `tv.phantombot.datastore2.record.Record1` |
| `com.gmt2001.datastore2.record.Record2` | `tv.phantombot.datastore2.record.Record2` |
| `com.gmt2001.datastore2.record.Record3` | `tv.phantombot.datastore2.record.Record3` |
| `com.gmt2001.datastore2.record.Record4` | `tv.phantombot.datastore2.record.Record4` |
| `com.gmt2001.datastore2.record.Record5` | `tv.phantombot.datastore2.record.Record5` |
| `com.gmt2001.datastore2.record.Record6` | `tv.phantombot.datastore2.record.Record6` |
| `com.gmt2001.datastore2.record.Record7` | `tv.phantombot.datastore2.record.Record7` |
| `com.gmt2001.datastore2.record.Record8` | `tv.phantombot.datastore2.record.Record8` |
| `com.gmt2001.dns.CompositeAddressResolverGroup` | `tv.phantombot.net.dns.CompositeAddressResolverGroup` |
| `com.gmt2001.dns.CompositeInetNameResolver` | `tv.phantombot.net.dns.CompositeInetNameResolver` |
| `com.gmt2001.dns.EventLoopDetector` | `tv.phantombot.net.dns.EventLoopDetector` |
| `com.gmt2001.httpclient.HttpClient` | `tv.phantombot.net.http.HttpClient` |
| `com.gmt2001.httpclient.HttpClientResponse` | `tv.phantombot.net.http.HttpClientResponse` |
| `com.gmt2001.httpclient.NotJSONException` | `tv.phantombot.net.http.NotJSONException` |
| `com.gmt2001.httpclient.URIUtil` | `tv.phantombot.net.http.URIUtil` |
| `com.gmt2001.httpwsserver.CatchSslExceptionHandler` | `tv.phantombot.web.server.CatchSslExceptionHandler` |
| `com.gmt2001.httpwsserver.HTTPWSServer` | `tv.phantombot.web.server.HTTPWSServer` |
| `com.gmt2001.httpwsserver.HttpOptionalSslHandler` | `tv.phantombot.web.server.HttpOptionalSslHandler` |
| `com.gmt2001.httpwsserver.HttpRequestHandler` | `tv.phantombot.web.server.HttpRequestHandler` |
| `com.gmt2001.httpwsserver.HttpServerPageHandler` | `tv.phantombot.web.server.HttpServerPageHandler` |
| `com.gmt2001.httpwsserver.HttpSslRedirectHandler` | `tv.phantombot.web.server.HttpSslRedirectHandler` |
| `com.gmt2001.httpwsserver.RequestLogger` | `tv.phantombot.web.server.RequestLogger` |
| `com.gmt2001.httpwsserver.WsFrameHandler` | `tv.phantombot.web.server.WsFrameHandler` |
| `com.gmt2001.httpwsserver.auth.WsAuthenticationHandler` | `tv.phantombot.web.security.WsAuthenticationHandler` |
| `com.gmt2001.httpwsserver.auth.WsNoAuthenticationHandler` | `tv.phantombot.web.security.WsNoAuthenticationHandler` |
| `com.gmt2001.httpwsserver.auth.WsSharedRWTokenAuthenticationHandler` | `tv.phantombot.web.security.WsSharedRWTokenAuthenticationHandler` |
| `com.gmt2001.httpwsserver.x509.SelfSignedX509CertificateGenerator` | `tv.phantombot.web.server.SelfSignedX509CertificateGenerator` |
| `com.gmt2001.module.CoreModule` | `tv.phantombot.module.CoreModule` |
| `com.gmt2001.module.Module` | `tv.phantombot.module.Module` |
| `com.gmt2001.module.ModuleVersionRecord` | `tv.phantombot.module.ModuleVersionRecord` |
| `com.gmt2001.module.ModuleVersionTable` | `tv.phantombot.module.ModuleVersionTable` |
| `com.gmt2001.ratelimiters.ExponentialBackoff` | `tv.phantombot.util.ratelimit.ExponentialBackoff` |
| `com.gmt2001.ratelimiters.WindowedRateLimiter` | `tv.phantombot.util.ratelimit.WindowedRateLimiter` |
| `com.gmt2001.ratelimiters.WindowedSwitchingRateLimiter` | `tv.phantombot.util.ratelimit.WindowedSwitchingRateLimiter` |
| `com.gmt2001.security.Digest` | `tv.phantombot.util.crypto.Digest` |
| `com.gmt2001.security.HMAC` | `tv.phantombot.util.crypto.HMAC` |
| `com.gmt2001.twitch.TwitchAuthorizationCodeFlow` | `tv.phantombot.twitch.auth.TwitchAuthorizationCodeFlow` |
| `com.gmt2001.twitch.TwitchClientCredentialsFlow` | `tv.phantombot.twitch.auth.TwitchClientCredentialsFlow` |
| `com.gmt2001.twitch.cache.Viewer` | `tv.phantombot.twitch.cache.Viewer` |
| `com.gmt2001.twitch.cache.ViewerCache` | `tv.phantombot.twitch.cache.ViewerCache` |
| `com.gmt2001.twitch.eventsub.EventSub` | `tv.phantombot.twitch.eventsub.EventSub` |
| `com.gmt2001.twitch.eventsub.EventSubInternalEvent` | `tv.phantombot.twitch.eventsub.EventSubInternalEvent` |
| `com.gmt2001.twitch.eventsub.EventSubInternalNotificationEvent` | `tv.phantombot.twitch.eventsub.EventSubInternalNotificationEvent` |
| `com.gmt2001.twitch.eventsub.EventSubInternalRevocationEvent` | `tv.phantombot.twitch.eventsub.EventSubInternalRevocationEvent` |
| `com.gmt2001.twitch.eventsub.EventSubInternalVerificationEvent` | `tv.phantombot.twitch.eventsub.EventSubInternalVerificationEvent` |
| `com.gmt2001.twitch.eventsub.EventSubSubscription` | `tv.phantombot.twitch.eventsub.EventSubSubscription` |
| `com.gmt2001.twitch.eventsub.EventSubSubscriptionType` | `tv.phantombot.twitch.eventsub.EventSubSubscriptionType` |
| `com.gmt2001.twitch.eventsub.EventSubTransport` | `tv.phantombot.twitch.eventsub.EventSubTransport` |
| `com.gmt2001.twitch.eventsub.subscriptions.Revocation` | `tv.phantombot.twitch.eventsub.subscriptions.Revocation` |
| `com.gmt2001.twitch.eventsub.subscriptions.Test` | `tv.phantombot.twitch.eventsub.subscriptions.Test` |
| `com.gmt2001.twitch.eventsub.subscriptions.automod.message.AutomodMessage` | `tv.phantombot.twitch.eventsub.subscriptions.automod.message.AutomodMessage` |
| `com.gmt2001.twitch.eventsub.subscriptions.automod.message.AutomodMessageHold` | `tv.phantombot.twitch.eventsub.subscriptions.automod.message.AutomodMessageHold` |
| `com.gmt2001.twitch.eventsub.subscriptions.automod.message.AutomodMessageUpdate` | `tv.phantombot.twitch.eventsub.subscriptions.automod.message.AutomodMessageUpdate` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.ChannelFollow` | `tv.phantombot.twitch.eventsub.subscriptions.channel.ChannelFollow` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.ChannelModerate` | `tv.phantombot.twitch.eventsub.subscriptions.channel.ChannelModerate` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.ChannelUpdate` | `tv.phantombot.twitch.eventsub.subscriptions.channel.ChannelUpdate` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.ad_break.AdBreakBegin` | `tv.phantombot.twitch.eventsub.subscriptions.channel.ad_break.AdBreakBegin` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.channel_points.redemption.ChannelPointsCustomRewardRedemptionAdd` | `tv.phantombot.twitch.eventsub.subscriptions.channel.channel_points.redemption.ChannelPointsCustomRewardRedemptionAdd` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.channel_points.redemption.ChannelPointsReward` | `tv.phantombot.twitch.eventsub.subscriptions.channel.channel_points.redemption.ChannelPointsReward` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.chat.data.MessageCheermote` | `tv.phantombot.twitch.eventsub.subscriptions.channel.chat.data.MessageCheermote` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.chat.data.MessageData` | `tv.phantombot.twitch.eventsub.subscriptions.channel.chat.data.MessageData` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.chat.data.MessageEmote` | `tv.phantombot.twitch.eventsub.subscriptions.channel.chat.data.MessageEmote` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.chat.data.MessageFragment` | `tv.phantombot.twitch.eventsub.subscriptions.channel.chat.data.MessageFragment` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.chat.data.MessageMention` | `tv.phantombot.twitch.eventsub.subscriptions.channel.chat.data.MessageMention` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.data.AutomodTermsData` | `tv.phantombot.twitch.eventsub.subscriptions.channel.data.AutomodTermsData` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.data.BanData` | `tv.phantombot.twitch.eventsub.subscriptions.channel.data.BanData` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.data.DeleteData` | `tv.phantombot.twitch.eventsub.subscriptions.channel.data.DeleteData` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.data.FollowerModeData` | `tv.phantombot.twitch.eventsub.subscriptions.channel.data.FollowerModeData` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.data.RaidData` | `tv.phantombot.twitch.eventsub.subscriptions.channel.data.RaidData` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.data.SlowModeData` | `tv.phantombot.twitch.eventsub.subscriptions.channel.data.SlowModeData` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.data.TimeoutData` | `tv.phantombot.twitch.eventsub.subscriptions.channel.data.TimeoutData` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.data.UnbanRequestData` | `tv.phantombot.twitch.eventsub.subscriptions.channel.data.UnbanRequestData` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.data.UserData` | `tv.phantombot.twitch.eventsub.subscriptions.channel.data.UserData` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.power_ups.redemption.ChannelCustomPowerUpRedemptionAdd` | `tv.phantombot.twitch.eventsub.subscriptions.channel.power_ups.redemption.ChannelCustomPowerUpRedemptionAdd` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.power_ups.redemption.PowerUpReward` | `tv.phantombot.twitch.eventsub.subscriptions.channel.power_ups.redemption.PowerUpReward` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.prediction.PredictionBegin` | `tv.phantombot.twitch.eventsub.subscriptions.channel.prediction.PredictionBegin` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.prediction.PredictionEnd` | `tv.phantombot.twitch.eventsub.subscriptions.channel.prediction.PredictionEnd` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.prediction.PredictionLock` | `tv.phantombot.twitch.eventsub.subscriptions.channel.prediction.PredictionLock` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.prediction.PredictionOutcome` | `tv.phantombot.twitch.eventsub.subscriptions.channel.prediction.PredictionOutcome` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.prediction.PredictionProgress` | `tv.phantombot.twitch.eventsub.subscriptions.channel.prediction.PredictionProgress` |
| `com.gmt2001.twitch.eventsub.subscriptions.channel.prediction.TopPredictor` | `tv.phantombot.twitch.eventsub.subscriptions.channel.prediction.TopPredictor` |
| `com.gmt2001.twitch.eventsub.subscriptions.stream.StreamOffline` | `tv.phantombot.twitch.eventsub.subscriptions.stream.StreamOffline` |
| `com.gmt2001.twitch.eventsub.subscriptions.stream.StreamOnline` | `tv.phantombot.twitch.eventsub.subscriptions.stream.StreamOnline` |
| `com.gmt2001.twitch.tmi.TMIMessage` | `tv.phantombot.twitch.tmi.TMIMessage` |
| `com.gmt2001.twitch.tmi.TMIPingPongSupplierPredicate` | `tv.phantombot.twitch.tmi.TMIPingPongSupplierPredicate` |
| `com.gmt2001.twitch.tmi.TMISlashCommands` | `tv.phantombot.twitch.tmi.TMISlashCommands` |
| `com.gmt2001.twitch.tmi.TwitchMessageInterface` | `tv.phantombot.twitch.tmi.TwitchMessageInterface` |
| `com.gmt2001.twitch.tmi.processors.AbstractTMIProcessor` | `tv.phantombot.twitch.tmi.processors.AbstractTMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.CapabilityTMIProcessor` | `tv.phantombot.twitch.tmi.processors.CapabilityTMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.ClearChatTMIProcessor` | `tv.phantombot.twitch.tmi.processors.ClearChatTMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.ClearMsgTMIProcessor` | `tv.phantombot.twitch.tmi.processors.ClearMsgTMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.GlobalUserStateTMIProcessor` | `tv.phantombot.twitch.tmi.processors.GlobalUserStateTMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.JoinTMIProcessor` | `tv.phantombot.twitch.tmi.processors.JoinTMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.NoticeTMIProcessor` | `tv.phantombot.twitch.tmi.processors.NoticeTMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.Numeric001TMIProcessor` | `tv.phantombot.twitch.tmi.processors.Numeric001TMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.Numeric353TMIProcessor` | `tv.phantombot.twitch.tmi.processors.Numeric353TMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.PartTMIProcessor` | `tv.phantombot.twitch.tmi.processors.PartTMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.PingTMIProcessor` | `tv.phantombot.twitch.tmi.processors.PingTMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.PrivMsgTMIProcessor` | `tv.phantombot.twitch.tmi.processors.PrivMsgTMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.ReconnectTMIProcessor` | `tv.phantombot.twitch.tmi.processors.ReconnectTMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.RoomStateTMIProcessor` | `tv.phantombot.twitch.tmi.processors.RoomStateTMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.UserNoticeTMIProcessor` | `tv.phantombot.twitch.tmi.processors.UserNoticeTMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.UserStateTMIProcessor` | `tv.phantombot.twitch.tmi.processors.UserStateTMIProcessor` |
| `com.gmt2001.twitch.tmi.processors.WhisperTMIProcessor` | `tv.phantombot.twitch.tmi.processors.WhisperTMIProcessor` |
| `com.gmt2001.util.DurationString` | `tv.phantombot.util.DurationString` |
| `com.gmt2001.util.LogFilter` | `tv.phantombot.console.LogFilter` |
| `com.gmt2001.util.Reflect` | `tv.phantombot.util.Reflect` |
| `com.gmt2001.util.RestartRunner` | `tv.phantombot.app.RestartRunner` |
| `com.gmt2001.util.concurrent.ExecutorService` | `tv.phantombot.scheduling.ExecutorService` |
| `com.gmt2001.wsclient.WSClient` | `tv.phantombot.net.websocket.WSClient` |
| `com.gmt2001.wsclient.WSClientInitializer` | `tv.phantombot.net.websocket.WSClientInitializer` |
| `com.gmt2001.wsclient.WebSocketFrameHandler` | `tv.phantombot.net.websocket.WebSocketFrameHandler` |
| `com.gmt2001.wsclient.WsClientCompressionHandler` | `tv.phantombot.net.websocket.WsClientCompressionHandler` |
| `com.gmt2001.wsclient.WsClientFrameHandler` | `tv.phantombot.net.websocket.WsClientFrameHandler` |
| `com.gmt2001.wspinger.PingPongSupplierPredicate` | `tv.phantombot.net.websocket.PingPongSupplierPredicate` |
| `com.gmt2001.wspinger.RFC6455PingPong` | `tv.phantombot.net.websocket.RFC6455PingPong` |
| `com.gmt2001.wspinger.WSPinger` | `tv.phantombot.net.websocket.WSPinger` |
| `com.illusionaryone.GitHubAPIv3` | `tv.phantombot.integrations.github.GitHubAPIv3` |
| `com.illusionaryone.Logger` | `tv.phantombot.console.Logger` |
| `com.illusionaryone.StreamLabsAPI` | `tv.phantombot.integrations.streamlabs.StreamLabsAPI` |
| `com.illusionaryone.YouTubeAPIv3` | `tv.phantombot.integrations.youtube.YouTubeAPIv3` |
| `com.mcawful.CustomPanelManifestCache` | `tv.phantombot.web.panel.manifest.CustomPanelManifestCache` |
| `com.mcawful.CustomPanelManifestCollector` | `tv.phantombot.web.panel.manifest.CustomPanelManifestCollector` |
| `com.mcawful.CustomPanelManifestRegistry` | `tv.phantombot.web.panel.manifest.CustomPanelManifestRegistry` |
| `com.mcawful.PanelPasskeySetupTable` | `tv.phantombot.web.passkeys.PanelPasskeySetupTable` |
| `com.mcawful.PanelPasskeyTable` | `tv.phantombot.web.passkeys.PanelPasskeyTable` |
| `com.mcawful.PasskeyVerifier` | `tv.phantombot.web.passkeys.PasskeyVerifier` |
| `com.mcawful.social.SocialFetchResult` | `tv.phantombot.integrations.social.SocialFetchResult` |
| `com.mcawful.social.SocialItem` | `tv.phantombot.integrations.social.SocialItem` |
| `com.mcawful.social.SocialLinkCard` | `tv.phantombot.integrations.social.SocialLinkCard` |
| `com.mcawful.social.SocialPlatform` | `tv.phantombot.integrations.social.SocialPlatform` |
| `com.mcawful.social.SocialPlatformRegistry` | `tv.phantombot.integrations.social.SocialPlatformRegistry` |
| `com.mcawful.social.SocialPollType` | `tv.phantombot.integrations.social.SocialPollType` |
| `com.mcawful.social.SocialPoller` | `tv.phantombot.integrations.social.SocialPoller` |
| `com.mcawful.social.SocialPostResult` | `tv.phantombot.integrations.social.SocialPostResult` |
| `com.mcawful.social.bluesky.BlueskyPlatform` | `tv.phantombot.integrations.social.bluesky.BlueskyPlatform` |
| `com.mcawful.social.bluesky.BlueskyRichText` | `tv.phantombot.integrations.social.bluesky.BlueskyRichText` |
| `com.mcawful.social.bluesky.BlueskyXrpc` | `tv.phantombot.integrations.social.bluesky.BlueskyXrpc` |
| `com.scaniatv.StreamElementsAPIv2` | `tv.phantombot.integrations.streamelements.StreamElementsAPIv2` |
| `com.scaniatv.TipeeeStreamAPIv1` | `tv.phantombot.integrations.tipeeestream.TipeeeStreamAPIv1` |
| `tv.phantombot.CaselessCommandLineArguments` | `tv.phantombot.config.CaselessCommandLineArguments` |
| `tv.phantombot.CaselessProperties` | `tv.phantombot.config.CaselessProperties` |
| `tv.phantombot.ConfigurationManager` | `tv.phantombot.config.ConfigurationManager` |
| `tv.phantombot.cache.DonationsCache` | `tv.phantombot.integrations.streamlabs.DonationsCache` |
| `tv.phantombot.cache.EmotesCache` | `tv.phantombot.twitch.emotes.EmotesCache` |
| `tv.phantombot.cache.FollowersCache` | `tv.phantombot.twitch.cache.FollowersCache` |
| `tv.phantombot.cache.StreamElementsCache` | `tv.phantombot.integrations.streamelements.StreamElementsCache` |
| `tv.phantombot.cache.TipeeeStreamCache` | `tv.phantombot.integrations.tipeeestream.TipeeeStreamCache` |
| `tv.phantombot.cache.TwitchCache` | `tv.phantombot.twitch.cache.TwitchCache` |
| `tv.phantombot.cache.TwitchTeamsCache` | `tv.phantombot.twitch.cache.TwitchTeamsCache` |
| `tv.phantombot.httpserver.HTTPAuthenticatedHandler` | `tv.phantombot.web.api.ApiController` |
| `tv.phantombot.httpserver.HTTPNoAuthHandler` | `tv.phantombot.web.pages.OpenPagesController` |
| `tv.phantombot.httpserver.HTTPOAuthHandler` | `tv.phantombot.web.oauth.OAuthController` |
| `tv.phantombot.httpserver.HTTPPanelAndYTHandler` | `tv.phantombot.web.pages.PanelPagesController` |
| `tv.phantombot.httpserver.HttpSetupHandler` | `tv.phantombot.web.setup.SetupController` |
| `tv.phantombot.panel.PanelUser.PanelUser` | `tv.phantombot.web.panel.user.PanelUser` |
| `tv.phantombot.panel.PanelUser.PanelUserHandler` | `tv.phantombot.web.panel.user.PanelUserHandler` |
| `tv.phantombot.panel.PanelUser.PanelUserTable` | `tv.phantombot.web.panel.user.PanelUserTable` |
| `tv.phantombot.panel.PanelUser.PermissionConverter` | `tv.phantombot.web.panel.user.PermissionConverter` |
| `tv.phantombot.panel.PanelUser.PermissionMap` | `tv.phantombot.web.panel.user.PermissionMap` |
| `tv.phantombot.panel.WsAlertsPollsHandler` | `tv.phantombot.web.overlay.WsAlertsPollsHandler` |
| `tv.phantombot.panel.WsPanelHandler` | `tv.phantombot.web.panel.WsPanelHandler` |
| `tv.phantombot.panel.WsPanelRemoteLoginHandler` | `tv.phantombot.web.panel.WsPanelRemoteLoginHandler` |
| `tv.phantombot.scripts.handler.EmojiProcessor` | `tv.phantombot.script.EmojiProcessor` |
| `tv.phantombot.twitch.api.Helix` | `tv.phantombot.twitch.helix.Helix` |
| `tv.phantombot.twitch.api.TwitchValidate` | `tv.phantombot.twitch.auth.TwitchValidate` |
| `tv.phantombot.twitch.irc.TwitchSession` | `tv.phantombot.twitch.tmi.TwitchSession` |
| `tv.phantombot.twitch.irc.chat.utils.Message` | `tv.phantombot.twitch.tmi.Message` |
| `tv.phantombot.twitch.irc.chat.utils.MessageQueue` | `tv.phantombot.twitch.tmi.MessageQueue` |
| `tv.phantombot.ytplayer.WsYTHandler` | `tv.phantombot.web.ytplayer.WsYTHandler` |
| `tv.phantombot.ytplayer.YTPlayerState` | `tv.phantombot.web.ytplayer.YTPlayerState` |

<!-- end checked -->

## Custom datastores

A custom datastore class now extends `tv.phantombot.datastore2.Datastore2` (before: `com.gmt2001.datastore2.Datastore2`), so build it again against this version. The jar still goes in `./datastores`, and `datastore` in `botlogin.txt` still names the class. Also:

- `Datastore2.instance()` is gone. In the driver, use `this`; elsewhere, `Datastore2.current()`.
- To check whether the stream is live, use the protected `isStreamOnline()` of `Datastore2` instead of `TwitchCache.instance().isStreamOnline()`.
- The bot creates the driver with its public constructor that takes no arguments. Spring does not create it, so it gets nothing injected; read settings from `CaselessProperties.instance()`.
- A driver class must not be in the package `com.gmt2001.datastore2`: the bot reads that package name as the old name of a built-in store and looks for the class among its own.
- The bot uses jOOQ 3.21 (before: 3.19), so build against it. On records, `touched()` replaces `changed()`, which jOOQ deprecated for removal.
- `init(...)` pools the data source with HikariCP when it is also a `javax.sql.DataSource`, as the data sources of JDBC drivers are; any other data source keeps the older pool, which is deprecated. `prepareConnection(Connection)` still runs on every connection the pool hands out.
- Statements and records join a running Spring transaction of the datastore's `transactionManager()`, and `dslContext().transaction(...)` runs on that manager. `getConnection()` still gives a connection of its own, outside any transaction; the running transaction's connection comes from `DataSourceUtils.getConnection(dataSource())`.
- With HikariCP, waiting too long for a connection throws `java.sql.SQLTransientConnectionException` instead of `MiniConnectionPoolManager.TimeoutException`.
- Once the driver is created, the bot gives it the `DSLContext` that Spring Boot makes from the driver's data source, with the dialect given to `init(...)`. Do not keep the `DSLContext` from the constructor or change its configuration there; failures still throw jOOQ's exceptions.
