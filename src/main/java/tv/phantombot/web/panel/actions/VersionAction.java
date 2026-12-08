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

import org.json.JSONStringer;
import org.springframework.stereotype.Component;

import tv.phantombot.RepoVersion;
import tv.phantombot.app.BotInfo;
import tv.phantombot.app.BotState;

/**
 * Answers the panel's {@code version} request
 *
 * @author mcawful
 */
@Component
public class VersionAction {

    /**
     * Sends the bot, Java and operating system versions
     *
     * @param request the request
     */
    public void version(PanelRequest request) {
        if (!BotState.isStarted()) {
            return;
        }

        JSONStringer jsonObject = new JSONStringer();
        jsonObject.object().key("versionresult").value(request.id("version"));
        jsonObject.key("version").value(BotInfo.info());
        jsonObject.key("version-data").object().key("version").value(RepoVersion.getPhantomBotVersion()).key("commit").value(RepoVersion.getRepoVersion());
        jsonObject.key("build-type").value(RepoVersion.getBuildType()).endObject();
        jsonObject.key("java-version").value(System.getProperty("java.runtime.version"));
        jsonObject.key("os-version").value(System.getProperty("os.name"));
        jsonObject.endObject();
        request.send(jsonObject.toString());
    }
}
