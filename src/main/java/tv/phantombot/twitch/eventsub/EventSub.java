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
package tv.phantombot.twitch.eventsub;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.SubmissionPublisher;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import javax.net.ssl.SSLException;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONStringer;

import tv.phantombot.app.DebugSettings;
import tv.phantombot.net.http.URIUtil;
import tv.phantombot.net.websocket.WSClient;
import tv.phantombot.net.websocket.WsClientFrameHandler;
import tv.phantombot.scheduling.ExecutorService;
import tv.phantombot.twitch.eventsub.EventSubSubscription.SubscriptionStatus;
import tv.phantombot.util.Reflect;
import tv.phantombot.util.ratelimit.ExponentialBackoff;

import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.http.websocketx.CloseWebSocketFrame;
import io.netty.handler.codec.http.websocketx.PingWebSocketFrame;
import io.netty.handler.codec.http.websocketx.PongWebSocketFrame;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketCloseStatus;
import io.netty.handler.codec.http.websocketx.WebSocketFrame;
import net.engio.mbassy.listener.Handler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.app.StopCoordinator;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.Listener;
import tv.phantombot.event.ManualEventRegistration;
import tv.phantombot.event.eventsub.EventSubDisconnectedEvent;
import tv.phantombot.event.eventsub.EventSubWelcomeEvent;
import tv.phantombot.event.twitch.TwitchOAuthReauthorizedEvent;
import tv.phantombot.twitch.auth.TwitchValidate;
import tv.phantombot.twitch.helix.Helix;

/**
 * Manages EventSub subscriptions
 *
 * @author gmt2001
 */
@Component
@ManualEventRegistration
public final class EventSub extends SubmissionPublisher<EventSubInternalEvent> implements WsClientFrameHandler, Listener {

    /**
     * The debug settings
     */
    private static final DebugSettings DEBUG_SETTINGS = new DebugSettings(CaselessProperties.instance());

    private final CaselessProperties caselessProperties;
    private final EventBus eventBus;
    private final ObjectProvider<Helix> helixProvider;
    private final Reflect reflect;
    private final ObjectProvider<TwitchValidate> twitchValidateProvider;

    /**
     * Constructor. Schedules a task to remove handled messages from the anti-duplicate map when they expire. Loads the subscription types. Starts the WebSocket connection
     *
     * @param caselessProperties the {@link CaselessProperties}
     * @param eventBus the {@link EventBus}
     * @param helixProvider provides the {@link Helix}
     * @param reflect the {@link Reflect}
     * @param stopCoordinator the {@link StopCoordinator}, which shuts EventSub down when the bot exits
     * @param twitchValidateProvider provides the {@link TwitchValidate}
     */
    private EventSub(CaselessProperties caselessProperties, EventBus eventBus, ObjectProvider<Helix> helixProvider, Reflect reflect,
            StopCoordinator stopCoordinator, ObjectProvider<TwitchValidate> twitchValidateProvider) {
        this.caselessProperties = caselessProperties;
        this.eventBus = eventBus;
        this.helixProvider = helixProvider;
        this.reflect = reflect;
        this.twitchValidateProvider = twitchValidateProvider;
        stopCoordinator.register(StopCoordinator.Step.EVENTSUB, () -> {
            tv.phantombot.console.debug.println("Shutdown EventSub");
            this.shutdown();
        });

        debug("Starting EventSub");
        ExecutorService.schedule(() -> {
            try {
                this.reflect.loadPackageRecursive(EventSubSubscriptionType.class.getName()
                    .substring(0, EventSubSubscriptionType.class.getName().lastIndexOf('.')))
                .getSubTypesOf(EventSubSubscriptionType.class).stream().forEachOrdered((c) -> {
                    for (Constructor<?> constructor : c.getConstructors()) {
                        if (constructor.getParameterCount() == 0) {
                            try {
                                ((EventSubSubscriptionType) constructor.newInstance()).register(this);
                            } catch (InstantiationException | IllegalAccessException | IllegalArgumentException | InvocationTargetException ex) {
                                tv.phantombot.console.err.printStackTrace(ex);
                            }
                        }
                    }
                });

                ExecutorService.scheduleAtFixedRate(() -> {
                    this.refreshSubscriptions();
                }, 0, 1, TimeUnit.HOURS);

                ExecutorService.schedule(() -> {
                    try {
                        if (this.twitchValidateProvider.getObject().isAPIValid()) {
                            this.connect();
                        }
                    } catch (Exception ex) {
                        debug("constructor connect", ex);
                    }
                }, 15, TimeUnit.SECONDS);

                ExecutorService.scheduleWithFixedDelay(() -> this.cleanupDuplicates(), CLEANUP_INTERVAL.toMillis(), CLEANUP_INTERVAL.toMillis(), TimeUnit.MILLISECONDS);
            } catch (Exception ex) {
                debug("constructor", ex);
            }
        }, 100, TimeUnit.MILLISECONDS);
    }

