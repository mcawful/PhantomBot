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
package tv.phantombot.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import tv.phantombot.config.CaselessProperties;

/**
 * Checks that {@link LogFilter} hides the values of secret settings in log lines
 *
 * @author mcawful
 */
class LogFilterTest {

    private static final String[] KEYS = { "oauth", "apioauth", "webauth", "webauthro", "panelpassword", "clientsecret", "youtubekey" };

    @AfterEach
    void removeSettings() {
        for (String key : KEYS) {
            CaselessProperties.instance().remove(key);
        }
    }

    /**
     * Every secret value in a line is replaced, the bare token after {@code oauth:} too
     */
    @Test
    void hidesSecretValues() {
        CaselessProperties.instance().setProperty("oauth", "oauth:madeupbottoken1");
        CaselessProperties.instance().setProperty("ApiOAuth", "madeupapitoken2");
        CaselessProperties.instance().setProperty("webauth", "madeUpRwTok123");
        CaselessProperties.instance().setProperty("panelpassword", "madeUpPass123");
        CaselessProperties.instance().setProperty("clientsecret", "madeupclientsecret");

        assertEquals("login *** then *** and ***", LogFilter.filter("login oauth:madeupbottoken1 then madeupbottoken1 and madeupapitoken2"));
        assertEquals("webauth=*** pass=*** secret=***",
                LogFilter.filter("webauth=madeUpRwTok123 pass=madeUpPass123 secret=madeupclientsecret"));
    }

    /**
     * A value that contains another secret is replaced as a whole
     */
    @Test
    void replacesTheLongestValueFirst() {
        CaselessProperties.instance().setProperty("webauth", "madeUpToken");
        CaselessProperties.instance().setProperty("webauthro", "madeUpTokenRO");

        assertEquals("ro=*** rw=***", LogFilter.filter("ro=madeUpTokenRO rw=madeUpToken"));
    }

    /**
     * Short and empty values are left alone, so common words are not masked
     */
    @Test
    void leavesShortValues() {
        CaselessProperties.instance().setProperty("youtubekey", "abc");
        CaselessProperties.instance().setProperty("webauth", "");

        assertEquals("abc is here", LogFilter.filter("abc is here"));
    }

    /**
     * Other settings and a null line pass through
     */
    @Test
    void leavesOtherText() {
        assertEquals("nothing secret", LogFilter.filter("nothing secret"));
        assertNull(LogFilter.filter(null));
    }
}
