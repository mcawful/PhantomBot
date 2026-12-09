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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import tv.phantombot.twitch.eventsub.subscriptions.automod.message.AutomodMessageHold;

/**
 * Checks that the subscription types get their {@link EventSub} from {@link EventSub} itself
 *
 * @author mcawful
 */
class EventSubSubscriptionTypeTest {

    @Test
    void registeringSubscribesToTheEventSub() {
        EventSub eventSub = mock(EventSub.class);
        AutomodMessageHold listener = new AutomodMessageHold();

        ((EventSubSubscriptionType) listener).register(eventSub);

        verify(eventSub).subscribe(listener);
    }

    @Test
    void aSubscriptionWithoutAModeratorGetsTheBotsApiUserWhenItIsGivenToTheEventSub() {
        EventSub eventSub = mock(EventSub.class);
        when(eventSub.moderatorUserId()).thenReturn("456");
        AutomodMessageHold subscription = new AutomodMessageHold("123");
        assertNull(subscription.moderatorUserId());

        ((EventSubSubscriptionType) subscription).attach(eventSub);

        assertEquals("456", subscription.moderatorUserId());
    }

    @Test
    void aGivenModeratorIsKept() {
        EventSub eventSub = mock(EventSub.class);
        AutomodMessageHold subscription = new AutomodMessageHold("123", "789");

        ((EventSubSubscriptionType) subscription).attach(eventSub);

        assertEquals("789", subscription.moderatorUserId());
        verify(eventSub, never()).moderatorUserId();
    }

    @Test
    void aSubscriptionNotGivenToTheEventSubSaysHowToUseIt() {
        AutomodMessageHold subscription = new AutomodMessageHold("123", "789");

        IllegalStateException ex = assertThrows(IllegalStateException.class, subscription::isAlreadySubscribed);
        assertEquals("Create, delete and look up subscriptions through $.eventSub", ex.getMessage());
    }
}