    private static final Duration CLEANUP_INTERVAL = Duration.ofMinutes(2);
    private String session_id = null;
    private final ConcurrentMap<String, ZonedDateTime> handledMessages = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, EventSubSubscription> subscriptions = new ConcurrentHashMap<>();
    private final ReentrantReadWriteLock rwl = new ReentrantReadWriteLock();
    private WSClient client = null;
    private WSClient oldClient = null;
    private boolean reconnecting = false;
    private Instant lastKeepAlive = Instant.MIN;
    private Duration keepaliveTimeout = Duration.ZERO;
    private ExponentialBackoff backoff = new ExponentialBackoff(Duration.ofSeconds(1), Duration.ofMinutes(5), Duration.ofSeconds(30));
    private ScheduledFuture<?> keepAliveFuture;

    /**
     * Singleton instance getter.
     *
     * @return
     * @deprecated Inject {@link EventSub} with Spring instead; this method is kept for scripts and for code outside the application context
     */
    @Deprecated
    public static EventSub instance() {
        return PhantomBotApplication.getBean(EventSub.class);
    }

    /**
     * The default moderator user id, the bot's API user, used by the subscription types that need a moderator when none is given
     *
     * @return the user id
     */
    public String moderatorUserId() {
        return this.twitchValidateProvider.getObject().getAPIUserID();
    }

    /**
     * The event bus, which gets the notifications as events
     *
     * @return the {@link EventBus}
     */
    EventBus eventBus() {
        return this.eventBus;
    }

    /**
     * Creates a subscription. If a matching subscription already exists, it is returned instead
     *
     * @param type the subscription, such as {@code new ChannelFollow(broadcasterId)}
     * @return the subscription, or an empty {@link Mono} if it could not be created
     */
    public Mono<EventSubSubscription> create(EventSubSubscriptionType type) {
        type.attach(this);
        return type.create();
    }

    /**
     * Deletes the subscription matching the parameters of the given object, if it is in the subscription list
     *
     * @param type the subscription
     * @return the delete request
     */
    public Mono<Void> delete(EventSubSubscriptionType type) {
        type.attach(this);
        return type.delete();
    }

    /**
     * Deletes all subscriptions matching the parameters of the given object that are in the subscription list
     *
     * @param type the subscription
     * @return the delete requests
     */
    public List<Mono<Void>> deleteAll(EventSubSubscriptionType type) {
        type.attach(this);
        return type.deleteAll();
    }

