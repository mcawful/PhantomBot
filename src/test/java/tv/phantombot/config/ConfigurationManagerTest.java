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
package tv.phantombot.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Checks how {@link ConfigurationManager} merges the login file and the environment, and which values it fills in or corrects
 * <p>
 * Runs in the build's test folder, where a changed configuration is saved as {@code ./config/botlogin.txt}
 *
 * @author mcawful
 */
class ConfigurationManagerTest {

    /**
     * Where a changed configuration is saved, relative to the working folder
     */
    private static final Path SAVED = Paths.get("config", "botlogin.txt");
    /**
     * Lines that keep a login file from counting as a new setup and from generating anything
     */
    private static final String COMPLETE = "channel=madeupchannel\noauth=oauth:madeupchat1\nbaseport=25000\nusehttps=true\nwebenable=true\n"
            + "musicenable=true\nwebauth=madeUpRwTok1\nwebauthro=madeUpRoTok1\nytauth=madeUpYtTok1\nytauthro=madeUpYtRoTok1\nowner=madeupchannel\n";

    @TempDir
    Path folder;

    @BeforeEach
    void removeSavedFile() throws IOException {
        Files.createDirectories(SAVED.getParent());
        Files.deleteIfExists(SAVED);
    }

    @AfterEach
    void clearSettings() throws IOException {
        CaselessProperties.instance().clear();
        Files.deleteIfExists(SAVED);
    }

    /**
     * Writes a login file and loads it with an environment
     *
     * @param text the lines of the login file
     * @param environment the environment variables
     * @return the loaded properties
     * @throws IOException if the file can not be written
     */
    private CaselessProperties load(String text, Map<String, String> environment) throws IOException {
        Path file = this.folder.resolve("botlogin.txt");
        Files.writeString(file, text, StandardCharsets.UTF_8);
        return ConfigurationManager.getConfiguration(file.toString(), environment);
    }

    /**
     * Keys are read in any letter case, and the values of the file are kept
     */
    @Test
    void readsTheFile() throws IOException {
        CaselessProperties properties = this.load(COMPLETE + "LogTimeZone=Etc/UTC\n", Map.of());
        assertEquals("Etc/UTC", properties.getProperty("logtimezone"));
        assertEquals("madeupchannel", properties.getProperty("Channel"));
    }

    /**
     * A {@code PHANTOMBOT_} variable fills a missing key, in lower case and without the prefix; the prefix alone and other variables are not used
     */
    @Test
    void environmentFillsMissingKeys() throws IOException {
        CaselessProperties properties = this.load(COMPLETE, Map.of("PHANTOMBOT_LOGTIMEZONE", "Etc/UTC", "PHANTOMBOT_", "x", "OTHER_LOGTIMEZONE", "Etc/GMT"));
        assertEquals("Etc/UTC", properties.getProperty("logtimezone"));
        assertNull(properties.getProperty(""));
        assertNull(properties.getProperty("other_logtimezone"));
    }

    /**
     * The file wins over the environment, unless {@code PHANTOMBOT_ENVOVERRIDE} is {@code true} or {@code 1}
     */
    @Test
    void fileWinsUnlessTheEnvironmentOverrides() throws IOException {
        String text = COMPLETE + "logtimezone=Etc/UTC\n";
        assertEquals("Etc/UTC", this.load(text, Map.of("PHANTOMBOT_LOGTIMEZONE", "Etc/GMT")).getProperty("logtimezone"));
        for (String value : List.of("true", "TRUE", "1")) {
            CaselessProperties properties = this.load(text, Map.of("PHANTOMBOT_LOGTIMEZONE", "Etc/GMT", "PHANTOMBOT_ENVOVERRIDE", value));
            assertEquals("Etc/GMT", properties.getProperty("logtimezone"), value);
            assertNull(properties.getProperty("envoverride"), value);
        }
        for (String value : List.of("yes", "false", "0")) {
            assertEquals("Etc/UTC", this.load(text, Map.of("PHANTOMBOT_LOGTIMEZONE", "Etc/GMT", "PHANTOMBOT_ENVOVERRIDE", value))
                    .getProperty("logtimezone"), value);
        }
    }

