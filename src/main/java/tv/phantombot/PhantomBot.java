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
package tv.phantombot;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.filefilter.WildcardFileFilter;
import org.apache.commons.lang3.SystemUtils;
import org.json.JSONException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import com.gmt2001.PathValidator;
import com.gmt2001.TwitchAPIv5;
import com.gmt2001.UncaughtExceptionHandler;
import com.gmt2001.datastore.DataStore;
import com.gmt2001.datastore.SqliteStore;
import com.gmt2001.datastore2.Datastore2;
import com.gmt2001.httpclient.HttpClient;
import com.gmt2001.httpclient.URIUtil;
import com.gmt2001.httpwsserver.HTTPWSServer;
import com.gmt2001.httpwsserver.auth.WsSharedRWTokenAuthenticationHandler;
import com.gmt2001.ratelimiters.ExponentialBackoff;
import com.gmt2001.twitch.TwitchAuthorizationCodeFlow;
import com.gmt2001.twitch.TwitchClientCredentialsFlow;
import com.gmt2001.twitch.cache.ViewerCache;
import com.gmt2001.twitch.eventsub.EventSub;
import com.gmt2001.twitch.tmi.TwitchMessageInterface;
import com.gmt2001.util.Reflect;
import com.gmt2001.util.RestartRunner;
import com.gmt2001.util.concurrent.ExecutorService;
import com.illusionaryone.GitHubAPIv3;
import com.illusionaryone.StreamLabsAPI;
import com.illusionaryone.YouTubeAPIv3;
import com.mcawful.PanelPasskeyHandler;
import com.mcawful.social.SocialPlatformRegistry;
import com.mcawful.social.SocialPoller;

import io.netty.util.internal.logging.InternalLoggerFactory;
import io.netty.util.internal.logging.JdkLoggerFactory;
import net.engio.mbassy.listener.Handler;
import reactor.util.Loggers;
import tv.phantombot.CaselessProperties.Transaction;
import tv.phantombot.StopCoordinator.Step;
import tv.phantombot.cache.DonationsCache;
import tv.phantombot.cache.EmotesCache;
import tv.phantombot.cache.FollowersCache;
import tv.phantombot.cache.StreamElementsCache;
import tv.phantombot.cache.TipeeeStreamCache;
import tv.phantombot.cache.TwitchCache;
import tv.phantombot.cache.TwitchTeamsCache;
import tv.phantombot.cache.UsernameCache;
import tv.phantombot.cache.ViewerListCache;
import tv.phantombot.console.ConsoleEventHandler;
import tv.phantombot.console.ConsoleInputListener;
import tv.phantombot.discord.DiscordAPI;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.Listener;
import tv.phantombot.event.command.CommandEvent;
import tv.phantombot.event.irc.complete.IrcJoinCompleteEvent;
import tv.phantombot.event.jvm.PropertiesLoadedEvent;
import tv.phantombot.event.jvm.PropertiesReloadedEvent;
import tv.phantombot.event.jvm.ShutdownEvent;
import tv.phantombot.httpserver.HTTPAuthenticatedHandler;
import tv.phantombot.httpserver.HTTPNoAuthHandler;
import tv.phantombot.httpserver.HTTPOAuthHandler;
import tv.phantombot.httpserver.HTTPPanelAndYTHandler;
import tv.phantombot.httpserver.HttpSetupHandler;
import tv.phantombot.panel.PanelUser.PanelUser;
import tv.phantombot.panel.PanelUser.PanelUserHandler;
import tv.phantombot.panel.WsAlertsPollsHandler;
import tv.phantombot.panel.WsPanelHandler;
import tv.phantombot.panel.WsPanelRemoteLoginHandler;
import tv.phantombot.script.RhinoRuntime;
import tv.phantombot.script.Script;
import tv.phantombot.script.ScriptEventManager;
import tv.phantombot.script.ScriptManager;
import tv.phantombot.twitch.api.Helix;
import tv.phantombot.twitch.api.TwitchValidate;
import tv.phantombot.twitch.irc.TwitchSession;
import tv.phantombot.ytplayer.WsYTHandler;

@Component
public final class PhantomBot implements Listener, SmartLifecycle {

    /* Bot Information */
    private TwitchAuthorizationCodeFlow authflow;
    private TwitchClientCredentialsFlow appflow;

    /* Caches */
    private FollowersCache followersCache;
    private EmotesCache emotesCache;
    private TwitchCache twitchCache;
    private TwitchTeamsCache twitchTeamCache;
    private TipeeeStreamCache tipeeeStreamCache;
    private ViewerListCache viewerListCache;
    private StreamElementsCache streamElementCache;
    private SocialPoller socialPoller;
    public static boolean twitchCacheReady = false;

    /* Sockets */
    private WsAlertsPollsHandler alertsPollsHandler;
    private WsPanelHandler panelHandler;
    private WsYTHandler ytHandler;
    private HTTPOAuthHandler oauthHandler;
    private HTTPAuthenticatedHandler httpAuthenticatedHandler;
    private HTTPPanelAndYTHandler httpPanelHandler;
    private HttpSetupHandler httpSetupHandler;

    /* PhantomBot Information */
    private static PhantomBot instance;
    private static boolean reloadScripts = false;
    private static boolean silentScriptsLoad = false;
    private static boolean enableDebugging = false;
    private static boolean enableDebuggingLogOnly = false;
    private static boolean enableRhinoDebugger = false;
    private static boolean isInExitState = false;
    private boolean isExiting = false;
    private volatile boolean running = false;
    /**
     * Set once the web server has been created, so that {@link #onExit()} does not create it only to close it
     */
    private volatile boolean webStarted = false;

    /* Other Information */
    private TwitchSession session;
    private SecureRandom random;
    private boolean joined = false;
    private TwitchMessageInterface tmi;

    // Error codes
    // [...] by convention, a nonzero status code indicates abnormal termination. (see System.exit() JavaDoc)
    private static final int EXIT_STATUS_OK = 0;
    private static final int EXIT_STATUS_ERROR = 1;

    private ExponentialBackoff initChatBackoff = new ExponentialBackoff(5000L, 60000L);

    /**
     * PhantomBot Instance.
     *
     * @return PhantomBot The current instance of PhantomBot; {@code null} until the bot has started
     * @deprecated Inject {@link PhantomBot} with Spring instead; this method is kept for scripts and for code outside the application context
     */
    @Deprecated
    public static PhantomBot instance() {
        return instance;
    }

    /**
     * Current Repo Of PhantomBot.
     *
     * @return String The current GitHub repository version of PhantomBot.
     */
    public String repoVersion() {
        return RepoVersion.getRepoVersion();
    }

    /**
     * Current Version Of PhantomBot.
     *
     * @return String Display version of PhantomBot.
     */
    public String botVersion() {
        return "PhantomBot Version: " + RepoVersion.getPhantomBotVersion() + " (" + RepoVersion.getBuildType() + (RepoVersion.isDocker() ? ", Docker" : "") + ")";
    }

    /**
     * Used by the panel on the informations tab.
     *
     * @return String PhantomBot information for the Panel.
     */
    public String getBotInfo() {
        return botVersion() + " (Revision: " + this.repoVersion() + ")";
    }

    /**
     * Current Build Revision
     *
     * @return String The build revision of PhantomBot.
     */
    public String botRevision() {
        return "Build Revision: " + this.repoVersion();
    }

    /**
     * Only used on bot boot up for now.
     *
     * @return bot creator
     */
    public String getBotCreator() {
        return "Creator: mast3rplan";
    }

    /**
     * Only used on bot boot up for now.
     *
     * @return bot developers
     */
    public String botDevelopers() {
        return "Developers: gmt2001, Kojitsari, ScaniaTV, & IllusionaryOne";
    }

    /**
     * Only used on bot boot up for now.
     *
     * @return bot website
     */
    public String getWebSite() {
        return "https://phantombot.dev/";
    }

    /**
     * Prints a message in the bot console.
     *
     * @param message
     */
    private void print(String message) {
        com.gmt2001.Console.out.println(message);
    }

    /**
     * Check to see if YouTube Key is configured.
     *
     * @return
     */
    public boolean isYouTubeKeyEmpty() {
        return this.caselessProperties.getProperty("youtubekey", "").isEmpty();
    }

    public static void setLevel(java.util.logging.Level targetLevel) {
        java.util.logging.Logger root = java.util.logging.Logger.getLogger("");
        root.setLevel(targetLevel);
        for (java.util.logging.Handler handler : root.getHandlers()) {
            handler.setLevel(targetLevel);
        }
        System.out.println("level set: " + targetLevel.getName());
    }

