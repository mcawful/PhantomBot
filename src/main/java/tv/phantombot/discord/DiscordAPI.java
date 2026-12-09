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
package tv.phantombot.discord;

import tv.phantombot.app.BotState;
import tv.phantombot.datastore.DataStore;
import tv.phantombot.net.NetworkSettings;
import tv.phantombot.net.dns.CompositeAddressResolverGroup;
import tv.phantombot.scheduling.ExecutorService;

import discord4j.common.ReactorResources;
import discord4j.common.sinks.EmissionStrategy;
import discord4j.common.util.Snowflake;
import discord4j.core.DiscordClient;
import discord4j.core.DiscordClientBuilder;
import discord4j.core.GatewayDiscordClient;
import discord4j.core.event.EventDispatcher;
import discord4j.core.event.domain.VoiceStateUpdateEvent;
import discord4j.core.event.domain.guild.GuildCreateEvent;
import discord4j.core.event.domain.guild.MemberJoinEvent;
import discord4j.core.event.domain.guild.MemberLeaveEvent;
import discord4j.core.event.domain.lifecycle.DisconnectEvent;
import discord4j.core.event.domain.lifecycle.ReadyEvent;
import discord4j.core.event.domain.message.MessageCreateEvent;
import discord4j.core.event.domain.message.ReactionAddEvent;
import discord4j.core.event.domain.message.ReactionRemoveEvent;
import discord4j.core.event.domain.role.RoleCreateEvent;
import discord4j.core.event.domain.role.RoleDeleteEvent;
import discord4j.core.event.domain.role.RoleUpdateEvent;
import discord4j.core.object.entity.Guild;
import discord4j.core.object.entity.Message;
import discord4j.core.object.entity.Role;
import discord4j.core.object.entity.User;
import discord4j.core.object.entity.channel.Channel;
import discord4j.core.object.entity.channel.GuildMessageChannel;
import discord4j.core.object.entity.channel.PrivateChannel;
import discord4j.core.object.presence.Activity;
import discord4j.core.object.presence.ClientActivity;
import discord4j.core.object.presence.ClientPresence;
import discord4j.gateway.DefaultGatewayClient;
import discord4j.gateway.GatewayOptions;
import discord4j.gateway.GatewayReactorResources;
import discord4j.gateway.intent.Intent;
import discord4j.gateway.intent.IntentSet;
import discord4j.rest.request.RequestQueueFactory;
import discord4j.rest.request.RouteMatcher;
import org.springframework.stereotype.Component;
import reactor.util.retry.Retry;
import discord4j.rest.request.RouterOptions;
import discord4j.rest.response.ResponseFunction;
import io.netty.resolver.DefaultAddressResolverGroup;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.reactivestreams.Publisher;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.util.concurrent.Queues;
import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.discord.util.DiscordUtil;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.discord.channel.DiscordChannelCommandEvent;
import tv.phantombot.event.discord.channel.DiscordChannelJoinEvent;
import tv.phantombot.event.discord.channel.DiscordChannelMessageEvent;
import tv.phantombot.event.discord.channel.DiscordChannelPartEvent;
import tv.phantombot.event.discord.reaction.DiscordMessageReactionEvent;
import tv.phantombot.event.discord.ready.DiscordGuildCreateEvent;
import tv.phantombot.event.discord.ready.DiscordReadyEvent;
import tv.phantombot.event.discord.role.DiscordRoleCreatedEvent;
import tv.phantombot.event.discord.role.DiscordRoleDeletedEvent;
import tv.phantombot.event.discord.role.DiscordRoleUpdatedEvent;
import tv.phantombot.event.discord.useraudiochannel.DiscordUserAudioChannelJoinEvent;
import tv.phantombot.event.discord.useraudiochannel.DiscordUserAudioChannelPartEvent;

/**
 * Communicates with the Discord API.
 *
 * @author IllusionaryOne
 * @author ScaniaTV
 */
@Component
public class DiscordAPI extends DiscordUtil {

    private final Object mutex = new Object();
    private static final int PROCESSMESSAGETIMEOUT = 5;
    private static final int ISADMINTIMEOUT = 3;
    private String lastDisconnectReason = "Unknown";
    private DiscordClient client;
    private GatewayDiscordClient gateway;
    private Snowflake guildId;
    private Sinks.One<Snowflake> guildIdSink;
    private Mono<Snowflake> guildIdMono;
    private Sinks.One<GatewayDiscordClient> gatewaySink;
    private Mono<GatewayDiscordClient> gatewayMono;
    private ConnectionState connectionState = ConnectionState.DISCONNECTED;
    private DiscordClientBuilder<DiscordClient, RouterOptions> builder;
    private boolean ready;
    private Snowflake selfId;
    private IntentSet connectIntents = IntentSet.of(Intent.GUILDS, Intent.GUILD_MEMBERS, Intent.GUILD_VOICE_STATES, Intent.GUILD_MESSAGES, Intent.GUILD_MESSAGE_REACTIONS, Intent.GUILD_PRESENCES, Intent.DIRECT_MESSAGES, Intent.MESSAGE_CONTENT);
    private Instant nextReconnect = Instant.MIN;
    private ScheduledFuture<?> connectionCheck = null;

