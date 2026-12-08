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
package tv.phantombot.web.panel;

import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.config.CaselessProperties.Transaction;
import tv.phantombot.util.RandomStrings;
import tv.phantombot.web.WebSettings;
import tv.phantombot.web.passkeys.PasskeyService;
import tv.phantombot.web.panel.user.ConfigLogins;

/**
 * Checks the panel login before the web server starts, and again whenever the properties are saved
 *
 * @author mcawful
 */
@Component
public final class PanelLoginBootstrap {

    private final CaselessProperties caselessProperties;
    private final PasskeyService passkeyService;
    private final WebSettings webSettings;

    /**
     * Constructor
     *
     * @param caselessProperties the {@link CaselessProperties}
     * @param passkeyService prints a setup link next to a new panel password
     * @param webSettings the web server's settings, for the address of Bot Setup
     */
    PanelLoginBootstrap(CaselessProperties caselessProperties, PasskeyService passkeyService, WebSettings webSettings) {
        this.caselessProperties = caselessProperties;
        this.passkeyService = passkeyService;
        this.webSettings = webSettings;
    }

    /**
     * Removes colons from the panel username, and creates a panel password, with a setup link, when none is
     * set and {@code panelpasswordless} is off
     */
    public void checkPanelLogin() {
        /**
         * @botproperty paneluser - The username to login to the panel. Default `panel`
         * @botpropertycatsort paneluser 20 40 Panel Login
         */
        /**
         * @botproperty panelpassword - The password to login to the panel. Default is a randomly generated password
         * @botpropertycatsort panelpassword 30 40 Panel Login
         */
        /**
         * @botproperty panelpasswordless - If `true`, the panel login (and its _RO and _YT logins) can only sign in with a passkey and panelpassword is not accepted anywhere. Turned on, and panelpassword removed, when the panel login adds a passkey with a setup link. Only turn it on where passkeys work (HTTPS with a trusted certificate, or http://localhost). While it has no passkey, a one-time setup link is printed in the console at startup. Default `false`
         * @botpropertycatsort panelpasswordless 35 40 Panel Login
         */
        if (this.caselessProperties.getProperty("paneluser", "").contains(":")) {
            tv.phantombot.console.debug.println("Fix colon");
            Transaction t = this.caselessProperties.startTransaction();
            t.setProperty("paneluser", this.caselessProperties.getProperty("paneluser", "").replace(":", ""));
            t.commit();
            tv.phantombot.console.warn.println("");
            tv.phantombot.console.warn.println("Found a colon in panel username...");
            tv.phantombot.console.warn.println("The panel username has been changed to: " + this.caselessProperties.getProperty("paneluser", "panel"));
            tv.phantombot.console.warn.println("");
        }
        if (!ConfigLogins.isPasswordless(this.caselessProperties) && this.caselessProperties.getProperty("panelpassword", "").isBlank()) {
            tv.phantombot.console.debug.println("Generate password");
            String pass = RandomStrings.generate(12);
            Transaction t = this.caselessProperties.startTransaction();
            t.setProperty("panelpassword", pass);
            t.commit();
            tv.phantombot.console.out.println("");
            tv.phantombot.console.out.println("Did not find a panel password...");
            tv.phantombot.console.out.println("The panel username has been set to: " + this.caselessProperties.getProperty("paneluser", "panel"));
            tv.phantombot.console.out.println("The panel password has been set to: " + pass);
            tv.phantombot.console.out.println("You can change this on the setup page of the bots webserver");
            tv.phantombot.console.out.println("The default URL is http://localhost:" + this.webSettings.startup().port() + "/setup/");
            tv.phantombot.console.out.println("");
            this.passkeyService.printStartupSetupLink(true);
        }
    }
}
