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

import java.util.concurrent.TimeUnit;

import org.json.JSONException;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import tv.phantombot.RepoVersion;
import tv.phantombot.datastore.DataStore;
import tv.phantombot.integrations.github.GitHubAPIv3;
import tv.phantombot.net.http.HttpClient;
import tv.phantombot.net.http.URIUtil;
import tv.phantombot.scheduling.ExecutorService;
import tv.phantombot.web.WebSettings;

/**
 * Checks once a day for a newer release, or a newer nightly build on a nightly bot, prints it in the console and records it
 * for the panel
 * <p>
 * The first check runs when the bean is created. Edge and custom builds are not checked
 *
 * @author mcawful
 */
@Component
// Created when first used; without @Lazy, Spring Boot creates a bean with @Scheduled methods at startup
@Lazy
public final class UpdateCheckService {

    private final DataStore dataStore;
    private final WebSettings webSettings;

    /**
     * Constructor
     *
     * @param dataStore the {@link DataStore}, where the new release is noted for the panel
     * @param webSettings the web server's settings, to tell if the panel can show a new release
     */
    UpdateCheckService(DataStore dataStore, WebSettings webSettings) {
        this.dataStore = dataStore;
        this.webSettings = webSettings;
    }

    /**
     * Checks for a newer version, when the bean is created and then every 24 hours
     */
    @Scheduled(fixedRate = 24, timeUnit = TimeUnit.HOURS)
    private void check() {
        if (RepoVersion.isEdgeBuild() || RepoVersion.isCustomBuild()) {
            this.dataStore.del("settings", "newrelease_info");
        } else {
            try {
                if (RepoVersion.isNightlyBuild()) {
                    String latestNightly = HttpClient.get(URIUtil.create("https://raw.githubusercontent.com/PhantomBot/nightly-build/master/last_repo_version")).responseBody().trim();
                    if (latestNightly.equalsIgnoreCase(RepoVersion.getRepoVersion().trim())) {
                        this.dataStore.del("settings", "newrelease_info");
                    } else {
                        ExecutorService.schedule(() -> {
                            tv.phantombot.console.out.println("");
                            tv.phantombot.console.out.println("New PhantomBot Nightly Build Detected: " + latestNightly);
                            tv.phantombot.console.out.println("Download Link: https://github.com/PhantomBot/nightly-build/raw/master/PhantomBot-nightly-bot.zip");
                            tv.phantombot.console.out.println("A reminder will be provided in 24 hours!");
                            tv.phantombot.console.out.println("");
                        }, 6000, TimeUnit.MILLISECONDS);

                        if (this.webSettings.startup().webEnable()) {
                            this.dataStore.set("settings", "newrelease_info", "nightly-" + latestNightly + "|https://github.com/PhantomBot/nightly-build/raw/master/PhantomBot-nightly-bot.zip");
                        }
                    }
                } else {
                    String[] newVersionInfo = GitHubAPIv3.CheckNewRelease();
                    if (newVersionInfo != null) {
                        ExecutorService.schedule(() -> {
                            tv.phantombot.console.out.println("");
                            tv.phantombot.console.out.println("New PhantomBot Release Detected: " + newVersionInfo[0]);
                            tv.phantombot.console.out.println("Release Changelog: https://github.com/PhantomBot/PhantomBot/releases/" + newVersionInfo[0]);
                            tv.phantombot.console.out.println("Download Link: " + newVersionInfo[1]);
                            tv.phantombot.console.out.println("A reminder will be provided in 24 hours!");
                            tv.phantombot.console.out.println("");
                        }, 6000, TimeUnit.MILLISECONDS);

                        if (this.webSettings.startup().webEnable()) {
                            this.dataStore.set("settings", "newrelease_info", newVersionInfo[0] + "|" + newVersionInfo[1]);
                        }
                    } else {
                        this.dataStore.del("settings", "newrelease_info");
                    }
                }
            } catch (JSONException ex) {
                tv.phantombot.console.err.logStackTrace(ex);
            }
        }
    }
}