    /**
     * Method to return this class object.
     *
     * @return the active DiscordAPI instance
     * @deprecated Inject {@link DiscordAPI} with Spring instead; this method is kept for scripts and for code outside the application context
     */
    @Deprecated
    public static DiscordAPI instance() {
        return PhantomBotApplication.getBean(DiscordAPI.class);
    }

    private final EventBus eventBus;
    private final NetworkSettings networkSettings;
    private final DataStore dataStore;
    private final DiscordSettings discordSettings;
    private final DiscordEventListener listener = new DiscordEventListener();

    /**
     * Class constructor
     *
     * @param eventBus the {@link EventBus}
     * @param networkSettings the {@link NetworkSettings}
     * @param dataStore the {@link DataStore}
     * @param discordSettings the {@link DiscordSettings}
     */
    private DiscordAPI(EventBus eventBus, NetworkSettings networkSettings,
            DataStore dataStore, DiscordSettings discordSettings) {
        super();
        this.eventBus = eventBus;
        this.discordSettings = discordSettings;
        this.networkSettings = networkSettings;
        this.dataStore = dataStore;
    }

    /**
     * Enum list of our connection states.
     */
    public enum ConnectionState {
        CONNECTING,
        CONNECTED,
        DISCONNECTED,
        RECONNECTING,
        CANNOT_RECONNECT
    }

    /**
     * Connects to Discord, if a token is set in the properties
     */
    public void start() {
        /* Connect to Discord if the data is present. */
        if (!this.discordSettings.discordToken().isEmpty()) {
            tv.phantombot.console.debug.println("Init Discord");
            this.connect(this.discordSettings.discordToken());
        }
    }

    /**
     * Method to connect to Discord.
     *
     * @param token API token to connect with
     */
    public void connect(String token) {
        if (this.builder == null) {
            this.builder = (DiscordClientBuilder<DiscordClient, RouterOptions>) DiscordClientBuilder
                .create(token)
                .onClientResponse(ResponseFunction.retryWhen(RouteMatcher.any(), Retry.backoff(10, Duration.ofSeconds(1)) 
                                                                                    .maxBackoff(Duration.ofMinutes(15))
                                                                                    .jitter(0.5)
                                                            )
                                );

            if (this.networkSettings.useDefaultDnsResolver()) {
                this.builder = (DiscordClientBuilder<DiscordClient, RouterOptions>) this.builder.setReactorResources(ReactorResources.builder().httpClient(ReactorResources.DEFAULT_HTTP_CLIENT.get().resolver(DefaultAddressResolverGroup.INSTANCE)).build());
            } else {
                this.builder = (DiscordClientBuilder<DiscordClient, RouterOptions>) this.builder.setReactorResources(ReactorResources.builder().httpClient(ReactorResources.DEFAULT_HTTP_CLIENT.get().resolver(CompositeAddressResolverGroup.INSTANCE)).build());
            }

            this.client = this.builder.setRequestQueueFactory(RequestQueueFactory.createFromSink(spec -> spec.multicast().onBackpressureBuffer(Queues.SMALL_BUFFER_SIZE, false), EmissionStrategy.timeoutError(Duration.ofSeconds(5L)))).build();
        }

        this.connect();
    }

    /**
     * Starts the timer that checks the connection status with Discord every 60 seconds, unless it is running already
     * <p>
     * Discord sends a ready event after every reconnect, so this is called more than once
     */
    private void startConnectionCheck() {
        synchronized (this.mutex) {
            if (this.connectionCheck != null) {
                return;
            }

            this.connectionCheck = ExecutorService.scheduleAtFixedRate(() -> {
                if (this.getConnectionState() != ConnectionState.CANNOT_RECONNECT && !BotState.isExiting()) {
                    this.checkConnectionStatus();
                }
            }, 0, 1, TimeUnit.MINUTES);
        }
    }

