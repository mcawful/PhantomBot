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
package tv.phantombot.net;

import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;

/**
 * The settings from {@code botlogin.txt} for the bot's outgoing HTTP and websocket connections
 * <p>
 * Each value is read again at each call. {@code httpforceipv4} is read once, when the DNS resolver is made
 *
 * @author mcawful
 */
@Component
public final class NetworkSettings {

    private static final int TIMEOUT_TIME = 10;
    private static final int SSL_TIMEOUT_TIME = 10;

    private final CaselessProperties caselessProperties;

    /**
     * Constructor
     *
     * @param caselessProperties the bot's settings
     */
    public NetworkSettings(CaselessProperties caselessProperties) {
        this.caselessProperties = caselessProperties;
    }

    /**
     * Returns the time an HTTP request may take
     *
     * @return the timeout, in seconds
     */
    public int httpClientTimeout() {
        /**
         * @botproperty httpclienttimeout - The timeout, in seconds, for an HTTP request to complete. Default `10`
         * @botpropertycatsort httpclienttimeout 100 700 HTTP/WS
         */
        return this.caselessProperties.getPropertyAsInt("httpclienttimeout", TIMEOUT_TIME);
    }

    /**
     * Returns the time the TLS handshake of an HTTPS request may take
     *
     * @return the timeout, in seconds
     */
    public int httpClientSslTimeout() {
        /**
         * @botproperty httpclientssltimeout - The timeout, in seconds, for the SSL handshake of an HTTPS request to complete. Default `10`
         * @botpropertycatsort httpclientssltimeout 110 700 HTTP/WS
         */
        return this.caselessProperties.getPropertyAsInt("httpclientssltimeout", SSL_TIMEOUT_TIME);
    }

    /**
     * Returns whether only the system's DNS resolver is used
     *
     * @return {@code true} if {@code usedefaultdnsresolver} is on
     */
    public boolean useDefaultDnsResolver() {
        /**
         * @botproperty usedefaultdnsresolver - If `true`, only the default Java/System DNS resolver is used. Default `false`
         * @botpropertycatsort usedefaultdnsresolver 10 700 HTTP/WS
         */
        return this.caselessProperties.getPropertyAsBoolean("usedefaultdnsresolver", false);
    }

    /**
     * Returns whether the DNS resolver prefers IPv4 addresses
     *
     * @return {@code true} if {@code httpforceipv4} is on
     */
    public boolean httpForceIpv4() {
        /**
         * @botproperty httpforceipv4 - Boolean (true/false) to indicate to force HTTP client to IPv4 to be preferred connection over IPv6.  Default false.
         * @botpropertycatsort httpforceipv4 120 700 HTTP/WS
         * @botpropertyrestart httpforceipv4
         */
        return this.caselessProperties.getPropertyAsBoolean("httpforceipv4", false);
    }
}