    /**
     * Handles a test payload as if it came from Twitch
     *
     * @param type Subscription Type
     * @param version Subscription Version
     * @param payload EventSub payload
     */
    public void sendTestEvent(String type, String version, String payload) {
        JSONStringer meta = new JSONStringer();
        meta.object()
            .key("metadata").object()
                .key("message_id").value(UUID.randomUUID().toString())
                .key("message_type").value("notification")
                .key("message_timestamp").value(ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
                .key("subscription_type").value(type)
                .key("subscription_version").value(version)
            .endObject()
            .key("payload").value(new JSONObject(payload))
        .endObject();
        this.handleFrame(null, new TextWebSocketFrame(meta.toString()));
    }

    /**
     * Indicates if EventSub debug output is enabled
     *
     * @return
     */
    public static boolean debug() {
        return DEBUG_SETTINGS.eventSubDebug();
    }

    /**
     * Logs a debug message for EventSub
     *
     * @param message The message to log
     */
    public static void debug(String message) {
        debug(message, null);
    }

    /**
     * Logs a debug message for EventSub
     *
     * @param message The message to log
     * @param ex The exception to log
     */
    public static void debug(String message, Throwable ex) {
        if (debug()) {
            tv.phantombot.console.debug.println(message);

            if (ex != null) {
                tv.phantombot.console.debug.printStackTrace(ex);
            }
        }
    }

    /**
     * Gets all current EventSub subscriptions
     *
     * @return
     */
    public Map<String, EventSubSubscription> subscriptions() {
        return Collections.unmodifiableMap(this.subscriptions);
    }

    /**
     * Returns the WebSocket session ID
     *
     * @return
     */
    public String sessionId() {
        this.rwl.readLock().lock();
        try {
            return this.session_id;
        } finally {
            this.rwl.readLock().unlock();
        }
    }

    /**
     * Deletes a subscription
     *
     * @param id The id of the subscription to delete
     * @return
     */
    public Mono<Void> deleteSubscription(String id) {
        return Mono.<Void>create(emitter -> {
            try {
                this.helixProvider.getObject().deleteEventSubSubscriptionAsync(id).doOnSuccess(response -> {
                    if (response.has("error")) {
                        if (debug()) {
                            debug("deleteSubscription(" + id + ") error " + response.toString(4));
                        }
                        emitter.error(new IOException(response.toString()));
                    } else {
                        if (debug()) {
                            debug("deleteSubscription(" + id + ") success " + response.toString(4));
                        }
                        if (this.subscriptions.containsKey(id)) {
                            this.updateSubscription(this.subscriptions.get(id), EventSubSubscription.SubscriptionStatus.API_REMOVED);
                        }
                        emitter.success();
                    }
                }).doOnError(ex -> {
                    debug("deleteSubscription(" + id + ") doOnError", ex);
                    emitter.error(ex);
                    tv.phantombot.console.debug.println("Failed to delete subscription [" + ex.getClass().getSimpleName() + "]: " + ex.getMessage());
                }).subscribe();
            } catch (IllegalArgumentException | JSONException ex) {
                debug("deleteSubscription(" + id + ") catch", ex);
                emitter.error(ex);
                tv.phantombot.console.debug.println("Failed to delete subscription [" + ex.getClass().getSimpleName() + "]: " + ex.getMessage());
            }
        }).publishOn(Schedulers.boundedElastic());
    }

    /**
     * Refreshes the internal list of existing subscriptions
     */
    public void refreshSubscriptions() {
        this.refreshSubscriptions(null);
    }

    /**
     * Refreshes the internal list of existing subscriptions
     *
     * @param after The pagination cursor
     */
    private void refreshSubscriptions(String after) {
        this.helixProvider.getObject().getEventSubSubscriptionsAsync(null, null, null, after).doOnSuccess(response -> {
            if (response.has("error")) {
                if (debug()) {
                    debug("refreshSubscriptions(" + after + ") error " + response.toString(4));
                }
            } else {
                if (debug()) {
                    debug("refreshSubscriptions(" + after + ") success " + response.toString(4));
                }

                JSONArray jsa = response.getJSONArray("data");

                for (int i = 0; i < jsa.length(); i++) {
                    EventSubSubscription subscription = EventSubSubscription.fromJSON(jsa.getJSONObject(i));
                    if (!this.shouldCleanupSubscription(subscription)) {
                        this.updateSubscription(subscription);
                    }
                }

                JSONObject pagination = response.getJSONObject("pagination");
                if (pagination.has("cursor") && !pagination.isNull("cursor")) {
                    this.refreshSubscriptions(pagination.getString("cursor"));
                } else {
                    this.cleanupSubscriptions();
                }
            }
        }).doOnError(ex -> {
            debug("refreshSubscriptions(" + after + ") doOnError", ex);
            tv.phantombot.console.debug.println("Failed to refresh subscriptions [" + ex.getClass().getSimpleName() + "]: " + ex.getMessage());
        }).subscribe();
    }

    /**
     * Performs the create action for an {@link EventSubSubscriptionType}
     *
     * @param proposedSubscription The {@link EventSubSubscription} spec to create
     * @return The new subscription
     */
    Mono<EventSubSubscription> createSubscription(EventSubSubscription proposedSubscription) {
        return Mono.<EventSubSubscription>create(emitter -> {
            try {
                JSONStringer request = new JSONStringer();
                request.object();
                request.key("type").value(proposedSubscription.type());
                request.key("version").value(proposedSubscription.version());
                request.key("condition").object();
                proposedSubscription.condition().entrySet().forEach(kvp -> {
                    request.key(kvp.getKey()).value(kvp.getValue());
                });
                request.endObject();
                request.key("transport").object();
                request.key("method").value(proposedSubscription.transport().method());
                if (proposedSubscription.transport().hasCallback()) {
                    request.key("callback").value(proposedSubscription.transport().callback());
                }
                if (proposedSubscription.transport().hasSecret()) {
                    request.key("secret").value(proposedSubscription.transport().secret());
                }
                if (proposedSubscription.transport().hasSessionId()) {
                    request.key("session_id").value(proposedSubscription.transport().sessionId());
                }
                request.endObject();
                request.endObject();

                this.helixProvider.getObject().createEventSubSubscriptionAsync(request.toString()).doOnSuccess(response -> {
                    if (response.has("error")) {
                        if (debug()) {
                            debug("createSubscription(" + proposedSubscription.type() + ") error " + response.toString(4));
                        }
                        emitter.error(new IOException(response.toString()));
                    } else {
                        if (debug()) {
                            debug("createSubscription(" + proposedSubscription.type() + ") success " + response.toString(4));
                        }
                        EventSubSubscription subscription = EventSubSubscription.fromJSON(response.getJSONArray("data").getJSONObject(0));
                        this.updateSubscription(subscription);
                        emitter.success(subscription);
                    }
                }).doOnError(ex -> {
                    debug("createSubscription(" + proposedSubscription.type() + ") doOnError", ex);
                    emitter.error(ex);
                    tv.phantombot.console.debug.println("Failed to create subscription [" + ex.getClass().getSimpleName() + "]: " + ex.getMessage());
                }).subscribe();
            } catch (IllegalArgumentException | JSONException ex) {
                debug("createSubscription(" + proposedSubscription.type() + ") catch", ex);
                emitter.error(ex);
                tv.phantombot.console.debug.println("Failed to create subscription [" + ex.getClass().getSimpleName() + "]: " + ex.getMessage());
            }
        }).publishOn(Schedulers.boundedElastic());
    }

    /**
     * Parses a date from an EventSub message into a {@link ZonedDateTime}
     *
     * @param date A date string to parse in RFC3339 format
     * @return
     */
    public static ZonedDateTime parseDate(String date) {
        try {
            return ZonedDateTime.parse(date, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        } catch (DateTimeParseException ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }

        return ZonedDateTime.now();
    }

    /**
     * Checks if the specified message has already been handled
     *
     * @param messageId The message id to check
     * @param timestamp The timestamp of the message
     * @return
     */
    boolean isDuplicate(String messageId, ZonedDateTime timestamp) {
        return this.handledMessages.putIfAbsent(messageId, timestamp) != null;
    }

    /**
     * Updates the local {@link EventSubSubscription} object with a new status
     *
     * @param subscription The subscription to update
     * @param newStatus The new status
     */
    private void updateSubscription(EventSubSubscription subscription, EventSubSubscription.SubscriptionStatus newStatus) {
        this.updateSubscription(subscription.clone(newStatus));
    }

    /**
     * Adds/updates an {@link EventSubSubscription} in the local cache and updates the subscription total
     *
     * @param subscription The subscription to add/update
     */
    private void updateSubscription(EventSubSubscription subscription) {
        this.subscriptions.put(subscription.id(), subscription);
    }

    /**
     * Determines if the provided subscription should be cleaned up
     * 
     * @param subscription The subscription to check
     * @return {@c true} if the subscription should be cleaned up
     */
    private boolean shouldCleanupSubscription(EventSubSubscription subscription) {
        return subscription.status() != SubscriptionStatus.ENABLED || !subscription.transport().sessionId().equals(this.session_id);
    }

    /**
     * Removes non-enabled subscriptions from the subscription list
     */
    private void cleanupSubscriptions() {
        this.subscriptions.forEach((id, subscription) -> {
            if (this.shouldCleanupSubscription(subscription)) {
                this.subscriptions.remove(id);
            }
        });
    }

    /**
     * Removes expired message ids from the duplicate list
     */
    private void cleanupDuplicates() {
        ZonedDateTime expires = ZonedDateTime.now();
        this.handledMessages.forEach((id, ts) -> {
            if (ts.isBefore(expires)) {
                this.handledMessages.remove(id);
            }
        });
    }

    /**
     * Checks if the Keep-Alive timeout has been reached
     */
    private void checkKeepAlive() {
        boolean shouldReconnect = false;
        this.rwl.readLock().lock();
        try {
            shouldReconnect = this.lastKeepAlive != Instant.MIN && Duration.between(this.lastKeepAlive, Instant.now()).compareTo(this.keepaliveTimeout) > 0;
        } finally {
            this.rwl.readLock().unlock();
        }

        if (shouldReconnect) {
            debug("KeepAlive Failed");
            this.reconnect();
        }
    }

    /**
     * Restarts EventSub when the API OAuth is re-authorized manually
     *
     * @param event The event object
     */
    @Handler
    public void onTwitchOAuthReauthorizedEvent(TwitchOAuthReauthorizedEvent event) {
        if (event.isAPI()) {
            debug("APIOAuth Reauthorized");
            this.reconnecting = false;
            this.reconnect();
        }
    }

    /**
     * Restarts the EventSub connection
     */
    public void reconnect() {
        if (this.backoff == null || (this.reconnecting && this.backoff.GetLastBackoff().plusSeconds(10).isAfter(Instant.now()))) {
            return;
        }

        if (!this.backoff.GetIsBackingOff()) {
            tv.phantombot.console.out.println("Reconnecting to EventSub in " + Duration.ofMillis(this.backoff.GetNextInterval()).toString());
            this.reconnecting = false;
            this.backoff.BackoffOnceAsync(() -> {
                ExecutorService.schedule(() -> {
                    if (this.client == null || !this.client.connected() || this.session_id == null) {
                        tv.phantombot.console.warn.println("Failed to connect to EventSub, reconnecting...");
                        this.reconnect();
                    }
                }, 15, TimeUnit.SECONDS); 
                this.connect();
            });
        }
    }

    /**
     * Connects to EventSub
     */
    private void connect() {
        this.connect("wss://eventsub.wss.twitch.tv/ws");
    }

    /**
     * Connects to EventSub at the specified URI
     *
     * @param uri The URI to connect to
     */
    private synchronized void connect(String uri) {
        if (!this.reconnecting) {
            if (this.client != null) {
                try {
                    this.oldClient = this.client;
                    this.client = null;
                    this.oldClient.close();
                } catch (Exception ex) {
                    tv.phantombot.console.err.logStackTrace(ex);
                }
            }

            this.rwl.writeLock().lock();
            try {
                this.session_id = null;
                this.lastKeepAlive = Instant.MIN;
                if (this.keepAliveFuture != null) {
                    this.keepAliveFuture.cancel(true);
                }
            } catch (Exception ex) {
                tv.phantombot.console.err.logStackTrace(ex);
            } finally {
                this.rwl.writeLock().unlock();
            }
        } else {
            this.oldClient = this.client;
        }

        debug("Connecting...");

        try {
            this.client = new WSClient(URIUtil.create(uri), this);
            this.client.connect();
        } catch (InterruptedException | SSLException ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }

    /**
     * Parses an EventSub websocket message
     *
     * @param jso The JSON data to parse
     */
    private void handleMessage(JSONObject jso) {
        boolean handled = false;
        if (debug()) {
            debug("handleMessage jso " + jso.toString(4));
        }
        if (jso.has("metadata")) {
            JSONObject metadata = jso.getJSONObject("metadata");
            if (jso.has("payload")) {
                JSONObject payload = jso.getJSONObject("payload");
                if (metadata.has("message_id")) {
                    String message_id = metadata.getString("message_id");
                    if (metadata.has("message_timestamp")) {
                        ZonedDateTime message_timestamp = parseDate(metadata.getString("message_timestamp"));
                        if (!this.isDuplicate(message_id, message_timestamp)) {
                            if (metadata.has("message_type")) {
                                String message_type = metadata.getString("message_type");
                                switch (message_type) {
                                    case "session_welcome":
                                        if (payload.has("session")) {
                                            JSONObject session = payload.getJSONObject("session");
                                            if (session.has("id")) {
                                                handled = true;
                                                this.rwl.writeLock().lock();
                                                try {
                                                    this.session_id = session.getString("id");
                                                    this.keepaliveTimeout = Duration.ofSeconds(session.getLong("keepalive_timeout_seconds")).plusSeconds(1);
                                                    this.lastKeepAlive = Instant.now();
                                                    this.keepAliveFuture = ExecutorService.scheduleAtFixedRate(() -> this.checkKeepAlive(), this.keepaliveTimeout.toMillis(), this.keepaliveTimeout.toMillis(), TimeUnit.MILLISECONDS);
                                                } finally {
                                                    this.rwl.writeLock().unlock();
                                                }

                                                debug("handleMessage welcome " + (this.reconnecting ? " (reconnecting) " : ""));
                                                this.refreshSubscriptions();

                                                this.eventBus.postAsync(new EventSubWelcomeEvent(this.reconnecting));

                                                if (this.reconnecting) {
                                                    this.reconnecting = false;
                                                    this.oldClient.close(WebSocketCloseStatus.NORMAL_CLOSURE);
                                                }
                                            }
                                        }
                                        break;
                                    case "session_keepalive":
                                        handled = true;
                                        this.rwl.writeLock().lock();
                                        try {
                                            this.lastKeepAlive = Instant.now();
                                        } finally {
                                            this.rwl.writeLock().unlock();
                                        }
                                        debug("handleMessage keepalive");
                                        break;
                                    case "session_reconnect":
                                        if (payload.has("session")) {
                                            JSONObject session = payload.getJSONObject("session");
                                            if (session.has("reconnect_url")) {
                                                handled = true;
                                                this.rwl.writeLock().lock();
                                                try {
                                                    this.lastKeepAlive = Instant.now();
                                                } finally {
                                                    this.rwl.writeLock().unlock();
                                                }

                                                debug("handleMessage reconnect");

                                                tv.phantombot.console.out.println("EventSub received a force-reconnect");

                                                if (this.backoff != null) {
                                                    this.reconnecting = true;
                                                    this.backoff.Reset();
                                                    this.backoff.BackoffAsync(() -> {
                                                        this.connect(session.getString("reconnect_url"));
                                                    });
                                                }
                                            }
                                        }
                                        break;
                                    case "revocation":
                                        handled = true;
                                        debug("handleMessage revoked");
                                        EventSubInternalRevocationEvent event = new EventSubInternalRevocationEvent(metadata, payload);
                                        this.updateSubscription(event.subscription());
                                        this.submit(event);
                                        break;
                                    case "notification":
                                        handled = true;
                                        debug("handleMessage notification");
                                        this.rwl.writeLock().lock();
                                        try {
                                            this.lastKeepAlive = Instant.now();
                                        } finally {
                                            this.rwl.writeLock().unlock();
                                        }
                                        this.submit(new EventSubInternalNotificationEvent(metadata, payload));
                                        break;
                                }
                            }
                        } else {
                            debug("handleMessage duplicate " + message_id);
                        }
                    }
                }
            }
        }

        if (!handled) {
            debug("handleMessage !handled");
        }
    }

    @Override
    public void handleFrame(ChannelHandlerContext ctx, WebSocketFrame frame) {
        if (frame instanceof PingWebSocketFrame pingFrame) {
            debug("handleFrame PING");
            this.client.send(new PongWebSocketFrame(pingFrame.content()));
        } else if (frame instanceof CloseWebSocketFrame closeFrame) {
            debug("handleFrame CLOSE");
            tv.phantombot.console.out.println("EventSub connection closed [" + closeFrame.statusCode() +"] " + closeFrame.reasonText());
        } else if (frame instanceof TextWebSocketFrame textFrame) {
            try {
                debug("handleFrame TEXT");
                handleMessage(new JSONObject(textFrame.text()));
            } catch (JSONException ex) {
                tv.phantombot.console.err.printStackTrace(ex);
            }
        }
    }

    @Override
    public void handshakeComplete(ChannelHandlerContext ctx) {
        debug("handshakeComplete");
        tv.phantombot.console.out.println("EventSub connected");
    }

    @Override
    public void onClose() {
        if (this.oldClient != null && !this.oldClient.connected()) {
            debug("onClose oldClient");
            this.oldClient = null;
        }
        if (this.client != null && !this.client.connected()) {
            debug("onClose client");
            this.rwl.writeLock().lock();
            try {
                this.session_id = null;
                this.lastKeepAlive = Instant.MIN;
                if (this.keepAliveFuture != null) {
                    this.keepAliveFuture.cancel(true);
                }
                this.eventBus.postAsync(new EventSubDisconnectedEvent());
                tv.phantombot.console.out.println("EventSub connection closed");
                this.reconnect();
            } finally {
                this.rwl.writeLock().unlock();
            }
            this.client = null;
        }
    }

    /**
     * Shuts down EventSub
     */
    public void shutdown() {
        if (this.client != null) {
            this.backoff = null;
            this.client.close(WebSocketCloseStatus.NORMAL_CLOSURE);
        }
    }
}
