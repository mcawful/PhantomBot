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

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.base64.Base64;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import tv.phantombot.app.BotState;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.twitch.cache.TwitchCache;
import tv.phantombot.twitch.helix.Helix;
import tv.phantombot.util.ReferenceCountedUtil;
import tv.phantombot.util.crypto.Digest;
import tv.phantombot.web.panel.LangFileService;
import tv.phantombot.web.panel.PanelAccess;
import tv.phantombot.web.panel.PanelBroadcaster;
import tv.phantombot.web.server.HTTPWSServer;

/**
 * Answers the panel's {@code remote} requests: {@code panelSettings}, {@code sslSettings}, {@code userLogo}, {@code loadLang},
 * {@code saveLang}, {@code uploadAudioHook}, {@code getLangList}, {@code games} and {@code sha256}
 *
 * @author mcawful
 */
@Component
public class RemoteQueryAction {

    private final BotIdentity botIdentity;
    private final ObjectProvider<TwitchCache> twitchCacheProvider;
    private final ObjectProvider<HTTPWSServer> webServerProvider;
    private final ObjectProvider<Helix> helixProvider;
    private final LangFileService langFiles;
    private final AudioHookUploads audioHookUploads;
    private final PanelAccess access;
    private final PanelBroadcaster broadcaster;

    /**
     * Constructor
     *
     * @param botIdentity the channel and bot names
     * @param twitchCacheProvider the channel's display name
     * @param webServerProvider the web server's SSL mode
     * @param helixProvider the Twitch API, for the game search
     * @param langFiles the custom language files
     * @param audioHookUploads saves the uploaded audio hook files
     * @param access the permission checks
     * @param broadcaster sends the permission notification
     */
    public RemoteQueryAction(BotIdentity botIdentity, ObjectProvider<TwitchCache> twitchCacheProvider, ObjectProvider<HTTPWSServer> webServerProvider,
            ObjectProvider<Helix> helixProvider, LangFileService langFiles, AudioHookUploads audioHookUploads, PanelAccess access,
            PanelBroadcaster broadcaster) {
        this.botIdentity = botIdentity;
        this.twitchCacheProvider = twitchCacheProvider;
        this.webServerProvider = webServerProvider;
        this.helixProvider = helixProvider;
        this.langFiles = langFiles;
        this.audioHookUploads = audioHookUploads;
        this.access = access;
        this.broadcaster = broadcaster;
    }

    /**
     * Checks that the request's user may use a section, and sends the permission notification if not
     *
     * @param request the request
     * @param section the section
     * @param write {@code true} if writing
     * @return {@code true} if allowed
     */
    private boolean allowed(PanelRequest request, String section, boolean write) {
        if (!this.access.section(request.user(), section, write)) {
            this.broadcaster.denied(request.session());
            return false;
        }
        return true;
    }

    /**
     * Runs one {@code remote} request, named by {@code query}. An unknown query is answered with the request's id only
     *
     * @param request the request
     */
    public void remote(PanelRequest request) {
        if (!BotState.isStarted()) {
            return;
        }

        JSONObject jso = request.frame();
        JSONStringer jsonObject = new JSONStringer();
        String uniqueID = request.id("id");
        String query = request.id("query");

        jsonObject.object().key("id").value(uniqueID);
        jsonObject.key("query_id").value(uniqueID);

        if (query.equalsIgnoreCase("panelSettings")) {
            this.panelSettings(jsonObject);
        } else if (query.equalsIgnoreCase("sslSettings")) {
            jsonObject.key("sslEnabled").value(this.webServerProvider.getObject().isSsl());
            jsonObject.key("autoSSL").value(this.webServerProvider.getObject().isAutoSsl());
        } else if (query.equalsIgnoreCase("userLogo")) {
            userLogo(jsonObject);
        } else if (query.equalsIgnoreCase("loadLang")) {
            if (!this.allowed(request, "settings", false)) {
                return;
            }
            jsonObject.key("results").array().object();
            jsonObject.key("langFile").value(this.langFiles.getCustomLang(jso.getJSONObject("params").getString("lang-path")));
            jsonObject.endObject().endArray();
        } else if (query.equalsIgnoreCase("saveLang")) {
            if (!this.allowed(request, "settings", true)) {
                return;
            }
            jsonObject.key("results").array();
            if (this.access.canUseRestricted(request.session())) {
                this.langFiles.updateCustomLang(jso.getJSONObject("params").getString("content"), jso.getJSONObject("params").getString("lang-path"),
                        jsonObject);
            } else {
                error(jsonObject, "403", "Forbidden", "Read-only Connection");
            }
            jsonObject.endArray();
        } else if (query.equalsIgnoreCase("uploadAudioHook")) {
            if (!this.allowed(request, "audio", true)) {
                return;
            }
            jsonObject.key("results").array();
            if (this.access.canUseRestricted(request.session())) {
                this.audioHookUploads.upload(jso.getJSONObject("params"), jsonObject);
            } else {
                error(jsonObject, "403", "Forbidden", "Read-only Connection");
            }
            jsonObject.endArray();
        } else if (query.equalsIgnoreCase("getLangList")) {
            if (!this.allowed(request, "settings", false)) {
                return;
            }
            jsonObject.key("results").array();
            for (String langFile : this.langFiles.getLangFiles()) {
                jsonObject.value(langFile);
            }
            jsonObject.endArray();
        } else if (query.equalsIgnoreCase("games")) {
            this.games(jso.getJSONObject("params"), jsonObject);
        } else if (query.equalsIgnoreCase("sha256")) {
            jsonObject.key("results").array().object();
            jsonObject.key("sha256").value(Digest.sha256(jso.getJSONObject("params").getString("message")));
            jsonObject.endObject().endArray();
        }

        jsonObject.endObject();
        request.send(jsonObject.toString());
    }

