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
package tv.phantombot.app;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.support.GenericApplicationContext;

import net.engio.mbassy.listener.Handler;
import tv.phantombot.PhantomBot;
import tv.phantombot.event.Event;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.Listener;
import tv.phantombot.event.ManualEventRegistration;

/**
 * Checks that Spring registers {@link Listener} beans on the {@link EventBus} when it creates them
 *
 * @author mcawful
 */
class EventBusListenerRegistrationTest {

    /**
     * An event used only by this test
     */
    public static final class PingEvent extends Event {
    }

    /**
     * A listener that counts the events it receives
     */
    public static class Receiver implements Listener {

        final AtomicInteger received = new AtomicInteger();

        /**
         * Counts an event
         *
         * @param event the event
         */
        @Handler
        public void onPing(PingEvent event) {
            this.received.incrementAndGet();
        }
    }

    /**
     * A listener that must not be registered automatically
     */
    @ManualEventRegistration
    public static final class ManualReceiver extends Receiver {
    }

    /**
     * A listener bean receives events once Spring has created it, a lazy one only after it is created, and one marked
     * {@link ManualEventRegistration} never does
     */
    @Test
    void registersListenerBeans() {
        try (GenericApplicationContext context = new GenericApplicationContext()) {
            context.registerBean("eventBusListenerRegistration", BeanPostProcessor.class, PhantomBotApplication::eventBusListenerRegistration);
            context.registerBean("receiver", Receiver.class);
            context.registerBean("lazyReceiver", Receiver.class, bd -> bd.setLazyInit(true));
            context.registerBean("manualReceiver", ManualReceiver.class);
            context.refresh();

            Receiver receiver = context.getBean("receiver", Receiver.class);
            ManualReceiver manualReceiver = context.getBean(ManualReceiver.class);
            EventBus.instance().post(new PingEvent());
            assertEquals(1, receiver.received.get());
            assertEquals(0, manualReceiver.received.get());

            Receiver lazyReceiver = context.getBean("lazyReceiver", Receiver.class);
            assertEquals(0, lazyReceiver.received.get());
            EventBus.instance().post(new PingEvent());
            assertEquals(2, receiver.received.get());
            assertEquals(1, lazyReceiver.received.get());
            assertEquals(0, manualReceiver.received.get());

            EventBus.instance().unregister(receiver);
            EventBus.instance().unregister(lazyReceiver);
        }
    }
}