    /**
     * Connect to Discord with the current token set in the builder
     */
    public void connect() {
        synchronized (this.mutex) {
            if (this.connectionState == ConnectionState.CONNECTING) {
                return;
            }

            if (Instant.now().isBefore(this.nextReconnect)) {
                Duration duration = Duration.between(Instant.now(), this.nextReconnect).abs();

                tv.phantombot.console.out.println("Next connect delayed by " + duration.toSeconds() + " seconds...");

                Mono.delay(duration).doOnNext(l -> {
                    this.connect();
                }).subscribe();
                return;
            }

            this.connectionState = ConnectionState.CONNECTING;
            this.nextReconnect = Instant.now().plusSeconds(60);
            this.guildIdSink = Sinks.one();
            this.guildIdMono = guildIdSink.asMono().cache();
            this.gatewaySink = Sinks.one();
            this.gatewayMono = gatewaySink.asMono();
        }

        this.selfId = null;
        tv.phantombot.console.debug.println("IntentSet: " + this.connectIntents.toString());
        this.client.gateway()
                .setMaxMissedHeartbeatAck(5)
                .setExtraOptions(o -> new DiscordGatewayOptions(o))
                .setInitialPresence(shardInfo -> {
                    ClientActivity activity = null;
                    if (this.discordSettings.discordRestorePresence()
                            && this.dataStore.HasKey("discordSettings", "", "lastActivityType")
                            && this.dataStore.HasKey("discordSettings", "", "lastActivityName")) {
                        int lastActivityType = this.dataStore.GetInteger("discordSettings", "", "lastActivityType");
                        String lastActivityName = this.dataStore.GetString("discordSettings", "", "lastActivityName");
                        String lastActivityUrl = this.dataStore.GetString("discordSettings", "", "lastActivityUrl");
                        activity = ClientActivity.of(Activity.Type.of(lastActivityType), lastActivityName, lastActivityUrl);
                    }

                    return ClientPresence.online(activity);
                })
                .setEnabledIntents(this.connectIntents)
                .withEventDispatcher(this::subscribeToEvents)
                .login(DefaultGatewayClient::new)
                .timeout(Duration.ofSeconds(this.discordSettings.discordConnectTimeout()))
                .doOnSuccess(cgateway -> {
                    tv.phantombot.console.out.println("Connected to Discord, finishing authentication...");
                    synchronized (this.mutex) {
                        this.nextReconnect = Instant.now().plusSeconds(30);
                    }
                    this.gateway = cgateway;
                    this.selfId = cgateway.getSelfId();
                    this.gatewaySink.tryEmitValue(this.gateway);
                    synchronized (this.mutex) {
                        this.connectionState = ConnectionState.CONNECTED;
                    }
                    tv.phantombot.console.debug.println("selfid=" + this.selfId);
                }).doOnError(e -> {
                    synchronized (this.mutex) {
                        this.lastDisconnectReason = "FailedOnConnect";
                        this.connectionState = ConnectionState.DISCONNECTED;
                        this.nextReconnect = Instant.now().plusSeconds(30);
                    }
                    tv.phantombot.console.err.println("Failed to connect to Discord: [" + e.getClass().getSimpleName() + "] " + e.getMessage());
                    tv.phantombot.console.err.logStackTrace(e);
                }).subscribe();
    }

    /**
     * Method to reconnect to Discord.
     *
     */
    public void reconnect() {
        synchronized (this.mutex) {
            if (this.connectionState != ConnectionState.DISCONNECTED && this.connectionState != ConnectionState.CONNECTED) {
                return;
            }

            if (Instant.now().isBefore(this.nextReconnect)) {
                Mono.delay(Duration.between(Instant.now(), this.nextReconnect)).block();
            }

            this.connectionState = ConnectionState.RECONNECTING;
        }

        this.ready = false;
        if (this.gateway != null) {
            this.gateway.logout();
        }

        this.connect();
    }

