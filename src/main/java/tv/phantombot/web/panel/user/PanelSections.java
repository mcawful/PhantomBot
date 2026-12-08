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
package tv.phantombot.web.panel.user;

import java.util.List;
import java.util.Map;

/**
 * The panel sections a user can be given permissions to, with the scripts, tables and commands each section uses
 *
 * @author Sartharon
 * @author mcawful
 */
final class PanelSections {

    /**
     * Sections on the panel to which a user can be granted permissions to
     *
     * @implNote All section names MUST be lowercase in this variable
     */
    static final String[] PANEL_SECTIONS = {
            "alerts",
            "audio",
            "commands",
            "consolecommands",
            "dashboard",
            "discord",
            "extra",
            "games",
            "giveaways",
            "history",
            "keywords & emotes",
            "loyalty",
            "moderation",
            "permissions",
            "quotes",
            "ranking",
            "settings",
            "stream overlay",
            "timers",
            "youtube player"
    };

    /**
     * Mappings of alternate section names to standard section names
     *
     * @implNote All section names MUST be lowercase in this variable
     */
    static final Map<String, String> SECTION_ALIASES = Map.of(
            "keywords", "keywords & emotes",
            "overlay", "stream overlay",
            "youtube", "youtube player"
    );

    /**
     * Database tables that are generally called on the panel and are allowed with
     * {@link PanelPermission#READ_ONLY read only permission}
     *
     * @implNote All table names MUST be lowercase in this variable
     */
    static final List<String> READ_ONLY_TABLES = List.of("paneluser", "settings", "groups", "panelsettings",
            "paneldata", "modules", "command");
    /**
     * {@link PANEL_SECTIONS Sections} and their respectively called scripts on the
     * panel
     *
     * @implNote All section and script names MUST be lowercase in this variable
     */
    static final Map<String, List<String>> PANEL_SECTION_SCRIPTS = Map.ofEntries(
            Map.entry("alerts", List.of(
                    "donationscache.java",
                    "./systems/greetingsystem.js",
                    "./handlers/followhandler.js",
                    "./handlers/subscribehandler.js",
                    "./handlers/bitshandler.js",
                    "./handlers/cliphandler.js",
                    "./systems/greetingsystem.js",
                    "./systems/welcomesystem.js",
                    "./handlers/donationhandler.js",
                    "./handlers/raidhandler.js",
                    "./handlers/tipeeestreamhandler.js",
                    "./handlers/streamelementshandler.js")),
            Map.entry("audio", List.of(
                    "./core/commandcooldown.js",
                    "./systems/audiopanelsystem.js")),
            Map.entry("commands", List.of(
                    "./commands/customcommands.js",
                    "./core/commandcooldown.js",
                    "./core/commandregister.js")),
            Map.entry("dashboard", List.of(
                    "./core/panelhandler.js")),
            Map.entry("discord", List.of(
                    "./discord/commands/customcommands.js",
                    "./discord/core/moderation.js",
                    "./core/logging.js",
                    "./discord/commands/customCommands",
                    "./discord/core/commandcooldown.js",
                    "./discord/games/8ball.js",
                    "./discord/games/gambling.js",
                    "./discord/games/kill.js",
                    "./discord/games/random.js",
                    "./discord/games/roll.js",
                    "./discord/games/roulette.js",
                    "./discord/games/slotmachine.js",
                    "./discord/handlers/bitshandler.js",
                    "./discord/handlers/cliphandler.js",
                    "./discord/handlers/followhandler.js",
                    "./discord/handlers/keywordhandler.js",
                    "./discord/handlers/raidhandler.js",
                    "./discord/handlers/streamelementshandler.js",
                    "./discord/handlers/streamhandler.js",
                    "./discord/handlers/streamlabshandler.js",
                    "./discord/handlers/subscribehandler.js",
                    "./discord/handlers/tipeeestreamhandler.js",
                    "./discord/systems/greetingssystem.js")),
            Map.entry("extra", List.of(
                    "./systems/bettingsystem.js",
                    "./systems/commercialsystem.js",
                    "./commands/deathctrcommand.js",
                    "./commands/dualstreamcommand.js",
                    "./commands/highlightcommand.js",
                    "./systems/pollsystem.js",
                    "./systems/queuesystem.js")),
            Map.entry("games", List.of(
                    "./games/adventuresystem.js",
                    "./games/gambling.js",
                    "./games/killcommand.js",
                    "./games/random.js",
                    "./games/roll.js",
                    "./games/roulette.js",
                    "./games/slotmachine.js",
                    "./games/8ball.js")),
            Map.entry("giveaways", List.of(
                    "./systems/auctionsystem.js",
                    "./systems/rafflesystem.js",
                    "./systems/ticketrafflesystem.js")),
            Map.entry("history", List.of()),
            Map.entry("keywords & emotes", List.of(
                    "./handlers/emojihandler.js",
                    "./handlers/emotesbttvhandler.js",
                    "./handlers/emotesffzhandler.js",
                    "./handlers/keywordemoteshandler.js",
                    "./handlers/keywordhandler.js")),
            Map.entry("loyalty", List.of(
                    "./handlers/channelpointshandler.js",
                    "./systems/pointsystem.js")),
            Map.entry("moderation", List.of()),
            Map.entry("permissions", List.of()),
            Map.entry("quotes", List.of("./systems/quotesystem.js")),
            Map.entry("ranking", List.of("./systems/rankssystem.js")),
            Map.entry("settings", List.of(
                    "./systems/ranksystem.js",
                    "./core/corecommands.js",
                    "./discord/core/commandcooldown.js",
                    "./core/commandcooldown.js",
                    "./core/logging.js")),
            Map.entry("stream overlay", List.of()),
            Map.entry("timers", List.of("./systems/noticesystem.js")),
            Map.entry("youtube player", List.of()));
    /**
     * {@link PANEL_SECTIONS Sections} and specified tables that should be
     * explicitly checked against their permissions
     *
     * @implNote All section and table names MUST be lowercase in this variable
     */
    static final Map<String, List<String>> PANEL_SECTION_TABLES = Map.ofEntries(
            Map.entry("alerts", List.of(
                    "greeting",
                    "greetingsettings",
                    "subscribehandler",
                    "bitssettings",
                    "clipssettings",
                    "raidsettings",
                    "welcome",
                    "welcome_disabled_users",
                    "donations",
                    "tipeeestreamhandler",
                    "streamelementshandler",
                    "bluesky",
                    "bluesky_mapping",
                    "bluesky_user_last_repost")),
            Map.entry("audio", List.of(
                    "audiocommands",
                    "audio_hooks")),
            Map.entry("commands", List.of(
                    "externalcommands",
                    "commandrestrictions",
                    "disabledcommands",
                    "hiddencommands",
                    "command",
                    "permcom",
                    "cooldown",
                    "aliases",
                    "pricecom",
                    "paycom",
                    "commandtoken",
                    "apisecrets",
                    "apisecretnames",
                    "apicommandsecrets")),
            Map.entry("dashboard", List.of(
                    "paneldata")),
            Map.entry("discord", List.of(
                    "discordcooldownsettings",
                    "discordcooldown",
                    "discordaliascom",
                    "discordkeywords",
                    "discordpermcom",
                    "discordcommands",
                    "discordpricecom",
                    "discordsettings",
                    "discordpermsobj",
                    "discordchannelcom",
                    "discordgambling",
                    "discordapicommandsecrets")),
            Map.entry("extra", List.of(
                    "queue",
                    "queuesettings",
                    "dualstreamcommand",
                    "bettingpanel",
                    "deaths",
                    "pollvotes",
                    "pollpanel",
                    "bettingsettings",
                    "commercialsettings",
                    "bettingvotes",
                    "highlights")),
            Map.entry("games", List.of(
                    "roulette",
                    "adventuresettings",
                    "slotmachine",
                    "slotmachineemotes",
                    "rollprizes",
                    "gambling",
                    "randomsettings")),
            Map.entry("giveaways", List.of(
                    "rafflelist",
                    "auctionsettings",
                    "trafflestate",
                    "rafflestate",
                    "traffleresults",
                    "trafflesettings",
                    "ticketslist",
                    "auctionresults",
                    "raffleresults",
                    "rafflesettings")),
            Map.entry("history", List.of(
                    "clipit",
                    "followeddate",
                    "outgoing_raids",
                    "incoming_raids")),
            Map.entry("keywords & emotes", List.of(
                    "keywords",
                    "keyword_emotes",
                    "coolkey")),
            Map.entry("loyalty", List.of(
                    "channelpointssettings",
                    "pointsettings",
                    "grouppoints",
                    "grouppointsoffline",
                    "points",
                    "time",
                    "timesettings")),
            Map.entry("moderation", List.of(
                    "blacklist",
                    "whitelist",
                    "chatmoderator")),
            Map.entry("permissions", List.of(
                    "groups",
                    "group")),
            Map.entry("quotes", List.of(
                    "quotes")),
            Map.entry("ranking", List.of(
                    "viewerranks",
                    "ranksmapping")),
            Map.entry("settings", List.of(
                    "modules",
                    "cooldownsettings",
                    "settings")),
            Map.entry("stream overlay", List.of(
                "alertpause",
                "overlay"
            )),
            Map.entry("timers", List.of(
                    "notices")),
            Map.entry("youtube player", List.of()));
    /**
     * Allowed commands with {@link PanelPermission#READ_ONLY read only permission}
     */
    static final List<String> READ_ONLY_COMMANDS = List.of("synconline silent", "reloadaudiopanelhooks");

    private PanelSections() {
    }

    /**
     * Checks for alternate section names and converts them to standard section names
     *
     * @param section The section to check
     * @return The normalized section name, in lower case
     */
    static String convert(String section) {
        if (section == null) {
            return "";
        }

        String lowerSection = section.toLowerCase();
        return SECTION_ALIASES.getOrDefault(lowerSection, lowerSection);
    }
}
