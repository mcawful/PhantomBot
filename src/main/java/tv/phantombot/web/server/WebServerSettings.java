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
package tv.phantombot.web.server;

/**
 * The web server settings the bot started with
 * <p>
 * Bot Setup can save other values; they apply after a restart, so anything that names the server's address uses these
 *
 * @param bindIp the address the server listens on; blank for all
 * @param port the port the server listens on
 * @param useHttps whether the server accepts TLS connections
 * @param httpsFileName the certificate file; blank for the automatic self-signed certificate
 * @param httpsKeyFileName the private key file of a PEM certificate; blank if {@code httpsFileName} is a JKS
 * @param httpsPassword the password of the certificate file
 * @param webEnable whether the web server is started
 * @param musicEnable whether the Song Requests player's websocket is started
 *
 * @author mcawful
 */
public record WebServerSettings(String bindIp, int port, boolean useHttps, String httpsFileName, String httpsKeyFileName, String httpsPassword,
        boolean webEnable, boolean musicEnable) {

    /**
     * Returns the settings without the certificate password
     *
     * @return the text
     */
    @Override
    public String toString() {
        return "WebServerSettings[bindIp=" + this.bindIp + ", port=" + this.port + ", useHttps=" + this.useHttps + ", httpsFileName="
                + this.httpsFileName + ", httpsKeyFileName=" + this.httpsKeyFileName + ", webEnable=" + this.webEnable + ", musicEnable="
                + this.musicEnable + "]";
    }
}
