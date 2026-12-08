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
package tv.phantombot.console.commands;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.web.panel.user.ConfigLogins;
import tv.phantombot.web.panel.user.PanelPermission;
import tv.phantombot.web.panel.user.PanelPermissionService;
import tv.phantombot.web.panel.user.PanelResult;
import tv.phantombot.web.panel.user.PanelUser;
import tv.phantombot.web.panel.user.PanelUserRepository;
import tv.phantombot.web.panel.user.PanelUserService;
import tv.phantombot.web.passkeys.PasskeyService;

/**
 * The paneluser console command
 *
 * @author mcawful
 */
@Component
final class PanelUserConsoleCommands implements ConsoleCommand {

    /**
     * The commands this bean runs
     */
    static final List<String> NAMES = List.of("paneluser");

    private final CaselessProperties caselessProperties;
    private final PanelUserService panelUserService;
    private final PanelUserRepository panelUserRepository;
    private final PanelPermissionService panelPermissionService;
    private final PasskeyService passkeyService;

    /**
     * Constructor
     *
     * @param caselessProperties the {@link CaselessProperties}
     * @param panelUserService changes the panel users
     * @param panelUserRepository finds the panel users
     * @param panelPermissionService gives full access
     * @param passkeyService makes the setup links
     */
    PanelUserConsoleCommands(CaselessProperties caselessProperties, PanelUserService panelUserService, PanelUserRepository panelUserRepository,
            PanelPermissionService panelPermissionService, PasskeyService passkeyService) {
        this.caselessProperties = caselessProperties;
        this.panelUserService = panelUserService;
        this.panelUserRepository = panelUserRepository;
        this.panelPermissionService = panelPermissionService;
        this.passkeyService = passkeyService;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<String> names() {
        return NAMES;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void run(String message, String arguments, String[] argument) {
        if (message.equalsIgnoreCase("paneluser")) {
            if (argument == null || argument.length < 2 || argument[0].isBlank() || argument[1].isBlank()) {
                tv.phantombot.console.out.println("Invalid paneluser command");
                tv.phantombot.console.out.println("Usage: paneluser add/delete/enable/disable/resetpassword/resetpermission/setuplink username");
                return;
            }
            /**
             * @consolecommand paneluser add username - Creates a new panel user, disabled,
             *                 with full access to all panel sections if the user does not
             *                 exist and prints the randomly generated password. Enable it
             *                 with paneluser enable
             */
            if (argument[0].equalsIgnoreCase("add")) {
                PanelResult response = this.panelUserService.create(argument[1], false);
                tv.phantombot.console.out.println("Password for new user " + argument[1] + " is:");
                tv.phantombot.console.out.println(response.getMessage());
                return;
            }
            /**
             * @consolecommand paneluser delete username - Deletes a panel user if the user
             *                 exists
             */
            else if (argument[0].equalsIgnoreCase("delete")) {
                PanelResult response = this.panelUserService.delete(argument[1]);
                tv.phantombot.console.out.println(response.getMessage());
                return;
            }
            /**
             * @consolecommand paneluser enable username - Enables a panel user if the user
             *                 exists
             */
            else if (argument[0].equalsIgnoreCase("enable")) {
                PanelResult response = this.panelUserService.edit(argument[1], null,
                        (Map<String, PanelPermission>) null, true);
                tv.phantombot.console.out.println(response.getMessage());
                return;
            }
            /**
             * @consolecommand paneluser disable username - Disables a panel user if the user
             *                 exists
             */
            else if (argument[0].equalsIgnoreCase("disable")) {
                PanelResult response = this.panelUserService.edit(argument[1], null,
                        (Map<String, PanelPermission>) null, false);
                tv.phantombot.console.out.println(response.getMessage());
                return;
            }
            /**
             * @consolecommand paneluser resetpassword username - Resets a panel users
             *                 password and removes their passkeys if the user exists and
             *                 prints the new and randomly generated password
             */
            else if (argument[0].equalsIgnoreCase("resetpassword")) {
                PanelResult response = this.panelUserService.resetPassword(argument[1]);
                tv.phantombot.console.out.println("New password for user " + argument[1] + " is:");
                tv.phantombot.console.out.println(response.getMessage());
                return;
            }
            /**
             * @consolecommand paneluser setuplink username - Prints a one-time link that lets a
             *                 panel user, or the panel login from botlogin.txt, add a passkey
             *                 without signing in. It works once, for 24 hours, and replaces any
             *                 earlier link of the user. Using it removes a temporary password
             *                 the user has not changed yet; for the panel login from botlogin.txt
             *                 it turns panelpasswordless on and removes panelpassword
             */
            else if (argument[0].equalsIgnoreCase("setuplink")) {
                try {
                    String token = this.passkeyService.createSetupLink(argument[1]);
                    tv.phantombot.console.out.println("Passkey setup link for user " + argument[1] + ", which works once within 24 hours:");
                    this.passkeyService.printSetupLink(token);

                    if (argument[1].equalsIgnoreCase(ConfigLogins.panelUser(this.caselessProperties))) {
                        tv.phantombot.console.out.println("Using this link turns panelpasswordless on and removes panelpassword, so the logins from botlogin.txt "
                                + "no longer accept the password");
                    }
                } catch (IllegalArgumentException ex) {
                    tv.phantombot.console.out.println(ex.getMessage());
                }
                return;
            }
            /**
             * @consolecommand paneluser resetpermission username - Gives a panel user full
             *                 access to all panel sections if the user exists
             */
            else if (argument[0].equalsIgnoreCase("resetpermission")) {
                PanelUser user = this.panelUserRepository.findByName(argument[1]);
                PanelResult response = this.panelUserService.edit(argument[1], null,
                        this.panelPermissionService.accessPermissions(true), user == null || user.isEnabled());
                tv.phantombot.console.out.println(response.getMessage());
                return;
            }
            return;
        }
    }
}
