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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringTokenizer;
import java.util.stream.Stream;

import org.json.JSONStringer;

import tv.phantombot.scheduling.ExecutorService;
import tv.phantombot.web.server.WsSessionRegistry;

import org.springframework.stereotype.Component;
import tv.phantombot.RepoVersion;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.event.webpanel.websocket.WebPanelSocketUpdateEvent;
import tv.phantombot.web.panel.PanelScriptEndpoint;

/**
 * Restarts the bot, if configured appropriately
 *
 * @author gmt2001
 */
@Component
public final class RestartRunner implements PanelScriptEndpoint {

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
     * {@inheritDoc}
     */
    @Override
    public String script() {
        return "RestartRunner";
    }

    /**
     * Answers the panel's restart check, or restarts the bot
     *
     * @param event the request
     */
    @Override
    public void handle(WebPanelSocketUpdateEvent event) {
        if (event.getId().equals("restart-bot-check")) {
            JSONStringer jsonObject = new JSONStringer();
            jsonObject.object().key("query_id").value("restart-bot-result").key("results").object()
                    .key("success").value(this.canRestart()).key("code").value(-3).endObject().endObject();
            this.wsSessions.broadcast("/ws/panel", jsonObject.toString());
        } else if (event.getId().equals("restart-bot")) {
            this.restartBot();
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
            List<String> command = command(System.getProperty("os.name"), this.caselessProperties.getProperty("restartcmd"));
            if (command == null) {
                JSONStringer jsonObject = new JSONStringer();
                jsonObject.object().key("query_id").value("restart-bot-result").key("results").object()
                        .key("success").value(false).key("code").value(-1).endObject().endObject();
                this.wsSessions.broadcast("/ws/panel", jsonObject.toString());
                return;
            }

            ExecutorService.execute(() -> {
                try {
                    Process p = new ProcessBuilder(command).start();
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

    /**
     * Builds the command that runs the restart command through the system's shell
     *
     * On Windows the words are passed to {@code cmd.exe /c} one by one, as before; elsewhere the whole restart command is the
     * single argument of {@code -c}, so a command with several words runs all of them
     *
     * @param osname the {@code os.name} system property
     * @param restartcmd the restart command
     * @return the command and its arguments; {@code null} if the system is not known
     */
    static List<String> command(String osname, String restartcmd) {
        String os = osname.toLowerCase();
        List<String> command = new ArrayList<>();
        if (os.contains("win")) {
            command.add("cmd.exe");
            command.add("/c");
            StringTokenizer words = new StringTokenizer(restartcmd);
            while (words.hasMoreTokens()) {
                command.add(words.nextToken());
            }
        } else if (os.contains("mac") || os.contains("bsd")) {
            command.addAll(List.of("/bin/sh", "-c", restartcmd));
        } else if (os.contains("nix") || os.contains("nux") || os.contains("aix")) {
            command.addAll(List.of("/bin/bash", "-c", restartcmd));
        } else {
            return null;
        }
        return command;
    }
}