    private final CaselessCommandLineArguments caselessCommandLineArguments;
    private final CaselessProperties caselessProperties;
    private final ConsoleEventHandler consoleEventHandler;
    private final ObjectProvider<Datastore2> datastore2Provider;
    private final ObjectProvider<DiscordAPI> discordApiProvider;
    private final ObjectProvider<DonationsCache> donationsCacheProvider;
    private final ObjectProvider<EmotesCache> emotesCacheProvider;
    private final EventBus eventBus;
    private final ObjectProvider<EventSub> eventSubProvider;
    private final ObjectProvider<FollowersCache> followersCacheProvider;
    private final ObjectProvider<HTTPWSServer> httpWsServerProvider;
    private final ObjectProvider<Helix> helixProvider;
    private final RestartRunner restartRunner;
    private final ObjectProvider<ScriptEventManager> scriptEventManagerProvider;
    private final ObjectProvider<SocialPlatformRegistry> socialPlatformRegistryProvider;
    private final ObjectProvider<SocialPoller> socialPollerProvider;
    private final StopCoordinator stopCoordinator;
    private final ObjectProvider<StreamElementsCache> streamElementsCacheProvider;
    private final ObjectProvider<StreamLabsAPI> streamLabsApiProvider;
    private final ObjectProvider<TipeeeStreamCache> tipeeeStreamCacheProvider;
    private final TwitchAPIv5 twitchApiV5;
    private final ObjectProvider<TwitchCache> twitchCacheProvider;
    private final ObjectProvider<TwitchValidate> twitchValidateProvider;
    private final UncaughtExceptionHandler uncaughtExceptionHandler;
    private final UsernameCache usernameCache;
    private final ObjectProvider<ViewerCache> viewerCacheProvider;
    private final YouTubeAPIv3 youTubeApi;

    /**
     * Constructor for PhantomBot object; the bot starts in {@link #start()}
     *
     * @param caselessCommandLineArguments the {@link CaselessCommandLineArguments}
     * @param caselessProperties the {@link CaselessProperties}
     * @param consoleEventHandler the {@link ConsoleEventHandler}
     * @param datastore2Provider provides the {@link Datastore2}
     * @param discordApiProvider provides the {@link DiscordAPI}
     * @param donationsCacheProvider provides the {@link DonationsCache}
     * @param emotesCacheProvider provides the {@link EmotesCache}
     * @param eventBus the {@link EventBus}
     * @param eventSubProvider provides the {@link EventSub}
     * @param followersCacheProvider provides the {@link FollowersCache}
     * @param httpWsServerProvider provides the {@link HTTPWSServer}
     * @param helixProvider provides the {@link Helix}
     * @param restartRunner the {@link RestartRunner}
     * @param scriptEventManagerProvider provides the {@link ScriptEventManager}
     * @param socialPlatformRegistryProvider provides the {@link SocialPlatformRegistry}
     * @param socialPollerProvider provides the {@link SocialPoller}
     * @param stopCoordinator the {@link StopCoordinator}
     * @param streamElementsCacheProvider provides the {@link StreamElementsCache}
     * @param streamLabsApiProvider provides the {@link StreamLabsAPI}
     * @param tipeeeStreamCacheProvider provides the {@link TipeeeStreamCache}
     * @param twitchApiV5 the {@link TwitchAPIv5}
     * @param twitchCacheProvider provides the {@link TwitchCache}
     * @param twitchValidateProvider provides the {@link TwitchValidate}
     * @param uncaughtExceptionHandler the {@link UncaughtExceptionHandler}
     * @param usernameCache the {@link UsernameCache}
     * @param viewerCacheProvider provides the {@link ViewerCache}
     * @param youTubeApi the {@link YouTubeAPIv3}
     */
    PhantomBot(CaselessCommandLineArguments caselessCommandLineArguments, CaselessProperties caselessProperties,
            ConsoleEventHandler consoleEventHandler, ObjectProvider<Datastore2> datastore2Provider, ObjectProvider<DiscordAPI> discordApiProvider,
            ObjectProvider<DonationsCache> donationsCacheProvider, ObjectProvider<EmotesCache> emotesCacheProvider, EventBus eventBus,
            ObjectProvider<EventSub> eventSubProvider, ObjectProvider<FollowersCache> followersCacheProvider,
            ObjectProvider<HTTPWSServer> httpWsServerProvider, ObjectProvider<Helix> helixProvider, RestartRunner restartRunner,
            ObjectProvider<ScriptEventManager> scriptEventManagerProvider, ObjectProvider<SocialPlatformRegistry> socialPlatformRegistryProvider,
            ObjectProvider<SocialPoller> socialPollerProvider, StopCoordinator stopCoordinator,
            ObjectProvider<StreamElementsCache> streamElementsCacheProvider, ObjectProvider<StreamLabsAPI> streamLabsApiProvider,
            ObjectProvider<TipeeeStreamCache> tipeeeStreamCacheProvider, TwitchAPIv5 twitchApiV5, ObjectProvider<TwitchCache> twitchCacheProvider,
            ObjectProvider<TwitchValidate> twitchValidateProvider, UncaughtExceptionHandler uncaughtExceptionHandler, UsernameCache usernameCache,
            ObjectProvider<ViewerCache> viewerCacheProvider, YouTubeAPIv3 youTubeApi) {
        this.caselessCommandLineArguments = caselessCommandLineArguments;
        this.caselessProperties = caselessProperties;
        this.consoleEventHandler = consoleEventHandler;
        this.datastore2Provider = datastore2Provider;
        this.discordApiProvider = discordApiProvider;
        this.donationsCacheProvider = donationsCacheProvider;
        this.emotesCacheProvider = emotesCacheProvider;
        this.eventBus = eventBus;
        this.eventSubProvider = eventSubProvider;
        this.followersCacheProvider = followersCacheProvider;
        this.httpWsServerProvider = httpWsServerProvider;
        this.helixProvider = helixProvider;
        this.restartRunner = restartRunner;
        this.scriptEventManagerProvider = scriptEventManagerProvider;
        this.socialPlatformRegistryProvider = socialPlatformRegistryProvider;
        this.socialPollerProvider = socialPollerProvider;
        this.stopCoordinator = stopCoordinator;
        this.streamElementsCacheProvider = streamElementsCacheProvider;
        this.streamLabsApiProvider = streamLabsApiProvider;
        this.tipeeeStreamCacheProvider = tipeeeStreamCacheProvider;
        this.twitchApiV5 = twitchApiV5;
        this.twitchCacheProvider = twitchCacheProvider;
        this.twitchValidateProvider = twitchValidateProvider;
        this.uncaughtExceptionHandler = uncaughtExceptionHandler;
        this.usernameCache = usernameCache;
        this.viewerCacheProvider = viewerCacheProvider;
        this.youTubeApi = youTubeApi;

    }

