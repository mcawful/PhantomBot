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
package tv.phantombot.web.panel.actions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.ScheduledExecutorService;

import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import tv.phantombot.event.EventBus;
import tv.phantombot.event.webpanel.websocket.WebPanelSocketUpdateEvent;
import tv.phantombot.web.panel.PanelAccess;
import tv.phantombot.web.panel.PanelBroadcaster;
import tv.phantombot.web.panel.PanelScriptEndpoint;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.server.WsSession;

/**
 * Checks that the panel's {@code socket_event} requests reach the {@link PanelScriptEndpoint} of their script name on the thread pool,
 * and the scripts, once they pass the permission check
 *
 * @author mcawful
 */
class ScriptEventActionTest {

    private final EventBus eventBus = mock(EventBus.class);
    private final PanelAccess access = mock(PanelAccess.class);
    private final PanelBroadcaster broadcaster = mock(PanelBroadcaster.class);
    private final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
    private final PanelScriptEndpoint endpoint = endpoint("MadeUpEndpoint.java");
    private final PanelUser user = mock(PanelUser.class);
    private final WsSession session = mock(WsSession.class);

    private static PanelScriptEndpoint endpoint(String script) {
        PanelScriptEndpoint endpoint = mock(PanelScriptEndpoint.class);
        when(endpoint.script()).thenReturn(script);
        return endpoint;
    }

    @BeforeEach
    void runTasksAtOnce() {
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(this.executor).execute(any());
    }

    private void send(ScriptEventAction action, String script) {
        JSONObject frame = new JSONObject().put("socket_event", "madeUpId").put("script", script)
                .put("args", new JSONObject().put("arguments", "").put("args", List.of("a", "b")));
        action.socketEvent(new PanelRequest(this.session, frame, this.user));
    }

    private ScriptEventAction action(PanelScriptEndpoint... endpoints) {
        return new ScriptEventAction(this.eventBus, this.access, this.broadcaster, List.of(endpoints), this.executor);
    }

    /**
     * A request to an endpoint's script name runs the endpoint on the pool and is still posted for the scripts
     */
    @Test
    void runsTheEndpointOfTheScriptName() {
        when(this.access.script(any(), anyString(), any(), anyString())).thenReturn(true);
        this.send(this.action(this.endpoint), "MadeUpEndpoint.java");

        ArgumentCaptor<WebPanelSocketUpdateEvent> handled = ArgumentCaptor.forClass(WebPanelSocketUpdateEvent.class);
        ArgumentCaptor<WebPanelSocketUpdateEvent> posted = ArgumentCaptor.forClass(WebPanelSocketUpdateEvent.class);
        verify(this.executor).execute(any());
        verify(this.endpoint).handle(handled.capture());
        verify(this.eventBus).postAsync(posted.capture());
        assertSame(posted.getValue(), handled.getValue());
        assertEquals("madeUpId", handled.getValue().getId());
        assertEquals(List.of("a", "b"), List.of(handled.getValue().getArgs()));
    }

    /**
     * A request to another script name, or to the endpoint's name in other letter case, runs no endpoint and is posted for the
     * scripts
     *
     * @param script the script name sent
     */
    @ParameterizedTest
    @ValueSource(strings = { "./systems/madeUpSystem.js", "madeupendpoint.JAVA", "MadeUpEndpo\u0130nt.java" })
    void leavesOtherScriptsToTheScripts(String script) {
        when(this.access.script(any(), anyString(), any(), anyString())).thenReturn(true);
        this.send(this.action(this.endpoint), script);

        verify(this.endpoint, never()).handle(any());
        verifyNoInteractions(this.executor);
        verify(this.eventBus).postAsync(any(WebPanelSocketUpdateEvent.class));
    }

    /**
     * A refused request runs nothing and is not posted
     */
    @Test
    void runsNothingWhenRefused() {
        when(this.access.script(any(), anyString(), any(), anyString())).thenReturn(false);
        this.send(this.action(this.endpoint), "MadeUpEndpoint.java");

        verify(this.broadcaster).denied(this.session);
        verify(this.endpoint, never()).handle(any());
        verifyNoInteractions(this.executor, this.eventBus);
    }

    /**
     * Two endpoints with the same script name are refused
     */
    @Test
    void refusesTwoEndpointsForOneName() {
        assertThrows(IllegalStateException.class, () -> this.action(this.endpoint, endpoint("MadeUpEndpoint.java")));
    }
}
