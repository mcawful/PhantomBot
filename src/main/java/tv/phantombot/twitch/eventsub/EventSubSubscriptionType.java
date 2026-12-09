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

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Flow;
import java.util.stream.Collectors;

import reactor.core.publisher.Mono;
import tv.phantombot.event.EventBus;

/**
 * Abstract base class for EventSub Subscription Types
 *
 * @author gmt2001
 */
public abstract class EventSubSubscriptionType implements Flow.Subscriber<EventSubInternalEvent>  {

    protected EventSubSubscription subscription;
    protected String messageId;
    protected ZonedDateTime messageTimestamp;
    protected Flow.Subscription flowsubscription = null;
    /**
     * The {@link EventSub} that registered or created this subscription; {@code null} until then
     */
    private EventSub eventSub = null;

    protected EventSubSubscriptionType() {
    }

    protected EventSubSubscriptionType(EventSubSubscription subscription, String messageId, ZonedDateTime messageTimestamp) {
        this.subscription = subscription;
        this.messageId = messageId;
        this.messageTimestamp = messageTimestamp;
    }

    /**
     * Registers this object to get the notifications from {@link EventSub}; called by {@link EventSub} for the objects it makes from
     * each type
     *
     * @param eventSub the {@link EventSub}
     */
    final void register(EventSub eventSub) {
        this.attach(eventSub);
        if (!eventSub.isSubscribed(this)) {
            eventSub.subscribe(this);
        }
    }

    /**
     * Gives this object the {@link EventSub} it creates and deletes its subscription with, and fills in the defaults
     *
     * @param eventSub the {@link EventSub}
     */
    final void attach(EventSub eventSub) {
        if (this.eventSub == null) {
            this.eventSub = eventSub;
            this.fillDefaults(eventSub);
        }
    }

    /**
     * Fills in the parameters that were left out, from the {@link EventSub} that creates the subscription; no-op by default
     *
     * @param eventSub the {@link EventSub}
     */
    protected void fillDefaults(EventSub eventSub) {
    }

    /**
     * Returns the {@link EventSub} that registered or created this subscription
     *
     * @return the {@link EventSub}
     * @throws IllegalStateException if this object was not registered by {@link EventSub} or given to {@link EventSub#create(EventSubSubscriptionType)}
     */
    protected final EventSub eventSub() {
        if (this.eventSub == null) {
            throw new IllegalStateException("Create, delete and look up subscriptions through $.eventSub");
        }

        return this.eventSub;
    }

    /**
     * Returns the event bus, which gets the notifications as events
     *
     * @return the {@link EventBus}
     */
    protected final EventBus eventBus() {
        return this.eventSub().eventBus();
    }

    @Override
    public final void onSubscribe(Flow.Subscription subscription) {
        this.flowsubscription = subscription;
        this.flowsubscription.request(1);
    }

    @Override
    public final void onNext(EventSubInternalEvent item) {
        try {
            this.onEventSubInternalEvent(item);

            if (item instanceof EventSubInternalNotificationEvent nitem) {
                this.onEventSubInternalNotificationEvent(nitem);
            }

            if (item instanceof EventSubInternalRevocationEvent ritem) {
                this.onEventSubInternalRevocationEvent(ritem);
            }

            if (item instanceof EventSubInternalVerificationEvent vitem) {
                this.onEventSubInternalVerificationEvent(vitem);
            }
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }

        this.flowsubscription.request(1);
    }

    @Override
    public final void onError(Throwable throwable) {
        tv.phantombot.console.err.printStackTrace(throwable);
    }

    @Override
    public final void onComplete() {
        this.flowsubscription = null;
    }

    protected void onEventSubInternalEvent(EventSubInternalEvent e) {
    }

    protected void onEventSubInternalNotificationEvent(EventSubInternalNotificationEvent e) {
    }

    protected void onEventSubInternalRevocationEvent(EventSubInternalRevocationEvent e) {
    }

    protected void onEventSubInternalVerificationEvent(EventSubInternalVerificationEvent e) {
    }

    /**
     * Creates a new EventSub subscription, using the parameters provided via other methods or the constructor.
     * If a matching subscription already exists, it is returned instead
     *
     * @return
     */
    Mono<EventSubSubscription> create() {
        this.validateParameters();
        try {
            if (this.isAlreadySubscribed()) {
                return Mono.just(this.getExistingSubscription());
            } else {
                return this.eventSub().createSubscription(this.proposeSubscription());
            }
        } catch(Exception ex) {
            if (ex.getMessage().contains("\"status\":409")) {
                throw ex;
            }

            tv.phantombot.console.err.logStackTrace(ex);
        }

        return Mono.empty();
    }

    /**
     * Deletes the EventSub subscription matching the parameters in this object, if it can be found in the subscription list
     *
     * @return
     */
    Mono<Void> delete() {
        this.validateParameters();
        return this.eventSub().deleteSubscription(this.findMatchingSubscriptionId());
    }