    /**
     * Starts the bot; Spring calls this once the application context is ready
     */
    @Override
    @SuppressWarnings({"removal"})
    public void start() {
        // debuglog turns debug output on as well, sent to the log only
        PhantomBot.enableDebugging = this.caselessProperties.getPropertyAsBoolean("debugon", false) || PhantomBot.enableDebuggingLogOnly;

        /* Set the exeption handler */
        com.gmt2001.Console.debug.println("Set uncaught exception handler");
        Thread.setDefaultUncaughtExceptionHandler(this.uncaughtExceptionHandler);

        com.gmt2001.Console.debug.println("Disable netty resolver warnings");
        java.util.logging.Logger l = java.util.logging.Logger.getLogger("io.netty.resolver.dns.DefaultDnsServerAddressStreamProvider");
        l.setLevel(java.util.logging.Level.OFF);

        /**
         * @botproperty reactordebug - If `true`, internal debugging for Reactor HTTP and WS processing is sent to the console. Default `false`
         * @botpropertycatsort reactordebug 300 900 Debug
         * @botpropertyrestart reactordebug
         */
        if (this.caselessProperties.getPropertyAsBoolean("reactordebug", false)) {
            com.gmt2001.Console.debug.println("Enable reactor debug");
            Loggers.useVerboseConsoleLoggers();
        }

        /**
         * @botproperty internaldebug - If `true`, internal debugging from JDK and other libraries are sent to the console. Default `false`
         * @botpropertycatsort internaldebug 500 900 Debug
         * @botpropertyrestart internaldebug
         */
        if (this.caselessProperties.getPropertyAsBoolean("internaldebug", false)) {
            com.gmt2001.Console.debug.println("Enable JDK debug");
            setLevel(java.util.logging.Level.ALL);
            InternalLoggerFactory.setDefaultFactory(JdkLoggerFactory.INSTANCE);
        }

        /* Start loading the bot information */
        this.print("");
        this.print(this.botVersion());
        this.print(this.botRevision());
        this.print(this.getBotCreator());
        this.print(this.botDevelopers());
        this.print(this.getWebSite());
        this.print("");
        if (RepoVersion.isStressTest()) {
            this.print("----------------");
            this.print("Stress Test Mode");
            this.print("----------------");
            this.print("");
        }

        try {
            Files.deleteIfExists(Paths.get("./logs/.placeholder"));
        } catch (IOException ex) {}

        com.gmt2001.Console.debug.println("Check and refresh User tokens");
        this.authflow = new TwitchAuthorizationCodeFlow(this.caselessProperties.getProperty("clientid"), this.caselessProperties.getProperty("clientsecret"));
        boolean authflowrefreshed = this.authflow.checkAndRefreshTokens();
        com.gmt2001.Console.debug.println("Check and refresh App token");
        this.appflow = new TwitchClientCredentialsFlow(this.caselessProperties.getProperty("clientid"), this.caselessProperties.getProperty("clientsecret"));
        this.appflow.checkAndRefreshToken(true);
        if (authflowrefreshed) {
            com.gmt2001.Console.debug.println("Reload configuration");
            ConfigurationManager.getConfiguration();
        }

        /* twitch cache */
        PhantomBot.twitchCacheReady = false;

        /* Load up a new SecureRandom for the scripts to use */
        this.random = new SecureRandom();

        if (this.caselessProperties.getProperty("datastore", "NONESTORE").equals("NONESTORE")
            && SqliteStore.hasDatabase(this.caselessProperties.getProperty("datastoreconfig", ""))
            && SqliteStore.isAvailable(this.caselessProperties.getProperty("datastoreconfig", ""))
            && SqliteStore.instance().GetFileList().length > 0) {
                com.gmt2001.Console.debug.println("Switch to SQLiteStore2");
            Transaction t = this.caselessProperties.startTransaction(CaselessProperties.Transaction.PRIORITY_MAX);
            t.setProperty("datastore", "SQLiteStore2");
            t.commit();
        }

        /* Load the datastore */
        com.gmt2001.Console.debug.println("Init Datastore2");
        Datastore2.init();

        /* Set the oauth key in the Twitch api and perform a validation. */
        com.gmt2001.Console.debug.println("Validate OAuths");
        this.validateOAuth();

        /* Check if the OS is Linux. */
        if (SystemUtils.IS_OS_LINUX && System.getProperty("interactive") == null) {
            try {
                com.gmt2001.Console.debug.println("Write PID");
                long pid = Reflect.pid();

                Files.write(Paths.get(Reflect.GetExecutionPath(), "PhantomBot." + this.getBotName() + ".pid"), Long.toString(pid).getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE,
                        StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            } catch (IOException | NumberFormatException ex) {
                com.gmt2001.Console.err.printStackTrace(ex);
            }
        }

        this.registerStopSteps();

        /* Start things and start loading the scripts. */
        com.gmt2001.Console.debug.println("Schedule init");
        ExecutorService.schedule(this::init, 250, TimeUnit.MILLISECONDS);
        PhantomBot.instance = this;
    }

    /**
     * Stops the bot; Spring calls this when the application context closes, which it does when the JVM exits
     */
    @Override
    public void stop() {
        try {
            this.onExit();
        } catch (RuntimeException ex) {
            // Spring would only report it through its own logging, which is off
            com.gmt2001.Console.err.printStackTrace(ex);
        }
    }

    /**
     * Indicates if the bot has to be stopped when the application context closes
     *
     * @return {@code true} once {@link #init()} has set the exit handler
     */
    @Override
    public boolean isRunning() {
        return this.running;
    }

    public void validateOAuth() {
        if (!this.caselessProperties.getProperty("apioauth", "").isEmpty()) {
            com.gmt2001.Console.debug.println("Validate API OAuth");
            this.helixProvider.getObject().setOAuth(this.caselessProperties.getProperty("apioauth", ""));
            this.twitchValidateProvider.getObject().validateAPI(this.caselessProperties.getProperty("apioauth", ""), "API (apioauth)");
        }

        if (!this.caselessProperties.getProperty("oauth", "").isEmpty()) {
            /* Validate the chat OAUTH token. */
            com.gmt2001.Console.debug.println("Validate Chat OAuth");
            this.twitchValidateProvider.getObject().validateChat(this.caselessProperties.getProperty("oauth"), "CHAT (oauth)");

            this.twitchValidateProvider.getObject().checkOAuthInconsistencies(this.getChannelName());
        }

        if (!this.caselessProperties.getProperty("appoauth", "").isEmpty()) {
            /* Validate the chat OAUTH token. */
            com.gmt2001.Console.debug.println("Validate App OAuth");
            this.twitchValidateProvider.getObject().validateApp(this.caselessProperties.getProperty("appoauth"), "APP (appoauth)");
        }
    }

    private void initChat() {
        if (this.caselessProperties.getProperty("channel", "").isBlank()) {
            com.gmt2001.Console.debug.println("Channel not set");
            if (ConfigurationManager.newSetup()) {
                if (!ConfigurationManager.setupStarted()) {
                    com.gmt2001.Console.warn.println();
                    com.gmt2001.Console.warn.println("Detected new installation, starting setup process...");
                    com.gmt2001.Console.warn.println();
                    ConfigurationManager.doSetup();
                }
            }
            com.gmt2001.Console.warn.println();
            com.gmt2001.Console.warn.println("Channel to join is not set");
            com.gmt2001.Console.warn
                    .println("Please go the the bots built-in setup page and set the Channel in the Admin section");
            com.gmt2001.Console.warn.println("The default URL is http://localhost:"
                    + this.caselessProperties.getPropertyAsInt("baseport", 25000) + "/setup/");
            com.gmt2001.Console.warn.println();
            com.gmt2001.Console.warn.println("The current panel username is: "
                    + this.caselessProperties.getProperty("paneluser", "panel"));
            com.gmt2001.Console.warn.println(PanelUserHandler.getConfigPasswordLine());
            com.gmt2001.Console.warn.println();
            if (!this.initChatBackoff.GetIsBackingOff()) {
                com.gmt2001.Console.warn
                        .println("Will check again in " + (this.initChatBackoff.GetNextInterval() / 1000) + " seconds");
                com.gmt2001.Console.warn.println();
                this.initChatBackoff.BackoffAsync(() -> {
                    this.initChat();
                });
            }
        } else if (!this.twitchValidateProvider.getObject().isChatValid()) {
            com.gmt2001.Console.debug.println("Bot OAuth not set");
            com.gmt2001.Console.warn.println();
            com.gmt2001.Console.warn.println("The Bot (Chat) OAuth is not set or is invalid");
            com.gmt2001.Console.warn
                    .println("Please go the the bots built-in oauth page and setup a new Bot (Chat) token");
            com.gmt2001.Console.warn.println("The default URL is http://localhost:"
                    + this.caselessProperties.getPropertyAsInt("baseport", 25000) + "/oauth/");
            com.gmt2001.Console.warn.println();
            com.gmt2001.Console.warn.println("The current panel username is: "
                    + this.caselessProperties.getProperty("paneluser", "panel"));
            com.gmt2001.Console.warn.println(PanelUserHandler.getConfigPasswordLine());
            com.gmt2001.Console.warn.println();
            if (!this.initChatBackoff.GetIsBackingOff()) {
                com.gmt2001.Console.warn
                        .println("Will check again in " + (this.initChatBackoff.GetNextInterval() / 1000) + " seconds");
                com.gmt2001.Console.warn.println();
                this.initChatBackoff.BackoffAsync(() -> {
                    this.initChat();
                });
            }
        } else if (!this.twitchValidateProvider.getObject().isAPIValid()) {
            com.gmt2001.Console.debug.println("API OAuth not set");
            com.gmt2001.Console.warn.println();
            com.gmt2001.Console.warn.println("The Broadcaster (API) OAuth is not set or is invalid");
            com.gmt2001.Console.warn
                    .println("Please go the the bots built-in oauth page and setup a new Broadcaster (API) token");
            com.gmt2001.Console.warn.println("The default URL is http://localhost:"
                    + this.caselessProperties.getPropertyAsInt("baseport", 25000) + "/oauth/");
            com.gmt2001.Console.warn.println();
            com.gmt2001.Console.warn.println("The current panel username is: "
                    + this.caselessProperties.getProperty("paneluser", "panel"));
            com.gmt2001.Console.warn.println(PanelUserHandler.getConfigPasswordLine());
            com.gmt2001.Console.warn.println();
            if (!this.initChatBackoff.GetIsBackingOff()) {
                com.gmt2001.Console.warn
                        .println("Will check again in " + (this.initChatBackoff.GetNextInterval() / 1000) + " seconds");
                com.gmt2001.Console.warn.println();
                this.initChatBackoff.BackoffAsync(() -> {
                    this.initChat();
                });
            }
        } else if (this.session == null) {
            this.initAPIsWebConfigs();
            this.initScripts();
            /* Start a session instance and then connect to WS-IRC @ Twitch. */
            com.gmt2001.Console.debug.println("Init Session");
            this.session = new TwitchSession(this.getChannelName(), this.getBotName());
            this.session.doSubscribe();

            com.gmt2001.Console.debug.println("Init TMI");
            this.tmi = new TwitchMessageInterface();
        }
    }

    /**
     * Tells you if the build is a nightly.
     *
     * @return
     */
    public boolean isNightly() {
        return RepoVersion.isNightlyBuild();
    }

    /**
     * Tells you if the build is a pre-release.
     * @deprecated This build type is not used
     */
    @Deprecated(since = "3.8.0.0", forRemoval = true)
    public boolean isPrerelease() {
        return RepoVersion.isPrereleaseBuild();
    }

    public TwitchAuthorizationCodeFlow getAuthFlow() {
        return this.authflow;
    }

    public TwitchClientCredentialsFlow getAppFlow() {
        return this.appflow;
    }

    public void reconnect() {
        if (this.session != null) {
            com.gmt2001.Console.debug.println("Reconnect session");
            this.session.reconnect();
        }

        if (this.tmi != null) {
            com.gmt2001.Console.debug.println("Reconnect TMI");
            this.tmi.reconnect();
        }

        com.gmt2001.Console.debug.println("Reconnect EventSub");
        this.eventSubProvider.getObject().reconnect();
    }

    public void reloadProperties() {
        com.gmt2001.Console.debug.println("Check Panel Login");
        this.checkPanelLogin();
        PanelUser.reloadConfigUsers();

        if (this.caselessProperties.getPropertyAsBoolean("webenable", true)) {
            PanelPasskeyHandler.printStartupSetupLink(false);
        }

        com.gmt2001.Console.debug.println("Set OAuth");
        this.helixProvider.getObject().setOAuth(this.caselessProperties.getProperty("apioauth", ""));

        if (this.httpAuthenticatedHandler != null) {
            com.gmt2001.Console.debug.println("Update Authenticated handler");
            this.httpAuthenticatedHandler.updateAuth(this.caselessProperties.getProperty("webauth"), this.getPanelOAuth().replace("oauth:", ""));
        }

        if (this.panelHandler != null) {
            com.gmt2001.Console.debug.println("Update Panel websocket handler");
            ((WsSharedRWTokenAuthenticationHandler) this.panelHandler.getAuthHandler()).setReadWriteToken(this.caselessProperties.getProperty("webauth"));
        }

        if (this.alertsPollsHandler != null) {
            com.gmt2001.Console.debug.println("Update Alerts and Polls websocket handler");
            ((WsSharedRWTokenAuthenticationHandler) this.alertsPollsHandler.getAuthHandler()).setReadWriteToken(this.caselessProperties.getProperty("webauth"));
        }

        if (this.oauthHandler != null) {
            com.gmt2001.Console.debug.println("Update OAuth handler");
            this.oauthHandler.updateAuth();
        }

        if (this.httpPanelHandler != null) {
            com.gmt2001.Console.debug.println("Update Panel handler");
            this.httpPanelHandler.updateAuth();
        }

        if (this.httpSetupHandler != null) {
            com.gmt2001.Console.debug.println("Update Setup handler");
            this.httpSetupHandler.updateAuth();
        }

        com.gmt2001.Console.debug.println("Post PropertiesReloaded");
        this.eventBus.postAsync(new PropertiesReloadedEvent());
    }

    /**
     * Enables or disables the debug mode.
     *
     * @param debug
     */
    public static void setDebugging(boolean debug) {
        if (debug) {
            com.gmt2001.Console.out.println("Debug Mode Enabled");
        }

        PhantomBot.enableDebugging = debug;
    }

    /**
     * Enables or disables log only debug mode.
     *
     * @param debug
     */
    public static void setDebuggingLogOnly(boolean debug) {
        if (debug) {
            com.gmt2001.Console.out.println("Debug Log Only Mode Enabled");
        }

        PhantomBot.enableDebugging = debug;
        PhantomBot.enableDebuggingLogOnly = debug;
    }

    /**
     * Tells you the bot name.
     *
     * @return bot name
     */
    public String getBotName() {
        return this.twitchValidateProvider.getObject().getChatLogin();
    }

    public HTTPPanelAndYTHandler getHTTPPanelAndYTHandler() {
        return this.httpPanelHandler;
    }

    public HTTPOAuthHandler getHTTPOAuthHandler() {
        return this.oauthHandler;
    }

    public HttpSetupHandler getHTTPSetupHandler() {
        return this.httpSetupHandler;
    }

    /**
     * Gets the handler of the API paths, such as {@code /dbquery}
     *
     * @return The handler; {@code null} if the web server is off or not started yet
     */
    public HTTPAuthenticatedHandler getHTTPAuthenticatedHandler() {
        return this.httpAuthenticatedHandler;
    }

    /**
     * Gives you the current data store
     *
     * @return this.dataStore
     */
    public DataStore getDataStore() {
        return DataStore.instance();
    }

    /**
     * Tells you if the bot is exiting
     *
     * @return exit
     */
    public boolean isExiting() {
        return this.isExiting;
    }

    /**
     * Gives you the channel for that channelName.
     *
     * @return
     */
    public String getChannelName() {
        /**
         * @botproperty channel - The Twitch channel the bot will operate in
         * @botpropertycatsort channel 30 10 Admin
         * @botpropertyrestart channel
         */
        return this.caselessProperties.getProperty("channel", "").toLowerCase();
    }

    /**
     * Tells you if the discord token has been set.
     *
     * @return
     */
    public boolean hasDiscordToken() {
        return !this.caselessProperties.getProperty("discord_token", "").isEmpty();
    }

    /**
     * Gives you the session for that channel.
     *
     * @return
     */
    public TwitchSession getSession() {
        return this.session;
    }

    /**
     * @return The {@link TwitchMessageInterface} for the IRC connection
     */
    public TwitchMessageInterface getTMI() {
        return this.tmi;
    }

    /**
     * Helper method to see if a module is enabled.
     *
     * @param module Module name to check for
     * @return boolean If the module is enabled or not
     */
    public boolean checkModuleEnabled(String module) {
        try {
            return this.getDataStore().GetString("modules", "", module).equals("true");
        } catch (NullPointerException ex) {
            return false;
        }
    }

    public String getDataStoreType() {
        return this.caselessProperties.getProperty("datastore", "H2Store2");
    }

    /**
     * Checks if a value is true in the datastore.
     *
     * @param table Db table to check.
     * @param key Db key to check in that table.
     * @return
     */
    public boolean checkDataStore(String table, String key) {
        try {
            return (this.getDataStore().HasKey(table, "", key) && this.getDataStore().GetString(table, "", key).equals("true"));
        } catch (NullPointerException ex) {
            return false;
        }
    }

    /**
     * Method that returns the basic bot info.
     *
     * @return
     */
    public String getBotInformation() {
        return "\r\nJava Version: " + System.getProperty("java.runtime.version") + "\r\nOS Version: " + System.getProperty("os.name") + " "
                + System.getProperty("os.version") + " (" + System.getProperty("os.arch") + ")\r\n" + this.getBotInfo() + "\r\n\r\n";
    }

    private void checkPanelLogin() {
        /**
         * @botproperty paneluser - The username to login to the panel. Default `panel`
         * @botpropertycatsort paneluser 20 40 Panel Login
         */
        /**
         * @botproperty panelpassword - The password to login to the panel. Default is a randomly generated password
         * @botpropertycatsort panelpassword 30 40 Panel Login
         */
        /**
         * @botproperty panelpasswordless - If `true`, the panel login (and its _RO and _YT logins) can only sign in with a passkey and panelpassword is not accepted anywhere. Turned on, and panelpassword removed, when the panel login adds a passkey with a setup link. Only turn it on where passkeys work (HTTPS with a trusted certificate, or http://localhost). While it has no passkey, a one-time setup link is printed in the console at startup. Default `false`
         * @botpropertycatsort panelpasswordless 35 40 Panel Login
         */
        if (this.caselessProperties.getProperty("paneluser", "").contains(":")) {
            com.gmt2001.Console.debug.println("Fix colon");
            Transaction t = this.caselessProperties.startTransaction();
            t.setProperty("paneluser", this.caselessProperties.getProperty("paneluser", "").replace(":", ""));
            t.commit();
            com.gmt2001.Console.warn.println("");
            com.gmt2001.Console.warn.println("Found a colon in panel username...");
            com.gmt2001.Console.warn.println("The panel username has been changed to: " + this.caselessProperties.getProperty("paneluser", "panel"));
            com.gmt2001.Console.warn.println("");
        }
        if (!PanelUserHandler.isConfigPasswordless() && this.caselessProperties.getProperty("panelpassword", "").isBlank()) {
            com.gmt2001.Console.debug.println("Generate password");
            String pass = PhantomBot.generateRandomString(12);
            Transaction t = this.caselessProperties.startTransaction();
            t.setProperty("panelpassword", pass);
            t.commit();
            com.gmt2001.Console.out.println("");
            com.gmt2001.Console.out.println("Did not find a panel password...");
            com.gmt2001.Console.out.println("The panel username has been set to: " + this.caselessProperties.getProperty("paneluser", "panel"));
            com.gmt2001.Console.out.println("The panel password has been set to: " + pass);
            com.gmt2001.Console.out.println("You can change this on the setup page of the bots webserver");
            com.gmt2001.Console.out.println("The default URL is http://localhost:" + this.caselessProperties.getPropertyAsInt("baseport", 25000) + "/setup/");
            com.gmt2001.Console.out.println("");
            PanelPasskeyHandler.printStartupSetupLink(true);
        }
    }

    private String getPanelOAuth() {
        String pass = this.caselessProperties.getProperty("oauth", (String) null);
        if (pass == null) {
            pass = PhantomBot.generateRandomString(12);
        }

        return pass;
    }

    /**
     * Starts the web server and registers the handlers, if {@code webenable} is on
     *
     * @return {@code false} if the port is in use and the bot has to exit
     */
    private boolean initWeb() {
        /* Is the web toggle enabled? */
        /**
         * @botproperty webenable - If `true`, the bots webserver is started. Default `true`
         * @botpropertycatsort webenable 300 700 HTTP/WS
         * @botpropertyrestart webenable
         */
        if (this.caselessProperties.getPropertyAsBoolean("webenable", true)) {
            com.gmt2001.Console.debug.println("Check Panel Login");
            this.checkPanelLogin();
            PanelPasskeyHandler.printStartupSetupLink(false);
            com.gmt2001.Console.debug.println("Init Web Server");
            if (!HTTPWSServer.checkPortAvailable(this.caselessProperties)) {
                return false;
            }
            this.httpWsServerProvider.getObject();
            this.webStarted = true;
            com.gmt2001.Console.debug.println("Register NoAuth handler");
            new HTTPNoAuthHandler().register();
            com.gmt2001.Console.debug.println("Register Setup handler");
            this.httpSetupHandler = new HttpSetupHandler();
            this.httpSetupHandler.register();
            com.gmt2001.Console.debug.println("Register Authenticated handler");
            this.httpAuthenticatedHandler = new HTTPAuthenticatedHandler(this.caselessProperties.getProperty("webauth"), this.getPanelOAuth().replace("oauth:", ""));
            this.httpAuthenticatedHandler.register();
            com.gmt2001.Console.debug.println("Register Panel handler");
            this.httpPanelHandler = new HTTPPanelAndYTHandler();
            this.httpPanelHandler.register();
            com.gmt2001.Console.debug.println("Register OAuth handler");
            this.oauthHandler = new HTTPOAuthHandler();
            this.oauthHandler.register();
            com.gmt2001.Console.debug.println("Register WS Panel handler");
            this.panelHandler = (WsPanelHandler) new WsPanelHandler(this.caselessProperties.getProperty("webauthro"), this.caselessProperties.getProperty("webauth")).register();
            com.gmt2001.Console.debug.println("Register WS Remote handler");
            new WsPanelRemoteLoginHandler().register();
            com.gmt2001.Console.debug.println("Register RestartRunner");
            this.restartRunner.register();
        }

        return true;
    }

    private void initConsoleEventBus() {
        /* check if the console is interactive */
        if (System.getProperty("interactive") != null) {
            com.gmt2001.Console.debug.println("Init input listener");
            ConsoleInputListener consoleIL = new ConsoleInputListener();
            /* Start the Console Input Listener */
            consoleIL.start();
        }

        /* Register PhantomBot (this) with the event bus. */
        com.gmt2001.Console.debug.println("Register PhantomBot EventBus");
        this.eventBus.register(this);
        /* Register the script manager with the event bus. */
        com.gmt2001.Console.debug.println("Register ScriptEventManager EventBus");
        this.eventBus.register(this.scriptEventManagerProvider.getObject());
        /* Register the console event handler */
        com.gmt2001.Console.debug.println("Register ConsoleEventHandler EventBus");
        this.eventBus.register(this.consoleEventHandler);
    }

    private void initAPIsWebConfigs() {
        if (!this.twitchValidateProvider.getObject().isChatValid()) {
            com.gmt2001.Console.debug.println("Bot OAuth not set");
            return;
        }

        com.gmt2001.Console.debug.println("Register Alerts handler");
        this.alertsPollsHandler = (WsAlertsPollsHandler) new WsAlertsPollsHandler(this.caselessProperties.getProperty("webauthro"),
                this.caselessProperties.getProperty("webauth")).register();

        /* Is the music toggled on? */
        /**
         * @botproperty musicenable - If `true`, enables the websocket handler for the Song Request/YouTube player. Default `true`
         * @botpropertycatsort musicenable 500 50 Misc
         * @botpropertyrestart musicenable
         */
        if (this.caselessProperties.getPropertyAsBoolean("musicenable", true)) {
            com.gmt2001.Console.debug.println("Register YT handler");
            this.ytHandler = (WsYTHandler) new WsYTHandler(this.caselessProperties.getProperty("ytauthro"), this.caselessProperties.getProperty("ytauth")).register();
        }
        /* Connect to Discord if the data is present. */
        /**
         * @botproperty discord_token - The Bot token from the Discord Developer portal
         * @botpropertycatsort discord_token 10 200 Discord
         * @botpropertyrestart discord_token
         */
        if (!this.caselessProperties.getProperty("discord_token", "").isEmpty()) {
            com.gmt2001.Console.debug.println("Init Discord");
            this.discordApiProvider.getObject().connect(this.caselessProperties.getProperty("discord_token", ""));
        }

        /* Set the YouTube API Key if provided. */
        /**
         * @botproperty youtubekey - The access token for YouTube APIv3
         * @botpropertycatsort youtubekey 10 230 YouTube
         * @botpropertyrestart youtubekey
         */
        if (!this.caselessProperties.getProperty("youtubekey", "").isEmpty()) {
            com.gmt2001.Console.debug.println("Init YT API");
            this.youTubeApi.SetAPIKey(this.caselessProperties.getProperty("youtubekey", ""));
        }

        /* print a extra line in the console. */
        this.print("");

        /* Create configuration for YTPlayer v2.0 for the WS port. */
        String data = "";
        String http = (this.caselessProperties.getPropertyAsBoolean("usehttps", true) ? "https://" : "http://");

        try {
            com.gmt2001.Console.debug.println("Generate YT Player Config");
            data += "// Configuration for YTPlayer\r\n";
            data += "// Automatically Generated by PhantomBot at Startup\r\n";
            data += "// Do NOT Modify! Overwritten when PhantomBot is restarted!\r\n";
            data += "var playerPort = " + this.caselessProperties.getPropertyAsInt("baseport", 25000) + ";\r\n";
            data += "var channelName = \"" + this.getChannelName() + "\";\r\n";
            data += "var auth=\"" + this.caselessProperties.getProperty("ytauth") + "\";\r\n";
            data += "var http=\"" + http + "\";\r\n";
            data += "function getPlayerPort() { return playerPort; }\r\n";
            data += "function getChannelName() { return channelName; }\r\n";
            data += "function getAuth() { return auth; }\r\n";
            data += "function getProtocol() { return http; }\r\n";

            /* Create a new file if it does not exist */
            Files.createDirectories(PathValidator.getRealPath(Paths.get("./web/ytplayer/js/")));

            /* Write the data to that file */
            Files.write(Paths.get("./web/ytplayer/js/playerConfig.js"), data.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
        }

        /* Create configuration for YTPlayer Playlist v2.0 for the WS port. */
        data = "";
        try {
            com.gmt2001.Console.debug.println("Generate YT Playlist Config");
            data += "//Configuration for YTPlayer\r\n";
            data += "//Automatically Generated by PhantomBot at Startup\r\n";
            data += "//Do NOT Modify! Overwritten when PhantomBot is restarted!\r\n";
            data += "var playerPort = " + this.caselessProperties.getPropertyAsInt("baseport", 25000) + ";\r\n";
            data += "var channelName = \"" + this.getChannelName() + "\";\r\n";
            data += "var auth=\"" + this.caselessProperties.getProperty("ytauthro") + "\";\r\n";
            data += "var http=\"" + http + "\";\r\n";
            data += "function getPlayerPort() { return playerPort; }\r\n";
            data += "function getChannelName() { return channelName; }\r\n";
            data += "function getAuth() { return auth; }\r\n";
            data += "function getProtocol() { return http; }\r\n";

            /* Create a new file if it does not exist */
            Files.createDirectories(PathValidator.getRealPath(Paths.get("./web/playlist/js/")));

            /* Write the data to that file */
            Files.write(Paths.get("./web/playlist/js/playerConfig.js"), data.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
        }

        /* Create configuration for Read-Only Access to WS port. */
        data = "";
        try {
            com.gmt2001.Console.debug.println("Generate Panel Config");
            data += "// Configuration for Control Panel\r\n";
            data += "// Automatically Generated by PhantomBot at Startup\r\n";
            data += "// Do NOT Modify! Overwritten when PhantomBot is restarted!\r\n";
            data += "var panelSettings = {\r\n";
            data += "    panelPort   : " + this.caselessProperties.getPropertyAsInt("baseport", 25000) + ",\r\n";
            data += "    channelName : \"" + this.getChannelName() + "\",\r\n";
            data += "    auth        : \"" + this.caselessProperties.getProperty("webauthro") + "\",\r\n";
            data += "    http        : \"" + http + "\"\r\n";
            data += "};\r\n\r\n";
            data += "function getPanelPort() { return panelSettings.panelPort; }\r\n";
            data += "function getChannelName() { return panelSettings.channelName; }\r\n";
            data += "function getAuth() { return panelSettings.auth; }\r\n";
            data += "function getProtocol() { return panelSettings.http; }\r\n";

            /* Create a new file if it does not exist */
            Files.createDirectories(PathValidator.getRealPath(Paths.get("./web/common/js/")));

            /* Write the data to that file */
            Files.write(Paths.get("./web/common/js/wsConfig.js"), data.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
        }
    }

    @SuppressWarnings({"removal"})
    private void initScripts() {
        if (!this.twitchValidateProvider.getObject().isChatValid()) {
            com.gmt2001.Console.debug.println("Bot OAuth not set");
            return;
        }
        /* Export all these to the $. api in the scripts. */
        /**
         * @botproperty owner - The name of the bot owner, who has administrator privileges to the bot
         * @botpropertycatsort owner 40 10 Admin
         * @botpropertyrestart owner
         */
        com.gmt2001.Console.debug.println("Init globals");
        RhinoRuntime.ExposePropertyToScripts("inidb", DataStore.instance());
        RhinoRuntime.ExposePropertyToScripts("datastore", this.datastore2Provider.getObject());
        RhinoRuntime.ExposePropertyToScripts("username", this.usernameCache);
        RhinoRuntime.ExposePropertyToScripts("twitch", this.twitchApiV5);
        RhinoRuntime.ExposePropertyToScripts("helix", this.helixProvider.getObject());
        RhinoRuntime.ExposePropertyToScripts("botName", this.getBotName());
        RhinoRuntime.ExposePropertyToScripts("channelName", this.getChannelName());
        RhinoRuntime.ExposePropertyToScripts("ownerName", this.caselessProperties.getProperty("owner", this.getChannelName()).toLowerCase());
        RhinoRuntime.ExposePropertyToScripts("ytplayer", this.ytHandler);
        RhinoRuntime.ExposePropertyToScripts("panelsocketserver", this.panelHandler);
        RhinoRuntime.ExposePropertyToScripts("alertspollssocket", this.alertsPollsHandler);
        RhinoRuntime.ExposePropertyToScripts("random", this.random);
        RhinoRuntime.ExposePropertyToScripts("youtube", this.youTubeApi);
        RhinoRuntime.ExposePropertyToScripts("twitchCacheReady", PhantomBot.twitchCacheReady);
        RhinoRuntime.ExposePropertyToScripts("isNightly", this.isNightly());
        RhinoRuntime.ExposePropertyToScripts("isPrerelease", this.isPrerelease());
        RhinoRuntime.ExposePropertyToScripts("version", this.botVersion());
        RhinoRuntime.ExposePropertyToScripts("changed", this.caselessProperties.getPropertyAsBoolean("newSetup", false));
        RhinoRuntime.ExposePropertyToScripts("discordAPI", this.discordApiProvider.getObject());
        RhinoRuntime.ExposePropertyToScripts("hasDiscordToken", hasDiscordToken());
        RhinoRuntime.ExposePropertyToScripts("streamLabsAPI", this.streamLabsApiProvider.getObject());
        this.twitchCache = this.twitchCacheProvider.getObject();
        RhinoRuntime.ExposePropertyToScripts("twitchcache", this.twitchCache);
        RhinoRuntime.ExposePropertyToScripts("viewer", this.viewerCacheProvider.getObject());
        RhinoRuntime.ExposePropertyToScripts("socialPlatforms", this.socialPlatformRegistryProvider.getObject());

        /* And finally try to load init, that will then load the scripts */
        try {
            RhinoRuntime.init(getEnableRhinoDebugger());
            com.gmt2001.Console.debug.println("Load init.js");
            ScriptManager.loadScript(new File("./scripts/init.js"), "init.js");
        } catch (IOException ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
        }
    }

    private void init() {
        /* From now on, the bot is stopped when the application context closes */
        com.gmt2001.Console.debug.println("Set exit handler");
        this.running = true;

        /* Check for a update with PhantomBot */
        com.gmt2001.Console.debug.println("Check update");
        this.doCheckPhantomBotUpdate();

        /* Perform SQLite datbase backups. */
        /**
         * @botproperty backupdbauto - If `true`, the database is backed up to the ./backups folder every so often. Default is based on preference of the driver. SQLiteStore2 and H2Store2 defeault to `true`
         * @botpropertycatsort backupdbauto 400 30 Datastore
         *
         */
        if (this.caselessProperties.getPropertyAsBoolean("backupdbauto", this.caselessProperties.getPropertyAsBoolean("backupsqliteauto", this.datastore2Provider.getObject().defaultBackupPreference()))) {
            com.gmt2001.Console.debug.println("Backup on boot");
            this.doBackupDB();
        }

        this.initConsoleEventBus();

        if (!this.initWeb()) {
            // Exits from another thread, so this executor thread is not held while the bot shuts down
            new Thread(PhantomBot::exitError, "PhantomBot-exit").start();
            return;
        }

        this.initChat();
    }

    /**
     * Registers the steps of {@link #onExit()} that stop what this class starts, and the steps that end the bot
     * <p>
     * Each step checks at shutdown whether there is something to stop, as {@link #onExit()} did. The components which are only
     * created when first needed register their own step when they are created
     */
    private void registerStopSteps() {
        this.stopCoordinator.register(Step.CHAT, () -> {
            /* Gonna need a way to pass this to all channels */
            if (this.getSession() != null) {
                com.gmt2001.Console.debug.println("Close session");
                this.getSession().close();
            } else if (this.tmi != null) {
                com.gmt2001.Console.debug.println("Close TMI");
                this.tmi.shutdown();
            }
        });

        /* Shutdown all caches */
        this.stopCoordinator.register(Step.TWITCH_CACHE, () -> {
            if (this.twitchCache != null) {
                this.print("Terminating the Twitch status cache...");
                com.gmt2001.Console.debug.println("Kill TwitchCache");
                this.twitchCacheProvider.getObject().kill();
            }
        });

        this.stopCoordinator.register(Step.TEAMS_CACHE, () -> {
            if (this.twitchTeamCache != null) {
                this.print("Terminating the Twitch Team cache...");
                com.gmt2001.Console.debug.println("Kill TwitchTeamsCache");
                this.twitchTeamCache.kill();
            }
        });

        this.stopCoordinator.register(Step.FOLLOWERS_CACHE, () -> {
            if (this.followersCache != null) {
                this.print("Terminating the Twitch channel follower cache...");
                com.gmt2001.Console.debug.println("Kill FollowersCache");
                this.followersCacheProvider.getObject().kill();
            }
        });

        this.stopCoordinator.register(Step.TIPEEESTREAM_CACHE, () -> {
            if (this.tipeeeStreamCache != null) {
                this.print("Terminating the TipeeeStream cache...");
                com.gmt2001.Console.debug.println("Kill TipeeeStreamCache");
                this.tipeeeStreamCacheProvider.getObject().kill();
            }
        });

        this.stopCoordinator.register(Step.STREAMELEMENTS_CACHE, () -> {
            if (this.streamElementCache != null) {
                this.print("Terminating the StreamElementsCache cache...");
                com.gmt2001.Console.debug.println("Kill StreamElementsCache");
                this.streamElementsCacheProvider.getObject().kill();
            }
        });

        this.stopCoordinator.register(Step.SOCIAL_POLLER, () -> {
            if (this.socialPoller != null) {
                this.print("Terminating the social media poller...");
                com.gmt2001.Console.debug.println("Kill SocialPoller");
                this.socialPoller.kill();
            }
        });

        this.stopCoordinator.register(Step.SCRIPTS, () -> {
            this.print("Terminating all script modules...");
            com.gmt2001.Console.debug.println("Kill scripts");
            Map<String, Script> scripts = ScriptManager.getScripts();
            scripts.entrySet().forEach((script) -> {
                script.getValue().kill();
            });
        });

        this.stopCoordinator.register(Step.WEB_SERVER, () -> {
            /* Check to see if the web server was started */
            if (this.webStarted) {
                this.print("Shutting down all web socket/http servers...");
                com.gmt2001.Console.debug.println("Shutdown HTTP server");
                this.httpWsServerProvider.getObject().close();
            }
        });

        this.stopCoordinator.register(Step.GRACE_PERIOD, () -> {
            try {
                for (int i = 5; i > 0; i--) {
                    com.gmt2001.Console.out.print("\rWaiting for everything else to shutdown... " + i + " ");
                    Thread.sleep(1000);
                }
            } catch (InterruptedException ex) {
                com.gmt2001.Console.out.print("\r\n");
                com.gmt2001.Console.err.printStackTrace(ex);
            }

            com.gmt2001.Console.out.print("\r\n");
        });

        this.stopCoordinator.register(Step.DATASTORE, () -> {
            this.print("Closing the database...");
            com.gmt2001.Console.debug.println("Close DB");
            this.datastore2Provider.getObject().dispose();
        });

        this.stopCoordinator.register(Step.BOTLOGIN, () -> {
            com.gmt2001.Console.debug.println("Save botlogin");
            this.caselessProperties.store(false);
        });

        if (SystemUtils.IS_OS_LINUX && System.getProperty("interactive") == null) {
            this.stopCoordinator.register(Step.PID_FILE, () -> {
                try {
                    com.gmt2001.Console.debug.println("Delete PID");
                    Files.deleteIfExists(Paths.get(Reflect.GetExecutionPath(), "PhantomBot." + this.exitBotName() + ".pid"));
                } catch (IOException ex) {
                    com.gmt2001.Console.err.printStackTrace(ex);
                }
            });
        }

        this.stopCoordinator.register(Step.EXECUTOR, () -> {
            com.gmt2001.Console.debug.println("Kill ExecutorService");
            ExecutorService.shutdown();
        });
    }

    /**
     * Returns the bot name during shutdown, without creating {@link TwitchValidate} just to read it
     *
     * @return the bot name, or an empty string if {@link TwitchValidate} was never created
     */
    private String exitBotName() {
        TwitchValidate twitchValidate = PhantomBotApplication.getBeanIfCreated(TwitchValidate.class);
        return twitchValidate == null ? "" : twitchValidate.getChatLogin();
    }

    /**
     * Used for exiting the bot
     * <p>
     * Sends the shutdown event to the scripts, then runs the steps registered with the {@link StopCoordinator}
     */
    public void onExit() {
        this.print(this.exitBotName() + " is shutting down...");

        this.print("Sending the shutdown event to scripts...");
        com.gmt2001.Console.debug.println("Send Shutdown event");
        this.eventBus.post(new ShutdownEvent());

        this.isExiting = true;
        PhantomBot.isInExitState = true;

        this.print("Stopping all events and message dispatching...");
        com.gmt2001.Console.debug.println("Run stop steps");
        this.stopCoordinator.stopAll();

        this.print(this.exitBotName() + " is exiting.");
    }

    @Handler
    public void command(CommandEvent event) {
        if (event.getCommand().equals("pbinternalping")) {
            event.handeled();
            if (this.tmi != null && this.tmi.connected()) {
                this.tmi.sendPing();
            }
        }
    }

    /**
     * Connected to Twitch.
     *
     * @param event
     */
    @SuppressWarnings({"removal"})
    @Handler
    public void ircJoinComplete(IrcJoinCompleteEvent event) {
        if (this.joined) {
            com.gmt2001.Console.debug.println("ircJoinComplete::joined::" + this.getChannelName());
            return;
        }

        this.joined = true;

        com.gmt2001.Console.debug.println("ircJoinComplete::" + this.getChannelName());

        com.gmt2001.Console.debug.println("TwitchValidate.hasAPIScope(channel:moderate)=" + (this.twitchValidateProvider.getObject().hasAPIScope("channel:moderate") ? "t" : "f"));
        com.gmt2001.Console.debug.println("TwitchValidate.hasAPIScope(channel:read:redemption)=" + (this.twitchValidateProvider.getObject().hasAPIScope("channel:read:redemptions") ? "t" : "f"));

        /* Load the caches for each channels */
        com.gmt2001.Console.debug.println("Init Caches");
        this.twitchTeamCache = TwitchTeamsCache.instance(this.getChannelName());
        this.emotesCache = this.emotesCacheProvider.getObject();
        this.followersCache = this.followersCacheProvider.getObject();
        this.viewerListCache = ViewerListCache.instance(this.getChannelName());

        this.donationsCacheProvider.getObject();
        this.tipeeeStreamCache = this.tipeeeStreamCacheProvider.getObject();
        this.streamElementCache = this.streamElementsCacheProvider.getObject();
        this.socialPoller = this.socialPollerProvider.getObject();

        /* Export these to the $. api for the sripts to use */
        RhinoRuntime.ExposePropertyToScripts("twitchteamscache", this.twitchTeamCache);
        RhinoRuntime.ExposePropertyToScripts("emotes", this.emotesCache);
        RhinoRuntime.ExposePropertyToScripts("followers", this.followersCache);
        RhinoRuntime.ExposePropertyToScripts("usernameCache", this.viewerListCache);

        com.gmt2001.Console.debug.println("Init EventSub");
        this.eventSubProvider.getObject();
    }

    /**
     * Handle commands
     *
     * @param username
     * @param command
     */
    public void handleCommand(String username, String command) {
        String arguments = "";

        /* Does the command have arguments? */
        if (command.contains(" ")) {
            String commandString = command;
            command = commandString.substring(0, commandString.indexOf(" "));
            arguments = commandString.substring(commandString.indexOf(" ") + 1);
        }
        this.eventBus.postAsync(new CommandEvent(username, command, arguments));
    }

    /**
     * Handle commands
     *
     * @param username
     * @param command
     */
    public void handleCommandSync(String username, String command) {
        String arguments = "";

        /* Does the command have arguments? */
        if (command.contains(" ")) {
            String commandString = command;
            command = commandString.substring(0, commandString.indexOf(" "));
            arguments = commandString.substring(commandString.indexOf(" ") + 1);
        }
        this.eventBus.post(new CommandEvent(username, command, arguments));
    }

    /**
     * Load up main
     *
     * @param args
     * @throws java.io.IOException
     */
    public static void main(String[] args) throws IOException {
        System.setProperty("io.netty.noUnsafe", "true");

        if (Float.parseFloat(System.getProperty("java.specification.version")) < (float) 17 || Float.parseFloat(System.getProperty("java.specification.version")) >= (float) 20) {
            System.out.println("Detected Java " + System.getProperty("java.version") + ". " + "PhantomBot requires Java 17, 18, or 19.");
            PhantomBot.exitError();
        }

        /* Print the user dir */
        com.gmt2001.Console.out.println("The working directory is: " + Reflect.GetExecutionPath());

        com.gmt2001.Console.out.println("Detected Java " + System.getProperty("java.version") + " running on "
                + System.getProperty("os.name") + " " + System.getProperty("os.version")
                + " (" + System.getProperty("os.arch") + ")");

        CaselessCommandLineArguments.instance().load(args);

        /* If prompted, now that the version has been reported, exit. */
        if (CaselessCommandLineArguments.instance().getPropertyAsBoolean("--version", false)
                || CaselessCommandLineArguments.instance().getPropertyAsBoolean("-v", false)) {
            com.gmt2001.Console.out.println("PhantomBot Version: " + RepoVersion.getPhantomBotVersion() + " (" + RepoVersion.getRepoVersion() + ")");
            PhantomBot.exitOK();
        }

        CaselessProperties startProperties = ConfigurationManager.getConfiguration();

        if (startProperties.containsKey(ConfigurationManager.PROP_IS_PTERODACTYL)
            && !CaselessCommandLineArguments.instance().getPropertyAsBoolean(ConfigurationManager.PROP_PTERODACTYL_FIX, false)) {
                com.gmt2001.Console.warn.println("Found pterodactyl installation. The eggs have incorrect launch parameters. Restarting with the correct launch parameters");
                com.gmt2001.Console.warn.println();
            List<List<String>> commands = List.of(
                List.of("chmod", "u+x", Paths.get(Reflect.GetExecutionPath(), "launch-service.sh").toString()),
                List.of(Paths.get(Reflect.GetExecutionPath(), "launch-service.sh").toString(), ConfigurationManager.PROP_PTERODACTYL_FIX)
            );
            File dir = Paths.get(Reflect.GetExecutionPath()).toFile();

            int lastExit = 1;
            try {
                for (List<String> cmd : commands) {
                    ProcessBuilder pb = new ProcessBuilder(cmd);
                    lastExit = pb.directory(dir).inheritIO().start().waitFor();
                }
            } catch (Exception ex) {
                com.gmt2001.Console.err.printStackTrace(ex, Map.of("_____report", false));
                System.exit(1);
            }

            System.exit(lastExit);
            return;
        }

        setStaticFields(startProperties);

        EventBus.instance().postAsync(new PropertiesLoadedEvent());

        /* Start Spring, which starts PhantomBot */
        try {
            PhantomBotApplication.run();
        } catch (RuntimeException ex) {
            com.gmt2001.Console.err.printStackTrace(ex, false, true);
            PhantomBot.exitError();
        }
    }

    private static void setStaticFields(CaselessProperties startProperties) {
        /* Check to enable debug mode */
        /**
         * @botproperty debugon - If `true`, enables debug output. Default `false`
         * @botpropertytype debugon Boolean
         * @botpropertycatsort debugon 10 900 Debug
         */
        PhantomBot.setDebugging(ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_DEBUGON, false));
        /* Check to enable debug to File */
        /**
         * @botproperty debuglog - If `true`, debug output is sent to log only, not the console. Default `false`
         * @botpropertytype debuglog Boolean
         * @botpropertycatsort debuglog 20 900 Debug
         */
        if (ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_DEBUGLOG, false)) {
            PhantomBot.setDebuggingLogOnly(true);
        }
        /* Check to enable Script Reloading */
        /**
         * @botproperty reloadscripts - If `true`, scripts which are changed while the bot is running will be reloaded. Default `false`
         * @botpropertytype reloadscripts Boolean
         * @botpropertycatsort reloadscripts 150 50 Misc
         * @botpropertyrestart reloadscripts
         */
        PhantomBot.setReloadScripts(ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_RELOADSCRIPTS, false));
        /* Check to silence the loading of scripts at startup. */
        /**
         * @botproperty silentscriptsload - If `true`, the script loading messages during startup are suppressed. Default `false`
         * @botpropertytype silentscriptsload Boolean
         * @botpropertycatsort silentscriptsload 200 50 Misc
         * @botpropertyrestart silentscriptsload
         */
        PhantomBot.setSilentScriptsLoad(ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_SILENTSCRIPTSLOAD, false));
        /* Check to enable Rhino Debugger */
        /**
         * @botproperty rhinodebugger - If `true`, enables the Rhino debugger console. Default `false`
         * @botpropertytype rhinodebugger Boolean
         * @botpropertycatsort rhinodebugger 1000 900 Debug
         * @botpropertyrestart rhinodebugger
         */
        PhantomBot.setEnableRhinoDebugger(ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_RHINODEBUGGER, false));
    }

    private static void setEnableRhinoDebugger(boolean enableRhinoDebugger) {
        if (enableRhinoDebugger) {
            com.gmt2001.Console.out.println("Rhino Debugger will be launched if system supports it.");
        }
        PhantomBot.enableRhinoDebugger = enableRhinoDebugger;
    }

    private static void setReloadScripts(boolean reloadScripts) {
        if (reloadScripts) {
            com.gmt2001.Console.out.println("Enabling Script Reloading");
        }
        PhantomBot.reloadScripts = reloadScripts;

    }

    private static void setSilentScriptsLoad(boolean silentScriptsLoad) {
        if (silentScriptsLoad) {
            com.gmt2001.Console.out.println("Enabling Silent Script Load");
        }
        PhantomBot.silentScriptsLoad = silentScriptsLoad;

    }

    /**
     * gen a random string
     *
     * @param length
     * @return
     */
    public static String generateRandomString(int length) {
        return generateRandomString(length, false);
    }

    public static String generateRandomString(int length, boolean allowSpecial) {
        String randomAllowed = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";

        if (allowSpecial) {
            randomAllowed += "-._~";
        }

        char[] randomChars = randomAllowed.toCharArray();
        char[] randomBuffer;

        randomBuffer = new char[length];
        SecureRandom random = new SecureRandom();

        for (int i = 0; i < randomBuffer.length; i++) {
            randomBuffer[i] = randomChars[random.nextInt(randomChars.length)];
        }

        return new String(randomBuffer);
    }

    public static String getOsSuffix() {
        String os = "";
        String osname = System.getProperty("os.name").toLowerCase();

        if (osname.contains("win")) {
            os = "-win";
        } else if (osname.contains("bsd")) {
            os = "-bot_only";
        } else if (System.getProperty("os.arch").equalsIgnoreCase("arm64") || System.getProperty("os.arch").equalsIgnoreCase("aarch64")) {
            os = "-arm64";
        } else if (System.getProperty("os.arch").toLowerCase().startsWith("arm")) {
            os = "-arm32";
        } else if (osname.contains("mac")) {
            os = "-mac";
        } else if (osname.contains("nix") || osname.contains("nux") || osname.contains("aix")) {
            os = "-lin";
        }

        if (os.isEmpty()) {
            os = "-bot_only";
        }

        return os;
    }

    /**
     * doCheckPhantomBotUpdate
     */
    private void doCheckPhantomBotUpdate() {
        if (RepoVersion.isEdgeBuild() || RepoVersion.isCustomBuild()) {
            this.getDataStore().del("settings", "newrelease_info");
        }
        ExecutorService.scheduleAtFixedRate(() -> {
            if (!RepoVersion.isEdgeBuild() && !RepoVersion.isCustomBuild()) {
                try {
                    if (RepoVersion.isNightlyBuild()) {
                        String latestNightly = HttpClient.get(URIUtil.create("https://raw.githubusercontent.com/PhantomBot/nightly-build/master/last_repo_version")).responseBody().trim();
                        if (latestNightly.equalsIgnoreCase(RepoVersion.getRepoVersion().trim())) {
                            this.getDataStore().del("settings", "newrelease_info");
                        } else {
                            ExecutorService.schedule(() -> {
                                this.print("");
                                this.print("New PhantomBot Nightly Build Detected: " + latestNightly);
                                this.print("Download Link: https://github.com/PhantomBot/nightly-build/raw/master/PhantomBot-nightly-bot.zip");
                                this.print("A reminder will be provided in 24 hours!");
                                this.print("");
                            }, 6000, TimeUnit.MILLISECONDS);

                            if (this.caselessProperties.getPropertyAsBoolean("webenable", true)) {
                                this.getDataStore().set("settings", "newrelease_info", "nightly-" + latestNightly + "|https://github.com/PhantomBot/nightly-build/raw/master/PhantomBot-nightly-bot.zip");
                            }
                        }
                    } else {
                        String[] newVersionInfo = GitHubAPIv3.CheckNewRelease();
                        if (newVersionInfo != null) {
                            ExecutorService.schedule(() -> {
                                this.print("");
                                this.print("New PhantomBot Release Detected: " + newVersionInfo[0]);
                                this.print("Release Changelog: https://github.com/PhantomBot/PhantomBot/releases/" + newVersionInfo[0]);
                                this.print("Download Link: " + newVersionInfo[1]);
                                this.print("A reminder will be provided in 24 hours!");
                                this.print("");
                            }, 6000, TimeUnit.MILLISECONDS);

                            if (this.caselessProperties.getPropertyAsBoolean("webenable", true)) {
                                this.getDataStore().set("settings", "newrelease_info", newVersionInfo[0] + "|" + newVersionInfo[1]);
                            }
                        } else {
                            this.getDataStore().del("settings", "newrelease_info");
                        }
                    }
                } catch (JSONException ex) {
                    com.gmt2001.Console.err.logStackTrace(ex);
                }
            }
        }, 0, 24, TimeUnit.HOURS);
    }

    /**
     * Set the twitch cache
     *
     * @param twitchCacheReady
     */
    public void setTwitchCacheReady(boolean twitchCacheReady) {
        PhantomBot.twitchCacheReady = twitchCacheReady;
        RhinoRuntime.ExposePropertyToScripts("twitchCacheReady", PhantomBot.twitchCacheReady);
    }

    /**
     * Backup the database, keeping so many days.
     */
    private void doBackupDB() {
        if (!this.datastore2Provider.getObject().supportsBackup()) {
            return;
        }

        ExecutorService.scheduleAtFixedRate(() -> {
            this.datastore2Provider.getObject().backup("phantombot.auto." + this.datastore2Provider.getObject().backupFileName());

            try {
                Iterator<File> dirIterator = FileUtils.iterateFiles(new File("./dbbackup"), WildcardFileFilter.builder().setWildcards("phantombot.auto.*").get(), null);
                while (dirIterator.hasNext()) {
                    File backupFile = dirIterator.next();
                    /**
                     * @botproperty backupdbkeepdays - The number of days before a DB backup is deleted. Default `5`
                     * @botpropertycatsort backupdbkeepdays 410 30 Datastore
                     */
                    if (FileUtils.isFileOlder(backupFile, (System.currentTimeMillis() - (long) (this.caselessProperties.getPropertyAsInt("backupdbkeepdays", this.caselessProperties.getPropertyAsInt("backupsqlitekeepdays", 5)) * 864e5)))) {
                        FileUtils.deleteQuietly(backupFile);
                    }
                }
            } catch (Exception ex) {
                com.gmt2001.Console.err.println("Failed to clean up database backup directory: " + ex.getMessage());
            }
            /**
             * @botproperty backupdbhourfrequency - The number of hours between DB backups, if enabled. Default `24`
             * @botpropertycatsort backupdbhourfrequency 420 30 Datastore
             * @botpropertyrestart backupdbhourfrequency
             */
        }, 0, this.caselessProperties.getPropertyAsInt("backupdbhourfrequency", this.caselessProperties.getPropertyAsInt("backupsqlitehourfrequency", 24)), TimeUnit.HOURS);
    }

    /**
     * Method to export a Java list to a csv file.
     *
     * @param headers
     * @param values
     * @param fileName
     */
    public void toCSV(String[] headers, List<String[]> values, String fileName) {
        StringBuilder builder = new StringBuilder();
        FileOutputStream stream = null;

        // Append the headers.
        builder.append(String.join(",", headers)).append("\n");

        // Append all values.
        values.forEach((value) -> {
            builder.append(String.join(",", value)).append("\n");
        });

        // Write the data to a file.
        try {
            // Create a new stream.
            stream = new FileOutputStream(new File(fileName));

            // Write the content.
            stream.write(builder.toString().getBytes(Charset.forName("UTF-8")));
            stream.flush();
        } catch (IOException ex) {
            com.gmt2001.Console.err.println("Failed writing data to file [IOException]: " + ex.getMessage());
        } catch (SecurityException ex) {
            com.gmt2001.Console.err.println("Failed writing data to file [SecurityException]: " + ex.getMessage());
        } finally {
            if (stream != null) {
                try {
                    stream.close();
                } catch (IOException ex) {
                    com.gmt2001.Console.err.printStackTrace(ex);
                }
            }
        }
    }

    /**
     * End PhantomBot with an error state
     */
    public static void exitError() {
        System.exit(EXIT_STATUS_ERROR);
    }

    /**
     * End PhantomBot with an OK state
     */
    public static void exitOK() {
        System.exit(EXIT_STATUS_OK);
    }

    public static boolean getReloadScripts() {
        return reloadScripts;
    }

    public static boolean getSilentScriptsLoad() {
        return silentScriptsLoad;
    }

    public static boolean getEnableDebugging() {
        return enableDebugging;
    }

    public static boolean getEnableDebuggingLogOnly() {
        return enableDebuggingLogOnly;
    }

    public static boolean getEnableRhinoDebugger() {
        return enableRhinoDebugger;
    }

    public static String getTimeZone() {
        /**
         * @botproperty logtimezone - The timezone for timestamps in the log. Must be a valid IANA Time Zone Database name. Default `GMT`
         * @botpropertycatsort logtimezone 60 50 Misc
         */
        String tz = CaselessProperties.instance().getProperty("logtimezone", "GMT");

        if (tz == null || tz.isBlank()) {
            return "GMT";
        }

        return tz;
    }

    public static ZoneId getTimeZoneId() {
        try {
            ZoneId zoneId = ZoneId.of(getTimeZone());

            if (zoneId == null) {
                return ZoneId.systemDefault();
            }

            return zoneId;
        } catch (DateTimeException ex) {
            com.gmt2001.Console.err.printStackTrace(ex, Map.of("_____report", false));
            com.gmt2001.Console.err.println("Invalid TimeZone. Please make sure your TimeZone ID is formatted according to the 'TZ identifier' column on this Wikipedia page: https://en.wikipedia.org/wiki/List_of_tz_database_time_zones");
            return ZoneId.systemDefault();
        }
    }

    public static boolean isInExitState() {
        return isInExitState;
    }

    public void setSession(TwitchSession session) {
        this.session = session;
    }

    public WsPanelHandler panelhandler() {
        return this.panelHandler;
    }
}
