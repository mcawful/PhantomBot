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
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import tv.phantombot.app.BotExit;
import tv.phantombot.app.BotInfo;
import tv.phantombot.app.BotState;
import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.app.PidFileService;
import tv.phantombot.app.RestartRunner;
import tv.phantombot.app.RuntimeFlags;
import tv.phantombot.app.StopCoordinator;
import tv.phantombot.app.StopCoordinator.Step;
import tv.phantombot.app.UncaughtExceptionHandler;
import tv.phantombot.app.UpdateCheckService;
import tv.phantombot.config.BotPropertiesStoredEvent;
import tv.phantombot.config.CaselessCommandLineArguments;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.config.ConfigurationManager;
import tv.phantombot.console.ConsoleEventHandler;
import tv.phantombot.console.ConsoleInputStarter;
import tv.phantombot.console.LoggingSetup;
import tv.phantombot.datastore.DataStore;
import tv.phantombot.datastore.DatabaseBackupService;
import tv.phantombot.datastore.DatastoreBootstrap;
import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.discord.DiscordAPI;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.jvm.PropertiesLoadedEvent;
import tv.phantombot.event.jvm.ShutdownEvent;
import tv.phantombot.integrations.youtube.YouTubeAPIv3;
import tv.phantombot.scheduling.ExecutorService;
import tv.phantombot.script.CommandDispatcher;
import tv.phantombot.script.ScriptBootstrap;
import tv.phantombot.script.ScriptEventManager;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.twitch.ChannelJoinService;
import tv.phantombot.twitch.auth.TwitchAuthService;
import tv.phantombot.twitch.auth.TwitchAuthorizationCodeFlow;
import tv.phantombot.twitch.auth.TwitchClientCredentialsFlow;
import tv.phantombot.twitch.auth.TwitchValidate;
import tv.phantombot.twitch.tmi.ChatConnectionService;
import tv.phantombot.twitch.tmi.TwitchMessageInterface;
import tv.phantombot.twitch.tmi.TwitchSession;
import tv.phantombot.util.Reflect;
import tv.phantombot.util.ratelimit.ExponentialBackoff;
import tv.phantombot.web.GeneratedWebConfigs;
import tv.phantombot.web.WebEndpoints;
import tv.phantombot.web.WebStartup;
import tv.phantombot.web.api.HTTPAuthenticatedHandler;
import tv.phantombot.web.oauth.HTTPOAuthHandler;
import tv.phantombot.web.pages.HTTPPanelAndYTHandler;
import tv.phantombot.web.panel.PanelLoginBootstrap;
import tv.phantombot.web.panel.WsPanelHandler;
import tv.phantombot.web.panel.user.ConfigLogins;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.setup.HttpSetupHandler;

/**
 * Starts and stops the bot: calls the services that start each part in order, retries the chat connection until the
 * channel and the tokens are set, and runs the stop steps at exit
 * <p>
 * The other public methods are kept for scripts and for code outside the application context; each calls the service
 * that does the work now
 */
@Component
public final class PhantomBot implements SmartLifecycle {

    /* PhantomBot Information */
    private static PhantomBot instance;
    private volatile boolean running = false;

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
     * Prints a message in the bot console.
     *
     * @param message
     */
    private void print(String message) {
        tv.phantombot.console.out.println(message);
    }

    /**
     * Check to see if YouTube Key is configured.
     *
     * @return
     */
    public boolean isYouTubeKeyEmpty() {
        return this.caselessProperties.getProperty("youtubekey", "").isEmpty();
    }