    /**
     * {@code P_SERVER_UUID} marks the bot as running under Pterodactyl
     */
    @Test
    void pterodactyl() throws IOException {
        assertEquals("1", this.load(COMPLETE, Map.of("P_SERVER_UUID", "x")).getProperty("is_pterodactyl"));
        assertNull(this.load(COMPLETE, Map.of()).getProperty("is_pterodactyl"));
    }

    /**
     * Missing web settings get their defaults, missing tokens are generated, and the result is saved
     */
    @Test
    void generatesDefaults() throws IOException {
        CaselessProperties properties = this.load("channel=madeupchannel\noauth=oauth:madeupchat1\n", Map.of());
        assertEquals("25000", properties.getProperty("baseport"));
        assertEquals("true", properties.getProperty("usehttps"));
        assertEquals("true", properties.getProperty("webenable"));
        assertEquals("true", properties.getProperty("musicenable"));
        List<String> tokens = List.of("webauth", "webauthro", "ytauth", "ytauthro");
        for (String key : tokens) {
            assertFalse(properties.getProperty(key, "").isBlank(), key);
        }
        assertEquals(4, tokens.stream().map(properties::getProperty).distinct().count());
        assertTrue(Files.exists(SAVED));
        assertTrue(Files.readString(SAVED, StandardCharsets.UTF_8).contains("baseport=25000"));
    }

    /**
     * A complete file is not saved again
     */
    @Test
    void unchangedFileIsNotSaved() throws IOException {
        this.load(COMPLETE, Map.of());
        assertFalse(Files.exists(SAVED));
    }

    /**
     * Keys without a value are removed
     */
    @Test
    void removesEmptyValues() throws IOException {
        CaselessProperties properties = this.load(COMPLETE + "logtimezone=\n", Map.of());
        assertNull(properties.getProperty("logtimezone"));
        assertTrue(Files.exists(SAVED));
    }

    /**
     * The chat and API tokens get their {@code oauth:} prefix, the channel loses a {@code #} or a link, and the owner defaults to the channel
     */
    @Test
    void correctsCommonErrors() throws IOException {
        String base = "baseport=25000\nusehttps=true\nwebenable=true\nmusicenable=true\nwebauth=a\nwebauthro=b\nytauth=c\nytauthro=d\n";
        CaselessProperties properties = this.load(base + "oauth=madeupchat1\napioauth=madeupapi1\nchannel=#madeupchannel\n", Map.of());
        assertEquals("oauth:madeupchat1", properties.getProperty("oauth"));
        assertEquals("oauth:madeupapi1", properties.getProperty("apioauth"));
        assertEquals("madeupchannel", properties.getProperty("channel"));
        assertEquals("madeupchannel", properties.getProperty("owner"));

        properties = this.load(base + "oauth=oauth:madeupchat1\nchannel=https://www.twitch.tv/madeupchannel/\nowner=someoneelse\n", Map.of());
        assertEquals("oauth:madeupchat1", properties.getProperty("oauth"));
        assertEquals("madeupchannel", properties.getProperty("channel"));
        assertEquals("someoneelse", properties.getProperty("owner"));
    }

    /**
     * A file with neither a channel nor a chat login is a new setup; the indicator is not kept as a setting, and one saved by an older
     * version is dropped
     */
    @Test
    void newSetup() throws IOException {
        CaselessProperties properties = this.load("baseport=25000\n", Map.of());
        assertTrue(ConfigurationManager.newSetup());
        assertNull(properties.getProperty("newsetup"));

        properties = this.load(COMPLETE + "newSetup=true\n", Map.of());
        assertNull(properties.getProperty("newsetup"));
    }

    /**
     * Non-ASCII values are kept (the login file is read as ISO 8859-1, so the file holds an escape)
     */
    @Test
    void keepsNonAsciiValues() throws IOException {
        CaselessProperties properties = this.load(COMPLETE + "logtimezone=Europe/Z\\u00fcrich\n", Map.of());
        assertNotEquals(-1, properties.getProperty("logtimezone").indexOf('ü'));
    }
}
