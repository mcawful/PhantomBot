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
package tv.phantombot.integrations;

import org.springframework.stereotype.Component;

import tv.phantombot.config.CaselessProperties;

/**
 * The settings from {@code botlogin.txt} of the services the bot connects to: StreamElements, StreamLabs, TipeeeStream, YouTube and
 * Bluesky
 * <p>
 * Each value is read again at each call
 *
 * @author mcawful
 */
@Component
public final class IntegrationSettings {

    private final CaselessProperties caselessProperties;

    /**
     * Constructor
     *
     * @param caselessProperties the bot's settings
     */
    public IntegrationSettings(CaselessProperties caselessProperties) {
        this.caselessProperties = caselessProperties;
    }

    /**
     * Returns the StreamElements user ID
     *
     * @return the ID; empty if not set
     */
    public String streamElementsId() {
        /**
         * @botproperty streamelementsid - The user id for retrieving donations from StreamElements
         * @botpropertycatsort streamelementsid 10 210 StreamElements
         */
        return this.caselessProperties.getProperty("streamelementsid", "");
    }

    /**
     * Returns the StreamElements JWT token
     *
     * @return the token; empty if not set
     */
    public String streamElementsJwt() {
        /**
         * @botproperty streamelementsjwt - The JWT token for retrieving donations from StreamElements
         * @botpropertycatsort streamelementsjwt 20 210 StreamElements
         */
        return this.caselessProperties.getProperty("streamelementsjwt", "");
    }

    /**
     * Returns the number of donations read from StreamElements at each update
     *
     * @return the number
     */
    public int streamElementsLimit() {
        /**
         * @botproperty streamelementslimit - The maximum number of donations to pull from StreamElements when updating. Default `5`
         * @botpropertycatsort streamelementslimit 30 210 StreamElements
         */
        return this.caselessProperties.getPropertyAsInt("streamelementslimit", 5);
    }

    /**
     * Returns the StreamLabs access token, or the one saved under its old name
     *
     * @return the token; empty if not set
     */
    public String streamLabsKey() {
        /**
         * @botproperty streamlabskey - The access token for retrieving donations from StreamLabs
         * @botpropertycatsort streamlabskey 20 260 StreamLabs
         */
        return this.caselessProperties.getProperty("streamlabskey", this.caselessProperties.getProperty("twitchalertskey", ""));
    }

    /**
     * Returns the number of donations read from StreamLabs at each update, or the one saved under its old name
     *
     * @return the number
     */
    public int streamLabsLimit() {
        /**
         * @botproperty streamlabslimit - The maximum number of donations to pull from StreamLabs when updating. Default `5`
         * @botpropertycatsort streamlabslimit 30 260 StreamLabs
         */
        return this.caselessProperties.getPropertyAsInt("streamlabslimit", this.caselessProperties.getPropertyAsInt("twitchalertslimit", 5));
    }

    /**
     * Returns the TipeeeStream access token
     *
     * @return the token; empty if not set
     */
    public String tipeeeStreamKey() {
        /**
         * @botproperty tipeeestreamkey - The access token for retrieving donations from TipeeeStream
         * @botpropertycatsort tipeeestreamkey 20 220 TipeeeStream
         */
        return this.caselessProperties.getProperty("tipeeestreamkey", "");
    }

    /**
     * Returns the number of donations read from TipeeeStream at each update
     *
     * @return the number
     */
    public int tipeeeStreamLimit() {
        /**
         * @botproperty tipeeestreamlimit - The maximum number of donations to pull from TipeeeStream when updating. Default `5`
         * @botpropertycatsort tipeeestreamlimit 30 220 TipeeeStream
         */
        return this.caselessProperties.getPropertyAsInt("tipeeestreamlimit", 5);
    }

    /**
     * Returns the YouTube API key
     *
     * @return the key; empty if not set
     */
    public String youTubeKey() {
        /**
         * @botproperty youtubekey - The access token for YouTube APIv3
         * @botpropertycatsort youtubekey 10 230 YouTube
         * @botpropertyrestart youtubekey
         */
        return this.caselessProperties.getProperty("youtubekey", "");
    }

    /**
     * Returns the Bluesky handle, as written in the settings
     *
     * @return the handle; empty if not set
     */
    public String blueskyHandle() {
        /**
         * @botproperty bluesky_handle - The handle (or email) of the Bluesky account the bot posts as, such as `name.bsky.social`
         * @botpropertycatsort bluesky_handle 10 240 Bluesky
         */
        return this.caselessProperties.getProperty("bluesky_handle", "");
    }

    /**
     * Returns the Bluesky app password, as written in the settings
     *
     * @return the password; empty if not set
     */
    public String blueskyAppPassword() {
        /**
         * @botproperty bluesky_apppassword - An app password for the Bluesky account, made in Settings > Privacy and security > App passwords. Not the account password
         * @botpropertycatsort bluesky_apppassword 20 240 Bluesky
         */
        return this.caselessProperties.getProperty("bluesky_apppassword", "");
    }

    /**
     * Returns the Bluesky service, as written in the settings
     *
     * @return the address; empty for the default
     */
    public String blueskyService() {
        /**
         * @botproperty bluesky_service - The address of the Bluesky service to sign in to. Only needed for an account on another PDS. Default `https://bsky.social`
         * @botpropertycatsort bluesky_service 30 240 Bluesky
         */
        return this.caselessProperties.getProperty("bluesky_service", "");
    }
}
