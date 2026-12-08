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

import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.web.server.WebServerSettings;

/**
 * The web server's settings from {@code botlogin.txt}
 * <p>
 * The ones that need a restart are read once, into {@link #startup()}; the others are read again at each use, so a value saved on Bot Setup
 * applies at once
 *
 * @author mcawful
 */
@Component
public final class WebSettings {

    private final CaselessProperties caselessProperties;
    private WebServerSettings startup;

    /**
     * Constructor
     *
     * @param caselessProperties the bot's settings
     */
    public WebSettings(CaselessProperties caselessProperties) {
        this.caselessProperties = caselessProperties;
    }

    /**
     * Returns the web server settings the bot started with: the values at the first call, made at startup before the server starts
     *
     * @return the settings
     */
    public synchronized WebServerSettings startup() {
        if (this.startup == null) {
            this.startup = new WebServerSettings(this.bindIp(), this.basePort(), this.useHttps(), this.httpsFileName(), this.httpsKeyFileName(),
                    this.httpsPassword(), this.webEnable(), this.musicEnable());
        }

        return this.startup;
    }

    private String bindIp() {
        /**
         * @botproperty bindip - The IP address the bots webserver runs on. Default all
         * @botpropertycatsort bindip 200 700 HTTP/WS
         * @botpropertyrestart bindip
         */
        return this.caselessProperties.getProperty("bindIP", "");
    }

    private int basePort() {
        /**
         * @botproperty baseport - The port the bots webserver runs on. Default `25000`
         * @botpropertycatsort baseport 20 700 HTTP/WS
         * @botpropertyrestart baseport
         */
        return this.caselessProperties.getPropertyAsInt("baseport", 25000);
    }

    private boolean useHttps() {
        /**
         * @botproperty usehttps - If `true`, the bots webserver uses HTTPS to secure the connection. Default `true`
         * @botpropertycatsort usehttps 30 700 HTTP/WS
         * @botpropertyrestart usehttps
         */
        return this.caselessProperties.getPropertyAsBoolean("usehttps", true);
    }

    private String httpsFileName() {
        /**
         * @botproperty httpsFileName - If httpsKeyFileName is unset/blank, a JKS containing the certificate; else, an X509 Certificate in PEM format
         * @botpropertycatsort httpsFileName 40 700 HTTP/WS
         * @botpropertyrestart httpsFileName
         */
        return this.caselessProperties.getProperty("httpsFileName", "");
    }

    private String httpsKeyFileName() {
        /**
         * @botproperty httpsKeyFileName - The PKCS#8 private key in PEM format for httpsFileName; if unset/blank, httpsFileName is loaded as a JKS
         * @botpropertycatsort httpsKeyFileName 50 700 HTTP/WS
         * @botpropertyrestart httpsKeyFileName
         */
        return this.caselessProperties.getProperty("httpsKeyFileName", "");
    }

    private String httpsPassword() {
        /**
         * @botproperty httpsPassword - The password, if any, to _httpsFileName_
         * @botpropertycatsort httpsPassword 60 700 HTTP/WS
         * @botpropertyrestart httpsPassword
         */
        return this.caselessProperties.getProperty("httpsPassword", "");
    }

    private boolean webEnable() {
        /**
         * @botproperty webenable - If `true`, the bots webserver is started. Default `true`
         * @botpropertycatsort webenable 300 700 HTTP/WS
         * @botpropertyrestart webenable
         */
        return this.caselessProperties.getPropertyAsBoolean("webenable", true);
    }

    private boolean musicEnable() {
        /**
         * @botproperty musicenable - If `true`, enables the websocket handler for the Song Request/YouTube player. Default `true`
         * @botpropertycatsort musicenable 500 50 Misc
         * @botpropertyrestart musicenable
         */
        return this.caselessProperties.getPropertyAsBoolean("musicenable", true);
    }

    /**
     * Returns whether the server reports HTTPS as on while it runs on plain HTTP, behind a proxy that adds HTTPS
     *
     * @return {@code true} to report HTTPS
     */
    public boolean proxyBypassHttps() {
        /**
         * @botproperty proxybypasshttps - If `true`, the HTTP server reports HTTPS as on, even if `usehttps` is `false`, for a bot behind a reverse proxy that adds HTTPS. Default `false`
         * @botpropertycatsort proxybypasshttps 80 700 HTTP/WS
         */
        return this.caselessProperties.getPropertyAsBoolean("proxybypasshttps", false);
    }

    /**
     * Returns whether the panel login opens Bot Setup
     *
     * @return {@code true} if it does; otherwise only the token printed on the console does
     */
    public boolean allowPanelUserToSetup() {
        /**
         * @botproperty allowpanelusertosetup - If `true`, the panel login can access the setup page; else only the random token. Default `true`
         * @botpropertycatsort allowpanelusertosetup 20 10 Admin
         */
        return this.caselessProperties.getPropertyAsBoolean("allowpanelusertosetup", true);
    }

    /**
     * Returns whether frames from the panel and the alerts overlay are written to the debug log
     *
     * @return {@code true} to write them
     */
    public boolean wsDebug() {
        /**
         * @botproperty wsdebug - If `true`, inbound WS frames of the panel and the alerts overlay are sent to the debug log. Default `false`
         * @botpropertycatsort wsdebug 200 900 Debug
         */
        return this.caselessProperties.getPropertyAsBoolean("wsdebug", false);
    }

    /**
     * Returns whether the requests of new connections are logged
     *
     * @return {@code true} to log them
     */
    public boolean httpWsServerDebug() {
        /**
         * @botproperty httpwsserverdebug - If `true`, requests on new connections to the webserver are logged in `./logs/request`. Default `false`
         * @botpropertycatsort httpwsserverdebug 1100 900 Debug
         */
        return this.caselessProperties.getPropertyAsBoolean("httpwsserverdebug", false);
    }
}