    private final BotIdentity botIdentity;
    private final CaselessProperties caselessProperties;
    /**
     * Injected so that Spring creates it, and registers it on the event bus, when the bot is created
     */
    private final ChannelJoinService channelJoinService;
    /**
     * Injected so that Spring creates it, and registers it on the event bus, when the bot is created
     */
    private final ChatConnectionService chatConnectionService;
    private final CommandDispatcher commandDispatcher;
    /**
     * Injected so that Spring creates it, and registers it on the event bus, when the bot is created
     */
    private final ConsoleEventHandler consoleEventHandler;
    private final ConsoleInputStarter consoleInputStarter;
    private final ObjectProvider<CredentialsService> credentialsProvider;
    private final DatabaseBackupService databaseBackupService;
    private final ObjectProvider<Datastore2> datastore2Provider;
    private final DatastoreBootstrap datastoreBootstrap;
    private final ObjectProvider<DiscordAPI> discordApiProvider;
    private final EventBus eventBus;
    private final GeneratedWebConfigs generatedWebConfigs;
    private final LoggingSetup loggingSetup;
    private final PanelLoginBootstrap panelLoginBootstrap;
    private final PidFileService pidFileService;
    /**
     * Injected so that Spring creates it, and registers it on the event bus, when the bot is created
     */
    private final RestartRunner restartRunner;
    /**
     * Injected so that the step that stops the scripts is registered when the bot is created
     */
    private final ScriptBootstrap scriptBootstrap;
    private final ObjectProvider<ScriptEventManager> scriptEventManagerProvider;
    private final StopCoordinator stopCoordinator;
    private final TwitchAuthService twitchAuthService;
    private final ObjectProvider<TwitchValidate> twitchValidateProvider;
    private final UncaughtExceptionHandler uncaughtExceptionHandler;
    private final ObjectProvider<UpdateCheckService> updateCheckServiceProvider;
    private final ObjectProvider<WebEndpoints> webEndpointsProvider;
    /**
     * Injected so that the step that closes the web server is registered when the bot is created
     */
    private final WebStartup webStartup;
    private final YouTubeAPIv3 youTubeApi;

    /**
     * Constructor for PhantomBot object; the bot starts in {@link #start()}
     *
     * @param botIdentity the {@link BotIdentity}
     * @param caselessProperties the {@link CaselessProperties}
     * @param channelJoinService the {@link ChannelJoinService}
     * @param chatConnectionService the {@link ChatConnectionService}
     * @param commandDispatcher the {@link CommandDispatcher}
     * @param consoleEventHandler the {@link ConsoleEventHandler}
     * @param consoleInputStarter the {@link ConsoleInputStarter}
     * @param credentialsProvider provides the {@link CredentialsService}
     * @param databaseBackupService the {@link DatabaseBackupService}
     * @param datastore2Provider provides the {@link Datastore2}
     * @param datastoreBootstrap the {@link DatastoreBootstrap}
     * @param discordApiProvider provides the {@link DiscordAPI}
     * @param eventBus the {@link EventBus}
     * @param generatedWebConfigs the {@link GeneratedWebConfigs}
     * @param loggingSetup the {@link LoggingSetup}
     * @param panelLoginBootstrap the {@link PanelLoginBootstrap}
     * @param pidFileService the {@link PidFileService}
     * @param restartRunner the {@link RestartRunner}
     * @param scriptBootstrap the {@link ScriptBootstrap}
     * @param scriptEventManagerProvider provides the {@link ScriptEventManager}
     * @param stopCoordinator the {@link StopCoordinator}
     * @param twitchAuthService the {@link TwitchAuthService}
     * @param twitchValidateProvider provides the {@link TwitchValidate}
     * @param uncaughtExceptionHandler the {@link UncaughtExceptionHandler}
     * @param updateCheckServiceProvider provides the {@link UpdateCheckService}
     * @param webEndpointsProvider provides the {@link WebEndpoints}
     * @param webStartup the {@link WebStartup}
     * @param youTubeApi the {@link YouTubeAPIv3}
     */
    PhantomBot(BotIdentity botIdentity, CaselessProperties caselessProperties, ChannelJoinService channelJoinService,
            ChatConnectionService chatConnectionService, CommandDispatcher commandDispatcher, ConsoleEventHandler consoleEventHandler,
            ConsoleInputStarter consoleInputStarter, ObjectProvider<CredentialsService> credentialsProvider,
            DatabaseBackupService databaseBackupService, ObjectProvider<Datastore2> datastore2Provider, DatastoreBootstrap datastoreBootstrap,
            ObjectProvider<DiscordAPI> discordApiProvider, EventBus eventBus, GeneratedWebConfigs generatedWebConfigs, LoggingSetup loggingSetup,
            PanelLoginBootstrap panelLoginBootstrap, PidFileService pidFileService, RestartRunner restartRunner, ScriptBootstrap scriptBootstrap,
            ObjectProvider<ScriptEventManager> scriptEventManagerProvider, StopCoordinator stopCoordinator, TwitchAuthService twitchAuthService,
            ObjectProvider<TwitchValidate> twitchValidateProvider, UncaughtExceptionHandler uncaughtExceptionHandler,
            ObjectProvider<UpdateCheckService> updateCheckServiceProvider, ObjectProvider<WebEndpoints> webEndpointsProvider,
            WebStartup webStartup, YouTubeAPIv3 youTubeApi) {
        this.botIdentity = botIdentity;
        this.caselessProperties = caselessProperties;
        this.channelJoinService = channelJoinService;
        this.chatConnectionService = chatConnectionService;
        this.commandDispatcher = commandDispatcher;
        this.consoleEventHandler = consoleEventHandler;
        this.consoleInputStarter = consoleInputStarter;
        this.credentialsProvider = credentialsProvider;
        this.databaseBackupService = databaseBackupService;
        this.datastore2Provider = datastore2Provider;
        this.datastoreBootstrap = datastoreBootstrap;
        this.discordApiProvider = discordApiProvider;
        this.eventBus = eventBus;
        this.generatedWebConfigs = generatedWebConfigs;
        this.loggingSetup = loggingSetup;
        this.panelLoginBootstrap = panelLoginBootstrap;
        this.pidFileService = pidFileService;
        this.restartRunner = restartRunner;
        this.scriptBootstrap = scriptBootstrap;
        this.scriptEventManagerProvider = scriptEventManagerProvider;
        this.stopCoordinator = stopCoordinator;
        this.twitchAuthService = twitchAuthService;
        this.twitchValidateProvider = twitchValidateProvider;
        this.uncaughtExceptionHandler = uncaughtExceptionHandler;
        this.updateCheckServiceProvider = updateCheckServiceProvider;
        this.webEndpointsProvider = webEndpointsProvider;
        this.webStartup = webStartup;
        this.youTubeApi = youTubeApi;
    }