    /**
     * Subscribes to Discord events and instructs how to dispatch them
     * @param dispatcher The dispatcher to instruct how to dispatch events
     * @return the modified dispatcher with our event subscriptions
     */
    private Publisher<Void> subscribeToEvents(EventDispatcher dispatcher) {
        return dispatcher.on(DisconnectEvent.class).doOnNext(event -> this.listener.onDiscordDisconnectEvent(event)).onErrorContinue((e, o) -> tv.phantombot.console.err.printStackTrace(e)).retry().doFinally((s) -> tv.phantombot.console.debug.println("DisconnectEvent disconnected due to " + s.name())).then().and(
                dispatcher.on(ReadyEvent.class).doOnNext(event -> this.listener.onDiscordReadyEvent(event)).onErrorContinue((e, o) -> tv.phantombot.console.err.printStackTrace(e)).retry().doFinally((s) -> tv.phantombot.console.debug.println("ReadyEvent disconnected due to " + s.name())).then()).and(
                dispatcher.on(GuildCreateEvent.class).doOnNext(event -> this.listener.onDiscordGuildCreateEvent(event)).onErrorContinue((e, o) -> tv.phantombot.console.err.printStackTrace(e)).retry().doFinally((s) -> tv.phantombot.console.debug.println("GuildCreateEvent disconnected due to " + s.name())).then()).and(
                dispatcher.on(MessageCreateEvent.class).doOnNext(event -> this.listener.onDiscordMessageEvent(event)).onErrorContinue((e, o) -> tv.phantombot.console.err.printStackTrace(e)).retry().doFinally((s) -> tv.phantombot.console.debug.println("MessageCreateEvent disconnected due to " + s.name())).then()).and(
                dispatcher.on(MemberJoinEvent.class).doOnNext(event -> this.listener.onDiscordUserJoinEvent(event)).onErrorContinue((e, o) -> tv.phantombot.console.err.printStackTrace(e)).retry().doFinally((s) -> tv.phantombot.console.debug.println("MemberJoinEvent disconnected due to " + s.name())).then()).and(
                dispatcher.on(MemberLeaveEvent.class).doOnNext(event -> this.listener.onDiscordUserLeaveEvent(event)).onErrorContinue((e, o) -> tv.phantombot.console.err.printStackTrace(e)).retry().doFinally((s) -> tv.phantombot.console.debug.println("MemberLeaveEvent disconnected due to " + s.name())).then()).and(
                dispatcher.on(RoleCreateEvent.class).doOnNext(event -> this.listener.onDiscordRoleCreateEvent(event)).onErrorContinue((e, o) -> tv.phantombot.console.err.printStackTrace(e)).retry().doFinally((s) -> tv.phantombot.console.debug.println("RoleCreateEvent disconnected due to " + s.name())).then()).and(
                dispatcher.on(RoleUpdateEvent.class).doOnNext(event -> this.listener.onDiscordRoleUpdateEvent(event)).onErrorContinue((e, o) -> tv.phantombot.console.err.printStackTrace(e)).retry().doFinally((s) -> tv.phantombot.console.debug.println("RoleUpdateEvent disconnected due to " + s.name())).then()).and(
                dispatcher.on(RoleDeleteEvent.class).doOnNext(event -> this.listener.onDiscordRoleDeleteEvent(event)).onErrorContinue((e, o) -> tv.phantombot.console.err.printStackTrace(e)).retry().doFinally((s) -> tv.phantombot.console.debug.println("RoleDeleteEvent disconnected due to " + s.name())).then()).and(
                dispatcher.on(ReactionAddEvent.class).doOnNext(event -> this.listener.onDiscordMessageReactionAddEvent(event)).onErrorContinue((e, o) -> tv.phantombot.console.err.printStackTrace(e)).retry().doFinally((s) -> tv.phantombot.console.debug.println("ReactionAddEvent disconnected due to " + s.name())).then()).and(
                dispatcher.on(ReactionRemoveEvent.class).doOnNext(event -> this.listener.onDiscordMessageReactionRemoveEvent(event)).onErrorContinue((e, o) -> tv.phantombot.console.err.printStackTrace(e)).retry().doFinally((s) -> tv.phantombot.console.debug.println("ReactionRemoveEvent disconnected due to " + s.name())).then()).and(
                dispatcher.on(VoiceStateUpdateEvent.class).doOnNext(event -> this.listener.onDiscordVoiceStateUpdateEvent(event)).onErrorContinue((e, o) -> tv.phantombot.console.err.printStackTrace(e)).retry().doFinally((s) -> tv.phantombot.console.debug.println("VoiceStateUpdateEvent disconnected due to " + s.name())).then());
    }

    /**
     * Method that checks if we are logged in to Discord.
     *
     * @return
     */
    public boolean isLoggedIn() {
        return this.selfId != null;
    }

    /**
     * Method that checks if Discord is ready and has sent all Guilds.
     *
     * @return
     */
    public boolean isReady() {
        return this.ready;
    }

    /**
     * Get the current connection state with Discord
     * @return Current connection state
     */
    public ConnectionState getConnectionState() {
        return this.connectionState;
    }

    /**
     * Method that checks if we are still connected to Discord and reconnects if we are not.
     *
     */
    public void checkConnectionStatus() {
        if (!this.isLoggedIn() || !this.isReady()) {
            if (Instant.now().isAfter(this.nextReconnect) && this.getConnectionState() == ConnectionState.DISCONNECTED) {
                tv.phantombot.console.warn.println("Connection lost with Discord, attempting to reconnect...");
                this.reconnect();
            }
        }
    }

    /**
     * Method that will return the current guild.
     *
     * @return
     */
    @Override
    public Guild getGuild() {
        Snowflake guildId = this.getGuildId();
        if (this.gateway != null && guildId.asLong() > 0L) {
            return this.gateway.getGuildById(guildId)
                .timeout(Duration.ofMillis((this.discordSettings.discordGuildTimeout() * 1000) + 500))
                .doOnError(java.util.concurrent.TimeoutException.class, e -> tv.phantombot.console.err.println("[Discord] Timeout while getting Guild"))
                .onErrorResume(java.util.concurrent.TimeoutException.class, e -> Mono.empty())
                .block();
        }
        return null;
    }

