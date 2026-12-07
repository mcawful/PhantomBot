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
package tv.phantombot.util.crypto;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Checks {@link Digest#secretEquals(String, String)}
 *
 * @author mcawful
 */
class DigestTest {

    /**
     * Equal secrets match; different ones, a prefix, a different case and {@code null} do not
     */
    @Test
    void comparesSecrets() {
        assertTrue(Digest.secretEquals("madeUpToken", "madeUpToken"));
        assertTrue(Digest.secretEquals("", ""));
        assertTrue(Digest.secretEquals("tökén", "tökén"));
        assertFalse(Digest.secretEquals("madeUpToken", "madeUpTokem"));
        assertFalse(Digest.secretEquals("madeUpToken", "madeUpTok"));
        assertFalse(Digest.secretEquals("madeUpToken", "madeuptoken"));
        assertFalse(Digest.secretEquals("madeUpToken", null));
        assertFalse(Digest.secretEquals(null, "madeUpToken"));
        assertFalse(Digest.secretEquals(null, null));
    }
}