    /**
     * Starts the bot; Spring calls this once the application context is ready
     */
    @Override
    public void start() {
        // debuglog turns debug output on as well, sent to the log only
        RuntimeFlags.applyDebugOn(this.caselessProperties.getPropertyAsBoolean("debugon", false));

        /* Set the exeption handler */
        tv.phantombot.console.debug.println("Set uncaught exception handler");
        Thread.setDefaultUncaughtExceptionHandler(this.uncaughtExceptionHandler);

        this.loggingSetup.apply();

        /* Start loading the bot information */
        BotInfo.printBanner();

        this.loggingSetup.removePlaceholder();

        this.twitchAuthService.start();

        this.datastoreBootstrap.init();

        /* Set the oauth key in the Twitch api and perform a validation. */
        tv.phantombot.console.debug.println("Validate OAuths");
        this.twitchAuthService.validateOAuth();

        this.pidFileService.write(this.botIdentity::getBotName);

        this.registerStopSteps();

        /* Start things and start loading the scripts. */
        tv.phantombot.console.debug.println("Schedule init");
        ExecutorService.schedule(this::init, 250, TimeUnit.MILLISECONDS);
        PhantomBot.instance = this;
        BotState.markStarted();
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
            tv.phantombot.console.err.printStackTrace(ex);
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

    private void init() {
        /* From now on, the bot is stopped when the application context closes */
        tv.phantombot.console.debug.println("Set exit handler");
        this.running = true;

        /* Check for a update with PhantomBot */
        tv.phantombot.console.debug.println("Check update");
        // Creating it starts the daily check
        this.updateCheckServiceProvider.getObject();

        this.databaseBackupService.start();

        this.consoleInputStarter.start();

        /* Spring registers the script event manager on the event bus when it creates it */
        this.scriptEventManagerProvider.getObject();

        if (!this.webStartup.start()) {
            // Exits from another thread, so this executor thread is not held while the bot shuts down
            new Thread(BotExit::error, "PhantomBot-exit").start();
            return;
        }

        this.initChat();
    }

    private void initChat() {
        if (this.caselessProperties.getProperty("channel", "").isBlank()) {
            tv.phantombot.console.debug.println("Channel not set");
            if (ConfigurationManager.newSetup()) {
                if (!ConfigurationManager.setupStarted()) {
                    tv.phantombot.console.warn.println();
                    tv.phantombot.console.warn.println("Detected new installation, starting setup process...");
                    tv.phantombot.console.warn.println();
                    ConfigurationManager.doSetup();
                }
            }
            this.retryInitChat("Channel to join is not set", "Please go the the bots built-in setup page and set the Channel in the Admin section", "/setup/");
        } else if (!this.twitchValidateProvider.getObject().isChatValid()) {
            tv.phantombot.console.debug.println("Bot OAuth not set");
            this.retryInitChat("The Bot (Chat) OAuth is not set or is invalid", "Please go the the bots built-in oauth page and setup a new Bot (Chat) token", "/oauth/");
        } else if (!this.twitchValidateProvider.getObject().isAPIValid()) {
            tv.phantombot.console.debug.println("API OAuth not set");
            this.retryInitChat("The Broadcaster (API) OAuth is not set or is invalid", "Please go the the bots built-in oauth page and setup a new Broadcaster (API) token", "/oauth/");
        } else if (this.chatConnectionService.getSession() == null) {
            this.initAPIsWebConfigs();
            this.scriptBootstrap.start();
            this.chatConnectionService.connect();
        }
    }

    /**
     * Tells the user what to set before the bot can connect to chat, and checks again later
     *
     * @param problem the line that says what is missing
     * @param fix the line that says how to set it
     * @param page the path of the page where it is set, such as {@code /setup/}
     */
    private void retryInitChat(String problem, String fix, String page) {
        tv.phantombot.console.warn.println();
        tv.phantombot.console.warn.println(problem);
        tv.phantombot.console.warn.println(fix);
        tv.phantombot.console.warn.println("The default URL is http://localhost:"
                + this.caselessProperties.getPropertyAsInt("baseport", 25000) + page);
        tv.phantombot.console.warn.println();
        tv.phantombot.console.warn.println("The current panel username is: "
                + this.caselessProperties.getProperty("paneluser", "panel"));
        tv.phantombot.console.warn.println(ConfigLogins.passwordLine(this.caselessProperties));
        tv.phantombot.console.warn.println();
        if (!this.initChatBackoff.GetIsBackingOff()) {
            tv.phantombot.console.warn
                    .println("Will check again in " + (this.initChatBackoff.GetNextInterval() / 1000) + " seconds");
            tv.phantombot.console.warn.println();
            this.initChatBackoff.BackoffAsync(() -> {
                this.initChat();
            });
        }
    }

    private void initAPIsWebConfigs() {
        if (!this.twitchValidateProvider.getObject().isChatValid()) {
            tv.phantombot.console.debug.println("Bot OAuth not set");
            return;
        }

        // The generated script files, and the sockets of the pages that read them, keep these values until the bot restarts
        CredentialsService.Snapshot published = this.credentialsProvider.getObject().publish();

        this.webStartup.startTwitchEndpoints();
        this.discordApiProvider.getObject().start();
        this.youTubeApi.start();

        /* print a extra line in the console. */
        this.print("");

        this.generatedWebConfigs.write(published);
    }

    /**
     * Registers the steps of {@link #onExit()} that end the bot
     * <p>
     * Each service registers the steps that stop what it starts
     */
    private void registerStopSteps() {
        this.stopCoordinator.register(Step.GRACE_PERIOD, () -> {
            try {
                for (int i = 5; i > 0; i--) {
                    tv.phantombot.console.out.print("\rWaiting for everything else to shutdown... " + i + " ");
                    Thread.sleep(1000);
                }
            } catch (InterruptedException ex) {
                tv.phantombot.console.out.print("\r\n");
                tv.phantombot.console.err.printStackTrace(ex);
            }

            tv.phantombot.console.out.print("\r\n");
        });

        this.stopCoordinator.register(Step.DATASTORE, () -> {
            this.print("Closing the database...");
            tv.phantombot.console.debug.println("Close DB");
            this.datastore2Provider.getObject().dispose();
        });

        this.stopCoordinator.register(Step.BOTLOGIN, () -> {
            tv.phantombot.console.debug.println("Save botlogin");
            this.caselessProperties.store(false);
        });

        this.stopCoordinator.register(Step.EXECUTOR, () -> {
            tv.phantombot.console.debug.println("Kill ExecutorService");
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
        tv.phantombot.console.debug.println("Send Shutdown event");
        this.eventBus.post(new ShutdownEvent());

        BotState.markExiting();

        this.print("Stopping all events and message dispatching...");
        tv.phantombot.console.debug.println("Run stop steps");
        this.stopCoordinator.stopAll();

        this.print(this.exitBotName() + " is exiting.");
    }

    /**
     * Gives the broadcaster token to Helix and validates each token that is set
     *
     * @deprecated Inject {@link TwitchAuthService} and use {@link TwitchAuthService#validateOAuth()}
     */
    @Deprecated
    public void validateOAuth() {
        this.twitchAuthService.validateOAuth();
    }

    /**
     * Returns the flow that refreshes the bot and broadcaster tokens
     *
     * @return the {@link TwitchAuthorizationCodeFlow}
     * @deprecated Inject {@link TwitchAuthService} and use {@link TwitchAuthService#getAuthFlow()}
     */
    @Deprecated
    public TwitchAuthorizationCodeFlow getAuthFlow() {
        return this.twitchAuthService.getAuthFlow();
    }

    /**
     * Returns the flow that refreshes the app token
     *
     * @return the {@link TwitchClientCredentialsFlow}
     * @deprecated Inject {@link TwitchAuthService} and use {@link TwitchAuthService#getAppFlow()}
     */
    @Deprecated
    public TwitchClientCredentialsFlow getAppFlow() {
        return this.twitchAuthService.getAppFlow();
    }

    /**
     * Reconnects the chat session, the connection to Twitch chat and EventSub; scripts call it
     *
     * @deprecated Inject {@link ChatConnectionService} and use {@link ChatConnectionService#reconnect()}
     */
    @Deprecated
    public void reconnect() {
        this.chatConnectionService.reconnect();
    }

    /**
     * Runs the steps that follow a change of the properties, as saving them with a reload does
     *
     * @deprecated The steps run when the {@link CaselessProperties} are saved; see {@link BotPropertiesStoredEvent}
     */
    @Deprecated(since = "3.24.2.0", forRemoval = true)
    public void reloadProperties() {
        PhantomBotApplication.publishEvent(new BotPropertiesStoredEvent());
    }

    /**
     * Tells you the bot name.
     *
     * @return bot name
     * @deprecated Inject {@link BotIdentity} and use {@link BotIdentity#getBotName()}
     */
    @Deprecated
    public String getBotName() {
        return this.botIdentity.getBotName();
    }

    /**
     * Gets the handler of the panel and the Song Requests player pages
     *
     * @return The handler; {@code null} if the web server is off or not started yet
     * @deprecated Inject {@link HTTPPanelAndYTHandler}
     */
    @Deprecated(since = "3.24.2.0", forRemoval = true)
    public HTTPPanelAndYTHandler getHTTPPanelAndYTHandler() {
        return this.webHandlerOrNull(HTTPPanelAndYTHandler.class);
    }

    /**
     * Gets the handler of the OAuth pages
     *
     * @return The handler; {@code null} if the web server is off or not started yet
     * @deprecated Inject {@link HTTPOAuthHandler}
     */
    @Deprecated(since = "3.24.2.0", forRemoval = true)
    public HTTPOAuthHandler getHTTPOAuthHandler() {
        return this.webHandlerOrNull(HTTPOAuthHandler.class);
    }

    /**
     * Gets the handler of the Bot Setup page
     *
     * @return The handler; {@code null} if the web server is off or not started yet
     * @deprecated Inject {@link HttpSetupHandler}
     */
    @Deprecated(since = "3.24.2.0", forRemoval = true)
    public HttpSetupHandler getHTTPSetupHandler() {
        return this.webHandlerOrNull(HttpSetupHandler.class);
    }

    /**
     * Gets the handler of the API paths, such as {@code /dbquery}
     *
     * @return The handler; {@code null} if the web server is off or not started yet
     * @deprecated Inject {@link HTTPAuthenticatedHandler}
     */
    @Deprecated(since = "3.24.2.0", forRemoval = true)
    public HTTPAuthenticatedHandler getHTTPAuthenticatedHandler() {
        return this.webHandlerOrNull(HTTPAuthenticatedHandler.class);
    }

    /**
     * Gets a web handler once the web server has registered its handlers
     *
     * @param <T> the handler's type
     * @param type the handler's class
     * @return The handler; {@code null} if the web server is off or not started yet
     */
    private <T> T webHandlerOrNull(Class<T> type) {
        return this.webEndpointsProvider.getObject().panelSocketOrNull() == null ? null : PhantomBotApplication.getBean(type);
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
     * Gives you the channel for that channelName.
     *
     * @return the channel name, in lower case
     * @deprecated Inject {@link BotIdentity} and use {@link BotIdentity#getChannelName()}
     */
    @Deprecated
    public String getChannelName() {
        return this.botIdentity.getChannelName();
    }

    /**
     * Tells you if the discord token has been set.
     *
     * @return {@code true} if {@code discord_token} is not empty
     * @deprecated Inject {@link BotIdentity} and use {@link BotIdentity#hasDiscordToken()}
     */
    @Deprecated
    public boolean hasDiscordToken() {
        return this.botIdentity.hasDiscordToken();
    }

    /**
     * Gives you the session for that channel; scripts call it
     *
     * @return the session; {@code null} until the bot connects to chat
     * @deprecated Inject {@link ChatConnectionService} and use {@link ChatConnectionService#getSession()}
     */
    @Deprecated
    public TwitchSession getSession() {
        return this.chatConnectionService.getSession();
    }

    /**
     * Returns the connection to Twitch chat; scripts call it
     *
     * @return The {@link TwitchMessageInterface} for the IRC connection; {@code null} until the bot connects to chat
     * @deprecated Inject {@link ChatConnectionService} and use {@link ChatConnectionService#getTMI()}
     */
    @Deprecated
    public TwitchMessageInterface getTMI() {
        return this.chatConnectionService.getTMI();
    }

    /**
     * Removes colons from the panel username, and creates a panel password, with a setup link, when none is
     * set and {@code panelpasswordless} is off
     *
     * @deprecated Inject {@link PanelLoginBootstrap} and use {@link PanelLoginBootstrap#checkPanelLogin()}
     */
    @Deprecated
    public void checkPanelLogin() {
        this.panelLoginBootstrap.checkPanelLogin();
    }

    /**
     * Handle commands
     *
     * @param username the user who runs the command
     * @param command the command without its prefix, followed by its arguments
     * @deprecated Inject {@link CommandDispatcher} and use {@link CommandDispatcher#handleCommand(String, String)}
     */
    @Deprecated
    public void handleCommand(String username, String command) {
        this.commandDispatcher.handleCommand(username, command);
    }

    /**
     * Handle commands, and return when the scripts have handled them
     *
     * @param username the user who runs the command
     * @param command the command without its prefix, followed by its arguments
     * @deprecated Inject {@link CommandDispatcher} and use {@link CommandDispatcher#handleCommandSync(String, String)}
     */
    @Deprecated
    public void handleCommandSync(String username, String command) {
        this.commandDispatcher.handleCommandSync(username, command);
    }

    /**
     * Load up main
     *
     * @param args
     * @throws java.io.IOException
     */
    public static void main(String[] args) throws IOException {
        System.setProperty("io.netty.noUnsafe", "true");
        System.setProperty("org.jooq.no-logo", "true");
        System.setProperty("org.jooq.no-tips", "true");

        if (Float.parseFloat(System.getProperty("java.specification.version")) < (float) 17 || Float.parseFloat(System.getProperty("java.specification.version")) >= (float) 20) {
            System.out.println("Detected Java " + System.getProperty("java.version") + ". " + "PhantomBot requires Java 17, 18, or 19.");
            BotExit.error();
        }

        /* Print the user dir */
        tv.phantombot.console.out.println("The working directory is: " + Reflect.GetExecutionPath());

        tv.phantombot.console.out.println("Detected Java " + System.getProperty("java.version") + " running on "
                + System.getProperty("os.name") + " " + System.getProperty("os.version")
                + " (" + System.getProperty("os.arch") + ")");

        CaselessCommandLineArguments.instance().load(args);

        /* If prompted, now that the version has been reported, exit. */
        if (CaselessCommandLineArguments.instance().getPropertyAsBoolean("--version", false)
                || CaselessCommandLineArguments.instance().getPropertyAsBoolean("-v", false)) {
            tv.phantombot.console.out.println("PhantomBot Version: " + RepoVersion.getPhantomBotVersion() + " (" + RepoVersion.getRepoVersion() + ")");
            BotExit.ok();
        }

        CaselessProperties startProperties = ConfigurationManager.getConfiguration();

        if (startProperties.containsKey(ConfigurationManager.PROP_IS_PTERODACTYL)
            && !CaselessCommandLineArguments.instance().getPropertyAsBoolean(ConfigurationManager.PROP_PTERODACTYL_FIX, false)) {
                tv.phantombot.console.warn.println("Found pterodactyl installation. The eggs have incorrect launch parameters. Restarting with the correct launch parameters");
                tv.phantombot.console.warn.println();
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
                tv.phantombot.console.err.printStackTrace(ex, Map.of("_____report", false));
                System.exit(1);
            }

            System.exit(lastExit);
            return;
        }

        RuntimeFlags.load(startProperties);

        EventBus.instance().postAsync(new PropertiesLoadedEvent());

        /* Start Spring, which starts PhantomBot */
        try {
            PhantomBotApplication.run();
        } catch (RuntimeException ex) {
            tv.phantombot.console.err.printStackTrace(ex, false, true);
            BotExit.error();
        }
    }

    /**
     * Set the twitch cache
     *
     * @param twitchCacheReady {@code true} once the Twitch status cache has its first data
     * @deprecated Inject {@link ScriptBootstrap} and use {@link ScriptBootstrap#setTwitchCacheReady(boolean)}
     */
    @Deprecated
    public void setTwitchCacheReady(boolean twitchCacheReady) {
        this.scriptBootstrap.setTwitchCacheReady(twitchCacheReady);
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
            tv.phantombot.console.err.println("Failed writing data to file [IOException]: " + ex.getMessage());
        } catch (SecurityException ex) {
            tv.phantombot.console.err.println("Failed writing data to file [SecurityException]: " + ex.getMessage());
        } finally {
            if (stream != null) {
                try {
                    stream.close();
                } catch (IOException ex) {
                    tv.phantombot.console.err.printStackTrace(ex);
                }
            }
        }
    }

    /**
     * Indicates if debug output is on; scripts read it
     *
     * @return {@code true} if debug output is on
     * @deprecated Use {@link RuntimeFlags#isDebugging()}
     */
    @Deprecated(forRemoval = true)
    public static boolean getEnableDebugging() {
        return RuntimeFlags.isDebugging();
    }

    /**
     * Indicates if the script loading messages are left out at startup; scripts read it
     *
     * @return {@code true} if {@code silentscriptsload} is on
     * @deprecated Use {@link RuntimeFlags#isSilentScriptsLoad()}
     */
    @Deprecated(forRemoval = true)
    public static boolean getSilentScriptsLoad() {
        return RuntimeFlags.isSilentScriptsLoad();
    }

    /**
     * Returns the panel socket
     *
     * @return the socket; {@code null} if the web server is off or not started yet
     * @deprecated Inject {@link WebEndpoints} and use {@link WebEndpoints#panelSocketOrNull()}
     */
    @Deprecated(since = "3.24.2.0", forRemoval = true)
    public WsPanelHandler panelhandler() {
        return this.webEndpointsProvider.getObject().panelSocketOrNull();
    }
}