    /**
     * Updates the Discord guild ID
     *
     * <p>The depends on the {@code discord_guildid} configuration:</p>
     * <ul>
     *   <li>If set to a specific ID ({@code > 0}), that guild is selected</li>
     *   <li>If set to {@code 0}, all detected guild IDs are printed and the first available guild is used</li>
     *   <li>If unset or negative, the first available guild is used</li>
     * </ul>
     */
    public Mono<Void> updateGuildId() {
        final long targetGuildId = this.getTargetGuildId();
        if (targetGuildId == 0L) {
                tv.phantombot.console.warn.println("Detected discord__guildid=0. Will print Guild IDs, then select first Guild");
        }

        return this.gatewayMono
            .switchIfEmpty(Mono.error(new IllegalStateException("Gateway was not initialized")))
            .flatMap(gateway -> 
                gateway.getGuilds()
                .doOnNext(g -> {
                    if (targetGuildId == 0L) {
                        tv.phantombot.console.warn.println("[Discord] Found guild " + g.getId().asLong() + ": " + g.getName());
                    }
                })
                .filter(g -> {
                    if (targetGuildId > 0L) {
                        return targetGuildId == getGuildId(g);
                    }

                    return true;
                })
                .next()
                .timeout(Duration.ofSeconds(this.discordSettings.discordGuildIdTimeout()))
                .doOnNext(guild -> {
                                Snowflake snowflake = guild.getId();
                                tv.phantombot.console.out.println("[Discord] Guild ID updated to " + snowflake.asLong() + ": " + guild.getName());
                                this.guildId = snowflake;
                                this.guildIdSink.tryEmitValue(snowflake);
                })
                .then()
            );
    }

    /**
     * Get the target guild ID set in the botlogin.txt
     * @return Configured guild ID or -1 if not set
     */
    private long getTargetGuildId() {
        return this.discordSettings.discordGuildId();
    }

    /**
     * Get the ID of a guild
     * @param guild The guild to get the ID of
     * @return The ID of the guild if exists otherwise 0
     */
    private static long getGuildId(Guild guild) {
        Snowflake snowflake = guild.getId();
        if (snowflake != null) {
            return snowflake.asLong();
        }

        return 0L;
    }

    /**
     * Get the ID of a guild
     * @param snowflake The Guilds Snowflake
     * @return The ID of the guild if exists otherwise 0
     */
    private static long getGuildId(Snowflake snowflake) {
        if (snowflake != null) {
            return snowflake.asLong();
        }

        return 0L;
    }

    /**
     * Get the ID of a guild
     * @param Osnowflake The Guilds Snowflake
     * @return The ID of the guild if exists otherwise 0
     */
    private static long getGuildId(Optional<Snowflake> Osnowflake) {
        if (Osnowflake != null && Osnowflake.isPresent()) {
            return Osnowflake.get().asLong();
        }

        return 0L;
    }

    /**
     * Method that will return the current guild ID asynchronously
     * @return  The current guild IDs Mono
     */
    public Mono<Snowflake> getGuildIdAsync() {
        return this.guildIdMono;
    }

    /**
     * Method that will return the current guild ID
     * If the guild ID is not yet available, it will wait up to {@code discord_guildid_timeout} seconds for the guild ID to be set. If the guild ID is still not available after the timeout, 0 is returned
     *
     * @return The current guild ID, or 0 if not available after the timeout
     */
    @Override
    public Snowflake getGuildId() {
        if (this.guildId != null && this.guildId.asLong() > 0L) {
            return this.guildId;
        }

        return this.getGuildIdAsync().doOnError(e -> {
                if (this.connectionState != ConnectionState.CONNECTED) {
                    tv.phantombot.console.err.println("Not connected to Discord. (" + this.connectionState.name() + ") Last disconnect reason: " + this.lastDisconnectReason);
                } else {
                    tv.phantombot.console.err.println("[Discord] Failed to get a valid Guild ID");
                }
            })
            .timeout(Duration.ofSeconds(this.discordSettings.discordGuildIdTimeout()))
            .doOnError(java.util.concurrent.TimeoutException.class, e -> tv.phantombot.console.err.println("[Discord] Timeout while getting Guild ID"))
            .onErrorReturn(java.util.concurrent.TimeoutException.class, Snowflake.of(0L))
            .block();
    }

    /**
     * Method that will return the current client
     *
     * @return Discord client instance
     */
    public DiscordClient getClient() {
        return this.client;
    }

    /**
     * Method that will return the current gateway
     *
     * @return Discord gateway instance
     */
    @Override
    public GatewayDiscordClient getGateway() {
        return this.gateway;
    }

    /** 
     * Method that will parse a command from a Discord message and post a DiscordChannelCommandEvent if the message starts with the command prefix
     * @param user The user who sent the message
     * @param channel The channel the message was sent in
     * @param message The message to parse
     * @param isAdmin Whether the user is an admin
    */
    private void parseCommand(User user, Channel channel, Message message, boolean isAdmin) {
        if (message.getContent().isEmpty()) {
            return;
        }

        String command = message.getContent().substring(1);
        String arguments = "";

        if (command.contains(" ")) {
            String commandString = command;
            command = commandString.substring(0, commandString.indexOf(' '));
            arguments = commandString.substring(commandString.indexOf(' ') + 1);
        }

        this.eventBus.postAsync(new DiscordChannelCommandEvent(user, channel, message, command, arguments, isAdmin));
    }

    /**
     * Class to listen to events.
     */
    private final class DiscordEventListener {

