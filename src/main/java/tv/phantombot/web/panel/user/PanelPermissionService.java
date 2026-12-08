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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;

import org.springframework.stereotype.Component;

import tv.phantombot.integrations.social.SocialPlatformRegistry;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.web.panel.manifest.CustomPanelManifestRegistry;

/**
 * Checks what a {@link PanelUser panel user} may read and change on the panel: sections, database tables, scripts and
 * commands
 *
 * @author Sartharon
 * @author mcawful
 */
@Component
public final class PanelPermissionService {

    private final BotIdentity botIdentity;

    /**
     * Constructor
     *
     * @param botIdentity tells whether the Discord section is shown
     */
    public PanelPermissionService(BotIdentity botIdentity) {
        this.botIdentity = botIdentity;
    }

    /**
     * The {@link PanelSections#PANEL_SECTIONS panel sections} that can be shown, which leaves out Discord when the bot
     * has no Discord token
     *
     * @return the section names
     */
    public List<String> sections() {
        List<String> sections = new ArrayList<>();
        for (String section : PanelSections.PANEL_SECTIONS) {
            if (!this.botIdentity.hasDiscordToken() && section.equalsIgnoreCase("discord")) {
                continue;
            }
            sections.add(section);
        }
        return sections;
    }

    /**
     * Gets a permissions map which includes permission to all available
     * {@link PanelSections#PANEL_SECTIONS panel sections}
     *
     * @param full {@code true} for {@link PanelPermission#READ_WRITE}; otherwise
     *             {@link PanelPermission#READ_ONLY}
     * @return the permissions
     */
    public Map<String, PanelPermission> accessPermissions(boolean full) {
        Map<String, PanelPermission> permissions = new HashMap<>();
        for (String section : this.sections()) {
            permissions.put(section, full ? PanelPermission.READ_WRITE : PanelPermission.READ_ONLY);
        }
        return permissions;
    }

    /**
     * Checks if a user is allowed to access a database table
     *
     * @param user          The {@link PanelUser user}
     * @param tableName     The tableName to be checked
     * @param section       The {@link PanelSections#PANEL_SECTIONS panel section} on which this
     *                      request was created
     * @param isWriteAction Indicates if the action is an action requiring
     *                      {@link PanelPermission#READ_WRITE write permissions}
     * @return {@code true} if the user is allowed to access the table under the
     *         conditions; {@code false} otherwise
     */
    public boolean checkDatabaseAccess(PanelUser user, String tableName, String section, boolean isWriteAction) {
        final String lTableName = tableName.toLowerCase();
        if (!isWriteAction && PanelSections.READ_ONLY_TABLES.contains(lTableName)) {
            return true;
        }

        String fromManifestTable = CustomPanelManifestRegistry.panelSectionForTable(lTableName);
        if (fromManifestTable != null) {
            section = fromManifestTable;
            tv.phantombot.console.debug.println("Auto-detected section " + section + " (custom manifest table)");
        } else if (section == null || section.isBlank()) {
            Optional<Entry<String, List<String>>> s = PanelSections.PANEL_SECTION_TABLES.entrySet().stream()
                    .filter(kv -> kv.getValue().contains(lTableName)).findFirst();
            if (s.isPresent()) {
                section = s.get().getKey();
                tv.phantombot.console.debug.println("Auto-detected section " + section);
            }
        }

        boolean res = this.checkSectionAccess(user, section, isWriteAction);
        if (!res) {
            tv.phantombot.console.debug.println("Deny section " + (section == null ? "NULL" : section));
            tv.phantombot.console.err
                    .println("Database access denied on table " + lTableName + " for user " + user.getUsername());
        }
        return res;
    }

