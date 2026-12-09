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
package tv.phantombot.twitch.eventsub.subscriptions.channel;

import java.time.ZonedDateTime;
import java.util.Map;

import tv.phantombot.twitch.eventsub.EventSub;
import tv.phantombot.twitch.eventsub.EventSubInternalNotificationEvent;
import tv.phantombot.twitch.eventsub.EventSubSubscription;
import tv.phantombot.twitch.eventsub.EventSubSubscriptionType;

import tv.phantombot.event.eventsub.channel.EventSubChannelFollowEvent;

/**
 * A specified channel receives a follow.
 *
 * @author gmt2001
 */
public final class ChannelFollow extends EventSubSubscriptionType {

    public static final String TYPE = "channel.follow";
    public static final String VERSION = "2";
    private String broadcaster_user_id;
    private String broadcaster_user_login;
    private String broadcaster_user_name;
    private String moderator_user_id;
    private String user_id;
    private String user_login;
    private String user_name;
    private String sFollowed_at;
    private ZonedDateTime followed_at;

    /**
     * Only used by EventSub for handler registration
     */
    public ChannelFollow() {
        super();
    }

    /**
     * Used by {@link onEventSubInternalNotificationEvent} to construct an object from an incoming notification
     *
     * @param e The event
     */
    public ChannelFollow(EventSubInternalNotificationEvent e) {
        super(e.subscription(), e.messageId(), e.messageTimestamp());
        this.broadcaster_user_id = e.event().getString("broadcaster_user_id");
        this.broadcaster_user_login = e.event().getString("broadcaster_user_login");
        this.broadcaster_user_name = e.event().getString("broadcaster_user_name");
        this.user_id = e.event().getString("user_id");
        this.user_login = e.event().getString("user_login");
        this.user_name = e.event().getString("user_name");
        this.sFollowed_at = e.event().getString("followed_at");
        this.followed_at = EventSub.parseDate(this.sFollowed_at);
    }

    /**
     * Constructor
     * <p>
     * The moderator is the bot's API user, filled in when the subscription is given to {@link EventSub#create(EventSubSubscriptionType)}
     *
     * @param broadcaster_user_id The user id of the broadcaster
     */
    public ChannelFollow(String broadcaster_user_id) {
        this(broadcaster_user_id, (String) null);
    }

    /**
     * Constructor
     *
     * @param broadcaster_user_id The user id of the broadcaster
     * @param moderator_user_id The ID of the moderator of the channel you want to get notifications for. If you have authorization from the broadcaster rather than a moderator, specify the broadcaster's user ID here
     */
    public ChannelFollow(String broadcaster_user_id, String moderator_user_id) {
        super();
        this.broadcaster_user_id = broadcaster_user_id;
        this.moderator_user_id = moderator_user_id;
    }

    /**
     * Uses the bot's API user as the moderator if none was given
     *
     * @param eventSub the {@link EventSub}
     */
    @Override
    protected void fillDefaults(EventSub eventSub) {
        if (this.moderator_user_id == null) {
            this.moderator_user_id = eventSub.moderatorUserId();
        }
    }

    @Override
    protected EventSubSubscription proposeSubscription() {
        return this.proposeSubscriptionInternal(ChannelFollow.TYPE, ChannelFollow.VERSION,
            Map.of("broadcaster_user_id", this.broadcaster_user_id, "moderator_user_id", this.moderator_user_id));
    }

    @Override
    protected void validateParameters() throws IllegalArgumentException {
        if (this.broadcaster_user_id == null || this.broadcaster_user_id.isBlank() || !this.broadcaster_user_id.matches("[0-9]+")
                || this.broadcaster_user_id.startsWith("-") || this.broadcaster_user_id.startsWith("0")) {
            throw new IllegalArgumentException("broadcaster_user_id must be a valid id");
        }
        if (this.moderator_user_id == null || this.moderator_user_id.isBlank() || !this.moderator_user_id.matches("[0-9]+")
                || this.moderator_user_id.startsWith("-") || this.moderator_user_id.startsWith("0")) {
            throw new IllegalArgumentException("moderator_user_id must be a valid id");
        }
    }

    @Override
    protected void onEventSubInternalNotificationEvent(EventSubInternalNotificationEvent e) {
        try {
            if (e.subscription().type().equals(ChannelFollow.TYPE)) {
                EventSub.debug(ChannelFollow.TYPE);
                this.eventBus().postAsync(new EventSubChannelFollowEvent(new ChannelFollow(e)));
            }
        } catch (Exception ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }

    @Override
    protected boolean isMatch(EventSubSubscription subscription) {
        return subscription.type().equals(ChannelFollow.TYPE)
            && subscription.condition().get("broadcaster_user_id").equals(this.broadcaster_user_id)
            && subscription.condition().get("moderator_user_id").equals(this.moderator_user_id);
    }

    /**
     * The broadcaster's user ID.
     *
     * @return
     */
    public String broadcasterUserId() {
        return this.broadcaster_user_id;
    }

    /**
     * The broadcaster's user login.
     *
     * @return
     */
    public String broadcasterUserLogin() {
        return this.broadcaster_user_login;
    }

    /**
     * The broadcaster's user display name.
     *
     * @return
     */
    public String broadcasterUserName() {
        return this.broadcaster_user_name;
    }

    /**
     * The new follower's user ID.
     *
     * @return
     */
    public String userId() {
        return this.user_id;
    }

    /**
     * The new follower's user login.
     *
     * @return
     */
    public String userLogin() {
        return this.user_login;
    }

    /**
     * The new follower's user display name.
     *
     * @return
     */
    public String userName() {
        return this.user_name;
    }

    /**
     * The timestamp of when the follow occurred as a string.
     *
     * @return
     */
    public String followedAtString() {
        return this.sFollowed_at;
    }

    /**
     * The timestamp of when the follow occurred.
     *
     * @return
     */
    public ZonedDateTime followedAt() {
        return this.followed_at;
    }
}