        private final List<Long> processedMessages = new CopyOnWriteArrayList<>();

        /**
         * Method that listens to disconnect events
         * @param event The disconnect event
         */
        public void onDiscordDisconnectEvent(DisconnectEvent event) {
            synchronized (DiscordAPI.this.mutex) {
                DiscordAPI.this.lastDisconnectReason = "Disconnected";
                DiscordAPI.this.connectionState = ConnectionState.DISCONNECTED;
                DiscordAPI.this.nextReconnect = Instant.now().plusSeconds(30);
            }
            if (event.getStatus().getCode() > 1000) {
                if (event.getStatus().getCode() == 4014) {
                    tv.phantombot.console.err.println("Discord rejected privileged intents (" + event.getStatus().getCode() + (event.getStatus().getReason().isPresent() ? " " + event.getStatus().getReason().get() : "") + ")...");
                    tv.phantombot.console.err.println("Discord connection is now being disabled. Please stop the bot, enable all toggles under *Privileged Intents* on the *Bot* page on the Discord Developer Portal, then start the bot again to use Discord features...");
                    tv.phantombot.console.err.println("More Information: https://discord.com/developers/docs/topics/gateway#privileged-intents");
                    tv.phantombot.console.err.println("Discord Developer Portal: https://discord.com/developers/applications");

                    if (DiscordAPI.this.gateway != null) {
                        DiscordAPI.this.gateway.logout();
                    }
                    synchronized (DiscordAPI.this.mutex) {
                        DiscordAPI.this.lastDisconnectReason = "IntentsRejected";
                        DiscordAPI.this.connectionState = ConnectionState.CANNOT_RECONNECT;
                        DiscordAPI.this.guildIdSink.tryEmitError(new Error("Discord Disconnected: IntentsRejected"));
                        DiscordAPI.this.gatewaySink.tryEmitError(new Error("Discord Disconnected: IntentsRejected"));
                    }
                } else if (event.getStatus().getCode() == 4004) {
                    tv.phantombot.console.err.println("Discord rejected bot token (" + event.getStatus().getCode() + (event.getStatus().getReason().isPresent() ? " " + event.getStatus().getReason().get() : "") + ")...");
                    tv.phantombot.console.err.println("Discord connection is now being disabled. Please stop the bot, put a new Discord bot token into botlogin.txt, then start the bot again to use Discord features...");
                    tv.phantombot.console.err.println("https://phantombot.dev/guides/#guide=content/integrations/discordintegrationsetup");
                    if (DiscordAPI.this.gateway != null) {
                        DiscordAPI.this.gateway.logout();
                    }
                    synchronized (DiscordAPI.this.mutex) {
                        DiscordAPI.this.lastDisconnectReason = "TokenRejected";
                        DiscordAPI.this.connectionState = ConnectionState.CANNOT_RECONNECT;
                        DiscordAPI.this.guildIdSink.tryEmitError(new Error("Discord Disconnected: TokenRejected"));
                        DiscordAPI.this.gatewaySink.tryEmitError(new Error("Discord Disconnected: TokenRejected"));
                    }
                } else {
                    tv.phantombot.console.err.println("Discord connection closed with status " + event.getStatus().getCode() + (event.getStatus().getReason().isPresent() ? " " + event.getStatus().getReason().get() : ""));
                }
            }
            synchronized (DiscordAPI.this.mutex) {
                DiscordAPI.this.guildIdSink.tryEmitError(new Error("Discord Disconnected"));
                DiscordAPI.this.gatewaySink.tryEmitError(new Error("Discord Disconnected"));
            }
        }

        /**
         * Method that listens to ready events
         * @param event The ready event
         */
        public void onDiscordReadyEvent(ReadyEvent event) {
            if (event.getGuilds().size() == 0) {
                String errorMsg = "PhantomBot has not been invited into a Discord server. Invite the bot into your Discord Server and restart the bot in order to use the Discord functionality";
                String disconnectReason = "NotInGuild";
                tv.phantombot.console.err.println(errorMsg + ". Disconnecting Discord...");
                if (DiscordAPI.this.gateway != null) {
                    DiscordAPI.this.gateway.logout();
                }
                synchronized (DiscordAPI.this.mutex) {
                    DiscordAPI.this.lastDisconnectReason = disconnectReason;
                    DiscordAPI.this.connectionState = ConnectionState.CANNOT_RECONNECT;
                    DiscordAPI.this.guildIdSink.tryEmitError(new Error("Discord Disconnected: NotInGuild"));
                    DiscordAPI.this.gatewaySink.tryEmitError(new Error("Discord Disconnected: NotInGuild"));
                }
                return;
            }

            tv.phantombot.console.out.println("Successfully authenticated with Discord.");
            
            synchronized (DiscordAPI.this.mutex) {
                DiscordAPI.this.nextReconnect = Instant.now().plusSeconds(30);
            }

            DiscordAPI.this.startConnectionCheck();

            DiscordAPI.this.updateGuildId().doOnSuccess( a -> {
                DiscordAPI.this.ready = true;
                DiscordAPI.this.eventBus.postAsync(new DiscordReadyEvent());
            })
            .doOnError( e -> {
                tv.phantombot.console.err.println("[Discord] Failed to resolve guildId: " + e);
            })
            .subscribe();
        }

