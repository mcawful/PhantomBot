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

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.json.JSONStringer;

import tv.phantombot.scheduling.ExecutorService;
import tv.phantombot.web.server.WsSessionRegistry;

import net.engio.mbassy.listener.Handler;
import org.springframework.stereotype.Component;
import tv.phantombot.RepoVersion;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.event.Listener;
import tv.phantombot.event.webpanel.websocket.WebPanelSocketUpdateEvent;

/**
 * Restarts the bot, if configured appropriately
 *
 * @author gmt2001
 */
@Component
public final class RestartRunner implements Listener {

    private final CaselessProperties caselessProperties;
    private final WsSessionRegistry wsSessions;

    /**
     * Constructor
     *
     * @param caselessProperties the {@link CaselessProperties}
     * @param wsSessions the open WebSocket connections, which the results are sent to
     */
    private RestartRunner(CaselessProperties caselessProperties, WsSessionRegistry wsSessions) {
        this.caselessProperties = caselessProperties;
        this.wsSessions = wsSessions;

    }

    /**
     * Gets an instance
     *
     * @return
     * @deprecated Inject {@link RestartRunner} with Spring instead; this method is kept for scripts and for code outside the application context
     */
    @Deprecated
    public static RestartRunner instance() {
        return PhantomBotApplication.getBean(RestartRunner.class);
    }

    /**
     * Handles WebSocketUpdateEvent
     *
     * @param event
     */
    @Handler
    public void onWebPanelSocketUpdateEvent(WebPanelSocketUpdateEvent event) {
        if (event.getScript().equals("RestartRunner")) {
            if (event.getId().equals("restart-bot-check")) {
                JSONStringer jsonObject = new JSONStringer();
                jsonObject.object().key("query_id").value("restart-bot-result").key("results").object()
                        .key("success").value(this.canRestart()).key("code").value(-3).endObject().endObject();
                this.wsSessions.broadcast("/ws/panel", jsonObject.toString());
            } else if (event.getId().equals("restart-bot")) {
                this.restartBot();
            }
        }
    }

    /**
     * Returns true if a command is present. Does not indicate if OS permissions will allow it to succeed
     *
     * @return
     */
    public boolean canRestart() {
        /**
         * @botproperty restartcmd - A command that can be used to restart the bot, if it is running as a service
         * @botpropertycatsort restartcmd 50 50 Misc
         */
        return this.caselessProperties.containsKey("restartcmd")
                && !this.caselessProperties.getProperty("restartcmd").isBlank() || !RepoVersion.isDocker();
    }

    /**
     * Attempts to restart the bot using the preferred OS Interpreter. The result is broadcast to all panel WebSockets
     *
     * The broadcast of the 0 exit code may not always work depending on timings of the bot shutdown and the method used to initiate the shutdown
     */
    public void restartBot() {
        if (this.caselessProperties.containsKey("restartcmd")
                && !this.caselessProperties.getProperty("restartcmd").isBlank()) {
            String cmd;
            String osname = System.getProperty("os.name").toLowerCase();
            if (osname.contains("win")) {
                cmd = "cmd.exe /c %s";
            } else if (osname.contains("mac") || osname.contains("bsd")) {
                cmd = "/bin/sh -c %s";
            } else if (osname.contains("nix") || osname.contains("nux") || osname.contains("aix")) {
                cmd = "/bin/bash -c %s";
            } else {
                JSONStringer jsonObject = new JSONStringer();
                jsonObject.object().key("query_id").value("restart-bot-result").key("results").object()
                        .key("success").value(false).key("code").value(-1).endObject().endObject();
                this.wsSessions.broadcast("/ws/panel", jsonObject.toString());
                return;
            }

            ExecutorService.execute(() -> {
                try {
                    Process p = Runtime.getRuntime().exec(String.format(cmd, this.caselessProperties.getProperty("restartcmd")));
                    int exitCode = p.waitFor();
                    if (exitCode == 0 || exitCode == 143) {
                        JSONStringer jsonObject = new JSONStringer();
                        jsonObject.object().key("query_id").value("restart-bot-result").key("results").object()
                                .key("success").value(true).key("code").value(0).endObject().endObject();
                        this.wsSessions.broadcast("/ws/panel", jsonObject.toString());
                    } else {
                        JSONStringer jsonObject = new JSONStringer();
                        jsonObject.object().key("query_id").value("restart-bot-result").key("results").object()
                                .key("success").value(false).key("code").value(exitCode).endObject().endObject();
                        this.wsSessions.broadcast("/ws/panel", jsonObject.toString());
                    }
                    try (Stream<String> stdout = p.inputReader().lines()) {
                        List<String> s = stdout.toList();
                        if (!s.isEmpty()) {
                            tv.phantombot.console.out.println("[RestartRunner] STDOUT");
                            s.forEach(l -> tv.phantombot.console.out.println("   " + l));
                        }
                    }
                    try (Stream<String> stderr = p.errorReader().lines()) {
                        List<String> s = stderr.toList();
                        if (!s.isEmpty()) {
                            tv.phantombot.console.err.println("[RestartRunner] STDERR");
                            s.forEach(l -> tv.phantombot.console.err.println("   " + l));
                        }
                    }
                } catch (IOException | InterruptedException ex) {
                    tv.phantombot.console.err.printStackTrace(ex, Map.of("_____report", false));
                    JSONStringer jsonObject = new JSONStringer();
                    jsonObject.object().key("query_id").value("restart-bot-result").key("results").object()
                            .key("success").value(false).key("code").value(-2).endObject().endObject();
                    this.wsSessions.broadcast("/ws/panel", jsonObject.toString());
                }
            });
        } else if (!RepoVersion.isDocker()) {
            System.exit(53);
        }
    }
}
