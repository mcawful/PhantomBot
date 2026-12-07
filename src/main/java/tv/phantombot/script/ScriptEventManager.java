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
package tv.phantombot.script;

import java.util.ArrayList;
import java.util.List;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.engio.mbassy.listener.Handler;
import org.apache.commons.text.WordUtils;

import tv.phantombot.util.Reflect;

import org.springframework.stereotype.Component;
import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.app.StopCoordinator;
import tv.phantombot.event.Event;
import tv.phantombot.event.Listener;

@Component
public final class ScriptEventManager implements Listener {

    private final ConcurrentHashMap<String, ScriptEventHandler> events = new ConcurrentHashMap<>();
    private final List<String> classes = new ArrayList<>();
    private boolean isKilled = false;

    /**
     * Method to get this instance.
     *
     * @return
     * @deprecated Inject {@link ScriptEventManager} with Spring instead; this method is kept for scripts and for code outside the application context
     */
    @Deprecated
    public static ScriptEventManager instance() {
        return PhantomBotApplication.getBean(ScriptEventManager.class);
    }

    private final Reflect reflect;

    /**
     * Class constructor.
     *
     * @param reflect the {@link Reflect}
     * @param stopCoordinator the {@link StopCoordinator}, which stops sending events to the scripts when the bot exits
     */
    private ScriptEventManager(Reflect reflect, StopCoordinator stopCoordinator) {
        this.reflect = reflect;
        stopCoordinator.register(StopCoordinator.Step.SCRIPT_EVENTS, this::kill);

        registerClasses();
    }

    private void registerClasses() {
        this.reflect
        .loadPackageRecursive(Event.class.getName()
            .substring(0, Event.class.getName().lastIndexOf('.')))
        .getSubTypesOf(Event.class).stream()
        .filter((c) -> (!this.classes.contains(c.getName()
            .substring(0, c.getName().lastIndexOf('.')))))
        .forEachOrdered((c) -> {
            this.classes.add(c.getName().substring(0, c.getName().lastIndexOf('.')));
            tv.phantombot.console.debug.println("Registered event package " + c.getName().substring(0, c.getName().lastIndexOf('.')));
        });
    }

    /**
     * Method that handles events.
     *
     * @param event
     */
    @Handler
    public void onEvent(Event event) {
        if (!isKilled) {
            try {
                String eventName = event.getClass().getSimpleName();
                ScriptEventHandler e = events.get(eventName);

                if (e != null) {
                    tv.phantombot.script.RhinoRuntime.getContextFactory().enterContext();
                    try {
                        e.handle(event);
                    } finally {
                        org.mozilla.javascript.Context.exit();
                    }
                }

                tv.phantombot.console.debug.println("Dispatched event " + eventName);
            } catch (Exception ex) {
                tv.phantombot.console.err.println("Failed to dispatch event " + event.getClass().getName());
                tv.phantombot.console.err.printStackTrace(ex, false, true);
            }
        }
    }

    /**
     * Method to see if an event exists, this is used from init.js.
     *
     * @param eventName
     * @return
     */
    public boolean hasEvent(String eventName) {
        return events.containsKey((WordUtils.capitalize(eventName) + "Event"));
    }

    /**
     * Method to register event handlers.
     *
     * @param eventName
     * @param handler
     */
    public void register(String eventName, ScriptEventHandler handler) {
        register(eventName, handler, true);
    }

    protected String formatEventName(String input) {
        return input.substring(0, 1).toLowerCase() + input.substring(1).replace("Event", "");
    }

    protected List<String> getEventNames() {
        return this.reflect.loadPackageRecursive(Event.class.getName()
            .substring(0, Event.class.getName().lastIndexOf('.')))
        .getSubTypesOf(Event.class).stream()
        .map((c) -> this.formatEventName(c.getName()
            .substring(c.getName().lastIndexOf('.') + 1))).collect(Collectors.toList());
    }

    private void register(String eventName, ScriptEventHandler handler, boolean recurse) {
        String ceventName = WordUtils.capitalize(eventName) + (eventName.equalsIgnoreCase("Event") ? "" : "Event");
        Class<? extends Event> event = null;

        for (String c : classes) {
            try {
                event = Class.forName(c + "." + ceventName).asSubclass(Event.class);
                break;
            } catch (ClassNotFoundException ex) {

            }
        }

        if (event != null) {
            events.put(event.getSimpleName(), handler);
        } else if (recurse) {
            registerClasses();
            register(eventName, handler, false);
        } else {
            tv.phantombot.console.err.println("Event class not found for: " + eventName);
        }
    }

    /**
     * Method to unregister an event handler.
     *
     * @param handler
     */
    public void unregister(ScriptEventHandler handler) {
        Set<Entry<String, ScriptEventHandler>> entries = events.entrySet();

        entries.stream().filter((e) -> (e.getValue() == handler)).forEachOrdered((e) -> {
            events.remove(e.getKey());
        });
    }

    /**
     * Method to kill this instance.
     */
    public void kill() {
        this.isKilled = true;
    }
}