        /**
         * Method that listens to guild create events (Guild Join, Guild Available, ...)
         * @param event The guild create event
         */
        public void onDiscordGuildCreateEvent(GuildCreateEvent event) {
            final long targetGuildId = getTargetGuildId();
            if (targetGuildId > 0L && targetGuildId != getGuildId(event.getGuild())) {
                return;
            }

            Optional.ofNullable(event.getGuild().getRoles()).map(Flux<Role>::collectList).orElseGet(() -> {
                return Flux.<Role>empty().collectList();
            }).doOnSuccess(l -> DiscordAPI.this.eventBus.postAsync(new DiscordGuildCreateEvent(l))).subscribe();
        }

        /**
         * Method that listens to messages in the guild
         * @param event The message event
         */
        public void onDiscordMessageEvent(MessageCreateEvent event) {
            Message iMessage = event.getMessage();
            if (iMessage.getContent() == null) {
                tv.phantombot.console.debug.println("Ignored message " + iMessage.getId().asString() + " due to null content");
                return;
            }

            if (this.processedMessages.contains(iMessage.getId().asLong())) {
                tv.phantombot.console.debug.println("Ignored message " + iMessage.getId().asString() + " due to processedMessages.contains(iMessage.getId().asLong())");
                return;
            }

            iMessage.getChannel().timeout(Duration.ofSeconds(DiscordAPI.PROCESSMESSAGETIMEOUT)).doOnSuccess(iChannel -> {
                if (iChannel == null) {
                    tv.phantombot.console.debug.println("Ignored message " + iMessage.getId().asString() + " due to null iChannel");
                    return;
                }

                User iUser = event.getMember().isPresent() ? event.getMember().get() : (iChannel instanceof PrivateChannel pc ? pc.getRecipients().stream().findFirst().orElse(null) : null);

                if (iUser == null) {
                    tv.phantombot.console.debug.println("Ignored message " + iMessage.getId().asString() + " due to null iUser");
                    return;
                }

                if (DiscordAPI.this.selfId != null && DiscordAPI.this.selfId.equals(iUser.getId())) {
                    tv.phantombot.console.debug.println("Ignored message " + iMessage.getId().asString() + " due to iUser.getId().equals(DiscordAPI.this.selfId)");
                    return;
                }

                String username = iUser.getUsername().toLowerCase();
                String message = iMessage.getContent();
                String channel;

                this.processedMessages.add(iMessage.getId().asLong());
                ExecutorService.schedule(() -> this.processedMessages.remove(iMessage.getId().asLong()), DiscordAPI.PROCESSMESSAGETIMEOUT, TimeUnit.SECONDS);

                if (iChannel.getType() == Channel.Type.DM) {
                    channel = "DM";
                } else {
                    final long targetGuildId = getTargetGuildId();
                    if (targetGuildId > 0L && targetGuildId != getGuildId(event.getGuildId())) {
                        return;
                    }
                    channel = "#" + ((GuildMessageChannel) iChannel).getName();
                }

                if (message == null || message.isEmpty()) {
                    tv.phantombot.console.debug.println("Ignored message " + iMessage.getId().asString() + " due to null or empty message");
                    return;
                }

                if (DiscordAPI.this.discordSettings.printDiscordChatToConsole()) {
                        tv.phantombot.console.out.println("[DISCORD] [" + channel + "] " + username + ": " + message);
                }

                boolean isAdmin = DiscordAPI.this.isAdministratorAsync(iUser).or(Mono.delay(Duration.ofSeconds(DiscordAPI.ISADMINTIMEOUT)).thenReturn(false)).onErrorReturn(false).block();

                if (message.charAt(0) == DiscordAPI.this.discordSettings.discordCommandPrefix()) {
                    DiscordAPI.this.parseCommand(iUser, iChannel, iMessage, isAdmin);
                }

                DiscordAPI.this.eventBus.postAsync(new DiscordChannelMessageEvent(iUser, iChannel, iMessage, isAdmin));
            }).doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
        }

        /**
         * Method that listens to users joining the guild
         * @param event The member join event
         */
        public void onDiscordUserJoinEvent(MemberJoinEvent event) {
            final long targetGuildId = getTargetGuildId();
            if (targetGuildId > 0L && targetGuildId != getGuildId(event.getGuildId())) {
                return;
            }
            DiscordAPI.this.eventBus.postAsync(new DiscordChannelJoinEvent(event.getMember()));
        }

        /**
         * Method that listens to users leaving the guild
         * @param event The member leave event
         */
        public void onDiscordUserLeaveEvent(MemberLeaveEvent event) {
            final long targetGuildId = getTargetGuildId();
            if (targetGuildId > 0L && targetGuildId != getGuildId(event.getGuildId())) {
                return;
            }
            DiscordAPI.this.eventBus.postAsync(new DiscordChannelPartEvent(event.getUser()));
        }