    /**
     * Checks if a user is allowed send websocket events to a specific script
     *
     * @param user    The {@link PanelUser user}
     * @param script  The script path being accessed
     * @param args    The arguments sent to the script
     * @param section The {@link PanelSections#PANEL_SECTIONS panel section} on which this request
     *                was created
     * @return {@code true} if the user is allowed access under the
     *         conditions; {@code false} otherwise
     */
    public boolean checkScriptAccess(PanelUser user, String script, String[] args, String section) {
        if (user.getUserType() == PanelUser.Type.CONFIG) {
            return true;
        }
        script = script.toLowerCase();
        if (script.equalsIgnoreCase("donationscache.java") || script.equalsIgnoreCase(SocialPlatformRegistry.PANEL_SCRIPT)) {
            tv.phantombot.console.err
                    .println("Script access denied to script " + script + " for user " + user.getUsername());
            return false;
        }
        if (script.equalsIgnoreCase("restartrunner")) {
            if (user.canRestartBot()) {
                return true;
            }
            tv.phantombot.console.err.println("Script access denied to script " + script + " with args: \""
                    + Arrays.toString(args) + "\" for user " + user.getUsername());
            return false;
        }

        section = PanelSections.convert(section);
        boolean isWriteAction = true;
        if (PanelSections.PANEL_SECTION_SCRIPTS.get("loyalty").contains(script) && args.length > 0 &&
                (args[0].equalsIgnoreCase("redeemable-get-managed")
                        || args[0].equalsIgnoreCase("redeemable-reload-managed"))) {
            isWriteAction = false;
        }
        if (section.equalsIgnoreCase("dashboard")) {
            isWriteAction = false;
        }

        String manifestSection = CustomPanelManifestRegistry.panelSectionForScript(script);
        boolean res;
        if (manifestSection != null) {
            res = this.checkSectionAccess(user, manifestSection, isWriteAction);
        } else {
            res = PanelSections.PANEL_SECTION_SCRIPTS.containsKey(section) && PanelSections.PANEL_SECTION_SCRIPTS.get(section).contains(script)
                    && this.checkSectionAccess(user, section, isWriteAction);
        }
        if (!res) {
            tv.phantombot.console.err.println("Script access denied to script " + script + " with args: \""
                    + Arrays.toString(args) + "\" for user " + user.getUsername());
        }
        return res;
    }

    /**
     * Checks if a user has to access a {@link PanelSections#PANEL_SECTIONS panel section}
     *
     * @param user          The {@link PanelUser user}
     * @param section       The {@link PanelSections#PANEL_SECTIONS panel section} on which this
     *                      request was created
     * @param isWriteAction Indicates if the action is an action requiring
     *                      {@link PanelPermission#READ_WRITE write permissions}
     * @return {@code true} if the user is allowed access under the
     *         conditions; {@code false} otherwise
     */
    public boolean checkSectionAccess(PanelUser user, String section, boolean isWriteAction) {
        if (user.getUserType() == PanelUser.Type.CONFIG) {
            return true;
        }

        if (section == null) {
            section = "";
        }

        section = PanelSections.convert(section);

        if (!isWriteAction && user.getPermission().containsKey(section)
                && (user.getPermission().get(section).equals(PanelPermission.READ_ONLY)
                        || user.getPermission().get(section).equals(PanelPermission.READ_WRITE))) {
            return true;
        }
        if (isWriteAction && user.getPermission().containsKey(section)
                && user.getPermission().get(section).equals(PanelPermission.READ_WRITE)) {
            return true;
        }
        tv.phantombot.console.err
                .println("Section access denied on section " + section + " for user " + user.getUsername());
        return false;
    }

    /**
     * Checks if a user is allowed to send a command to the bots modules
     *
     * @param user    The {@link PanelUser user}
     * @param command The command which has been sent by the user through the panel
     * @param section The {@link PanelSections#PANEL_SECTIONS panel section} on which this request
     *                was created
     * @return {@code true} if the user is allowed access under the
     *         conditions; {@code false} otherwise
     */
    public boolean checkCommandAccess(PanelUser user, String command, String section) {
        if (PanelSections.READ_ONLY_COMMANDS.contains(command.split(" ")[0])) {
            return this.checkSectionAccess(user, section, false);
        }
        return this.checkSectionAccess(user, section, true);
    }
}