    /**
     * Adds the channel, bot and display names, or what is missing from the bot's setup
     *
     * @param jsonObject the reply
     */
    private void panelSettings(JSONStringer jsonObject) {
        String channelName = this.botIdentity.getChannelName();
        String botName = this.botIdentity.getBotName();
        if (channelName.isBlank() && botName.isBlank()) {
            jsonObject.key("error").value("Bot setup not completed, please go back to <a href=\"/setup/\" style=\"color: blue\">Bot Setup</a>, set and save the channel name, then click the link for OAuth setup");
        } else if (channelName.isBlank()) {
            jsonObject.key("error").value("Bot setup not completed, please go back to <a href=\"/setup/\" style=\"color: blue\">Bot Setup</a>, then set and save the channel name");
        } else if (botName.isBlank()) {
            jsonObject.key("error").value("Bot setup not completed, please go back to <a href=\"/oauth/\" style=\"color: blue\">OAuth Setup</a>, then complete OAuth setup");
        } else {
            jsonObject.key("channelName").value(channelName);
            jsonObject.key("botName").value(botName);
            jsonObject.key("displayName").value(this.twitchCacheProvider.getObject().getDisplayName());
        }
    }

    /**
     * Adds the panel logo, {@code ./web/panel/img/logo.jpeg}, in base64
     *
     * @param jsonObject the reply
     */
    private static void userLogo(JSONStringer jsonObject) {
        jsonObject.key("results").array();
        try (InputStream inputStream = Files.newInputStream(Paths.get("./web/panel/img/logo.jpeg"))) {
            ByteBuf buf = Unpooled.copiedBuffer(inputStream.readAllBytes());
            try {
                ByteBuf buf2 = Base64.encode(buf);
                try {
                    jsonObject.object().key("logo").value(buf2.toString(Charset.forName("UTF-8"))).endObject();
                } finally {
                    ReferenceCountedUtil.release(buf2);
                }
            } finally {
                ReferenceCountedUtil.release(buf);
            }
        } catch (IOException ex) {
            error(jsonObject, "500", "Internal Server Error", "IOException: " + ex.getMessage());
            tv.phantombot.console.err.printStackTrace(ex);
        }
        jsonObject.endArray();
    }

    /**
     * Adds the Twitch categories matching a search, in the form the panel's game picker reads
     *
     * @param params the request's {@code params}, with an optional {@code search}
     * @param jsonObject the reply
     */
    private void games(JSONObject params, JSONStringer jsonObject) {
        jsonObject.key("results").object().key("results").array();
        if (params.has("search") && params.getString("search").length() > 0) {
            JSONObject data = this.helixProvider.getObject().searchCategories(params.getString("search"), 20, null);

            if (data.getInt("_http") == 200 && data.has("data")) {
                JSONArray jsa = data.getJSONArray("data");
                for (int i = 0; i < jsa.length(); i++) {
                    String g = jsa.getJSONObject(i).getString("name");
                    jsonObject.object().key("id").value(g).key("text").value(g).endObject();
                }
            } else {
                error(jsonObject, "" + data.getInt("_http"), "API Error", data.toString(0));
            }
        }
        jsonObject.endArray().key("pagination").object().key("more").value(false).endObject().endObject();
    }

    /**
     * Adds an error object to a reply
     *
     * @param jsonObject The reply to add the error to
     * @param status The HTTP-style status code
     * @param title The error title
     * @param detail The error detail
     */
    static void error(JSONStringer jsonObject, String status, String title, String detail) {
        jsonObject.object().key("errors").array().object()
                .key("status").value(status)
                .key("title").value(title)
                .key("detail").value(detail)
                .endObject().endArray().endObject();
    }
}