    /**
     * Deletes all EventSub subscriptions matching the parameters in this object, if it can be found in the subscription list
     *
     * @return
     */
    List<Mono<Void>> deleteAll() {
        this.validateParameters();
        return this.findMatchingSubscriptionIds().stream().map(id -> this.eventSub().deleteSubscription(id)).collect(Collectors.toList());
    }

    /**
     * Compiles the parameters of this object into an {@link EventSubSubscription} that can be created
     *
     * @return
     */
    protected abstract EventSubSubscription proposeSubscription();

    /**
     * Actually creates the proposed {@link EventSubSubscription}
     *
     * @param type The subscription type to create
     * @param version The subscription type version
     * @param condition The conditions which will trigger notifications for this subscription
     * @return
     */
    protected EventSubSubscription proposeSubscriptionInternal(String type, String version, Map<String, String> condition) {
        return new EventSubSubscription("", EventSubSubscription.SubscriptionStatus.NOT_CREATED_YET, type, version, -1, condition, ZonedDateTime.now(), this.proposeTransport());
    }

    /**
     * Creates a transport for a proposed subscription
     *
     * @return
     */
    protected EventSubTransport proposeTransport() {
        String session_id = this.eventSub().sessionId();

        if (session_id == null || session_id.isBlank()) {
            this.eventSub().reconnect();
            throw new IllegalStateException("session_id");
        }

        return EventSubTransport.websocket(session_id);
    }

    /**
     * Validates that the provided parameters are acceptable for use in {@link proposeSubscription}
     *
     * @throws IllegalArgumentException One of the parameters is not acceptable
     */
    protected abstract void validateParameters() throws IllegalArgumentException;

    /**
     * Returns true if a subscription already exists in either the ENABLED or WEBHOOK_CALLBACK_VERIFICATION_PENDING states
     *
     * @return
     */
    public boolean isAlreadySubscribed() {
        return this.eventSub().subscriptions().values().stream().anyMatch(possibleSubscription -> {
            return this.isMatch(possibleSubscription)
                    && (possibleSubscription.status() == EventSubSubscription.SubscriptionStatus.ENABLED
                    || possibleSubscription.status() == EventSubSubscription.SubscriptionStatus.WEBHOOK_CALLBACK_VERIFICATION_PENDING);
        });
    }

    /**
     * Returns the existing subscription, if one already exists in either the ENABLED or WEBHOOK_CALLBACK_VERIFICATION_PENDING states
     *
     * @return
     */
    public EventSubSubscription getExistingSubscription() {
        return this.eventSub().subscriptions().values().stream().filter(possibleSubscription -> {
            return this.isMatch(possibleSubscription)
                    && (possibleSubscription.status() == EventSubSubscription.SubscriptionStatus.ENABLED
                    || possibleSubscription.status() == EventSubSubscription.SubscriptionStatus.WEBHOOK_CALLBACK_VERIFICATION_PENDING);
        }).findFirst().orElse(null);
    }

    /**
     * Returns the subscription id if a subscription already exists in either the ENABLED or WEBHOOK_CALLBACK_VERIFICATION_PENDING
     * states, otherwise null
     *
     * @return
     */
    public String findMatchingSubscriptionId() {
        return this.findMatchingSubscriptionIds().stream().findFirst().orElse(null);
    }

    /**
     * Returns all subscription ids if a subscription already exists in either the ENABLED or WEBHOOK_CALLBACK_VERIFICATION_PENDING
     * states, otherwise an empty list
     *
     * @return
     */
    public List<String> findMatchingSubscriptionIds() {
        return this.eventSub().subscriptions().values().stream().filter(possibleSubscription -> {
            return this.isMatch(possibleSubscription)
                    && (possibleSubscription.status() == EventSubSubscription.SubscriptionStatus.ENABLED
                    || possibleSubscription.status() == EventSubSubscription.SubscriptionStatus.WEBHOOK_CALLBACK_VERIFICATION_PENDING);
        }).map(EventSubSubscription::id).collect(Collectors.toList());
    }

    /**
     * Returns true if the provided subscription is an instance of the current subscription type and matches the current subscription conditions
     *
     * @param subscription
     * @return
     */
    protected abstract boolean isMatch(EventSubSubscription subscription);

    /**
     * Gets the subscription information, if the object was created as part of a notification
     *
     * @return
     */
    public EventSubSubscription subscription() {
        return this.subscription;
    }

    /**
     * Gets the message id, if the object was created as part of a notification
     *
     * @return
     */
    public String messageId() {
        return this.messageId;
    }

    /**
     * Gets the message timestamp, if the object was created as part of a notification
     *
     * @return
     */
    public ZonedDateTime messageTimestamp() {
        return this.messageTimestamp;
    }
}
