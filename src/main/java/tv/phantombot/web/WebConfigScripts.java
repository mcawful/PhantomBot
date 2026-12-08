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
package tv.phantombot.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.server.WebServerSettings;

/**
 * Makes the script files that tell the Song Requests player, the playlist page and the alerts and panel pages the port, the channel and
 * their token
 * <p>
 * They are made on each request from the current channel and tokens, and the port and scheme the web server started with, so a changed
 * token reaches the pages without a restart. Until the bot has its Twitch login they are not served. The files earlier versions wrote under {@code ./web} are deleted once
 *
 * @author mcawful
 */
@Component
public final class WebConfigScripts {

    /**
     * The scripts
     */
    public enum Script {
        /**
         * {@code web/ytplayer/js/playerConfig.js}, with the Song Requests player's token; only served behind the panel sign-in
         */
        PLAYER("ytplayer/js/playerConfig.js"),
        /**
         * {@code web/playlist/js/playerConfig.js}, with the playlist page's read-only token
         */
        PLAYLIST("playlist/js/playerConfig.js"),
        /**
         * {@code web/common/js/wsConfig.js}, with the read-only token of the alerts and panel pages
         */
        PANEL("common/js/wsConfig.js");

        /**
         * The file under {@code ./web} that earlier versions wrote
         */
        private final Path file;
        /**
         * The file's absolute path in lower case, which {@link WebConfigScripts#find(Path)} compares
         */
        private final String key;

        Script(String path) {
            this.file = Paths.get(".", "web", path);
            this.key = this.file.toAbsolutePath().normalize().toString().toLowerCase(Locale.ROOT);
        }
    }

    private final BotIdentity botIdentity;
    private final WebSettings webSettings;
    private final ObjectProvider<CredentialsService> credentialsProvider;
    /**
     * Whether the scripts are served
     */
    private volatile boolean started = false;

    /**
     * Constructor
     *
     * @param botIdentity the {@link BotIdentity}, which knows the channel
     * @param webSettings the web server's settings, which hold the port and whether HTTPS is used
     * @param credentialsProvider provides the {@link CredentialsService}, which holds the tokens
     */
    WebConfigScripts(BotIdentity botIdentity, WebSettings webSettings, ObjectProvider<CredentialsService> credentialsProvider) {
        this.botIdentity = botIdentity;
        this.webSettings = webSettings;
        this.credentialsProvider = credentialsProvider;
    }

    /**
     * Deletes the script files earlier versions wrote under {@code ./web}
     */
    @PostConstruct
    void deleteOldFiles() {
        for (Script script : Script.values()) {
            Path p = script.file;
            try {
                if (Files.deleteIfExists(p)) {
                    tv.phantombot.console.debug.println("Deleted " + p.toString() + ", now served from memory");
                }
            } catch (IOException ex) {
                tv.phantombot.console.err.printStackTrace(ex);
            }
        }
    }

    /**
     * Starts serving the scripts, once the bot has its Twitch login and knows its channel
     */
    public void start() {
        tv.phantombot.console.debug.println("Serve the generated web configs");
        this.started = true;
    }

    /**
     * Checks whether the scripts are served
     *
     * @return {@code true} once {@link #start()} was called
     */
    public boolean isStarted() {
        return this.started;
    }

    /**
     * Finds the script a file names, comparing the paths without regard to letter case, since on Windows and macOS another spelling
     * named the written file too
     *
     * @param p The file, under the bot's folder
     * @return The script; {@code null} if the file is not one of them
     */
    public Script find(Path p) {
        String abs = p.toAbsolutePath().normalize().toString().toLowerCase(Locale.ROOT);

        for (Script script : Script.values()) {
            if (abs.equals(script.key)) {
                return script;
            }
        }

        return null;
    }

    /**
     * Makes the text of a script from the current tokens, and the port and scheme the web server started with
     *
     * @param script The script
     * @return The text, with CRLF line ends as the written files had
     */
    public String text(Script script) {
        CredentialsService.Snapshot tokens = this.credentialsProvider.getObject().current();
        WebServerSettings settings = this.webSettings.startup();
        int port = settings.port();
        String channel = this.botIdentity.getChannelName();
        String http = settings.useHttps() ? "https://" : "http://";

        return switch (script) {
            case PLAYER -> player("// ", port, channel, tokens.ytAuth(), http);
            case PLAYLIST -> player("//", port, channel, tokens.ytAuthRo(), http);
            case PANEL -> "// Configuration for Control Panel\r\n"
                    + "// Automatically Generated by PhantomBot at Startup\r\n"
                    + "// Do NOT Modify! Overwritten when PhantomBot is restarted!\r\n"
                    + "var panelSettings = {\r\n"
                    + "    panelPort   : " + port + ",\r\n"
                    + "    channelName : \"" + channel + "\",\r\n"
                    + "    auth        : \"" + tokens.webAuthRo() + "\",\r\n"
                    + "    http        : \"" + http + "\"\r\n"
                    + "};\r\n\r\n"
                    + "function getPanelPort() { return panelSettings.panelPort; }\r\n"
                    + "function getChannelName() { return panelSettings.channelName; }\r\n"
                    + "function getAuth() { return panelSettings.auth; }\r\n"
                    + "function getProtocol() { return panelSettings.http; }\r\n";
        };
    }

    /**
     * Makes the text of a player script
     *
     * @param comment The start of the comment lines, which differ between the two scripts
     * @param port The port
     * @param channel The channel
     * @param auth The token
     * @param http The scheme, with {@code ://}
     * @return The text
     */
    private static String player(String comment, int port, String channel, String auth, String http) {
        return comment + "Configuration for YTPlayer\r\n"
                + comment + "Automatically Generated by PhantomBot at Startup\r\n"
                + comment + "Do NOT Modify! Overwritten when PhantomBot is restarted!\r\n"
                + "var playerPort = " + port + ";\r\n"
                + "var channelName = \"" + channel + "\";\r\n"
                + "var auth=\"" + auth + "\";\r\n"
                + "var http=\"" + http + "\";\r\n"
                + "function getPlayerPort() { return playerPort; }\r\n"
                + "function getChannelName() { return channelName; }\r\n"
                + "function getAuth() { return auth; }\r\n"
                + "function getProtocol() { return http; }\r\n";
    }
}