        /**
         * Method that listens to role creations in the guild
         * @param event The role create event
         */
        public void onDiscordRoleCreateEvent(RoleCreateEvent event) {
            final long targetGuildId = getTargetGuildId();
            if (targetGuildId > 0L && targetGuildId != getGuildId(event.getGuildId())) {
                return;
            }
            DiscordAPI.this.eventBus.postAsync(new DiscordRoleCreatedEvent(event.getRole()));
        }

        /**
         * Method that listens to role updates in the guild
         * @param event The role update event
         */
        public void onDiscordRoleUpdateEvent(RoleUpdateEvent event) {
            final long targetGuildId = getTargetGuildId();
            if (targetGuildId > 0L && targetGuildId != getGuildId(event.getCurrent().getGuildId())) {
                return;
            }
            DiscordAPI.this.eventBus.postAsync(new DiscordRoleUpdatedEvent(event.getCurrent()));
        }

        /**
         * Method that listens to role deletions in the guild
         * @param event The role delete event
         */
        public void onDiscordRoleDeleteEvent(RoleDeleteEvent event) {
            final long targetGuildId = getTargetGuildId();
            if (targetGuildId > 0L && targetGuildId != getGuildId(event.getGuildId())) {
                return;
            }
            Role role = event.getRole().get();

            if (role == null) {
                return;
            }

            DiscordAPI.this.eventBus.postAsync(new DiscordRoleDeletedEvent(role));
        }

        /**
         * Method that listens to message reactions being added in the guild
         * @param event The reaction add event
         */
        public void onDiscordMessageReactionAddEvent(ReactionAddEvent event) {
            final long targetGuildId = getTargetGuildId();
            if (targetGuildId > 0L && targetGuildId != getGuildId(event.getGuildId())) {
                return;
            }
            DiscordAPI.this.eventBus.postAsync(new DiscordMessageReactionEvent(event));
        }

        /**
         * Method that listens to message reactions being removed in the guild
         * @param event The reaction remove event
         */
        public void onDiscordMessageReactionRemoveEvent(ReactionRemoveEvent event) {
            final long targetGuildId = getTargetGuildId();
            if (targetGuildId > 0L && targetGuildId != getGuildId(event.getGuildId())) {
                return;
            }
            DiscordAPI.this.eventBus.postAsync(new DiscordMessageReactionEvent(event));
        }

        /**
         * Method that listens to users joining or leaving audio channels in the guild
         * @param event The voice state update event
         */
        public void onDiscordVoiceStateUpdateEvent(VoiceStateUpdateEvent event) {
            final long targetGuildId = getTargetGuildId();
            if (targetGuildId > 0L && targetGuildId != getGuildId(event.getCurrent().getGuildId())) {
                return;
            }
            if (event.getCurrent().getChannelId().isEmpty()) {
                event.getCurrent().getUser().doOnSuccess(user -> {
                    if (event.getOld().isPresent()) {
                        event.getOld().get().getChannel().doOnSuccess(channel -> {
                            DiscordAPI.this.eventBus.postAsync(new DiscordUserAudioChannelPartEvent(user, channel));
                        }).subscribe();
                    } else {
                        DiscordAPI.this.eventBus.postAsync(new DiscordUserAudioChannelPartEvent(user));
                    }
                }).subscribe();
            } else {
                event.getCurrent().getUser().doOnSuccess(user -> {
                    event.getCurrent().getChannel().doOnSuccess(channel -> {
                        DiscordAPI.this.eventBus.postAsync(new DiscordUserAudioChannelJoinEvent(user, channel));
                    }).subscribe();
                }).subscribe();
            }
        }
    }

    /**
     * Extra options for the Discord gateway
     */
    public final class DiscordGatewayOptions extends GatewayOptions {

        public DiscordGatewayOptions(GatewayOptions parent) {
            super(parent.getToken(),
                    DiscordAPI.this.networkSettings.useDefaultDnsResolver()
                    ? GatewayReactorResources.builder().httpClient(GatewayReactorResources.DEFAULT_HTTP_CLIENT.get()
                            .resolver(DefaultAddressResolverGroup.INSTANCE)).build()
                    : GatewayReactorResources.builder().httpClient(GatewayReactorResources.DEFAULT_HTTP_CLIENT.get()
                            .resolver(CompositeAddressResolverGroup.INSTANCE)).build(),
                    parent.getPayloadReader(),
                    parent.getPayloadWriter(), parent.getReconnectOptions(), parent.getIdentifyOptions(),
                    parent.getInitialObserver(), parent.getIdentifyLimiter(), parent.getMaxMissedHeartbeatAck(),
                    parent.isUnpooled(), EmissionStrategy.timeoutError(Duration.ofSeconds(5L)));
        }
    }
}
