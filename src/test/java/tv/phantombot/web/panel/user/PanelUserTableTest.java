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

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.junit.jupiter.api.Test;

import tv.phantombot.datastore2.Datastore2;

/**
 * Checks that the panel users table, which needs the loaded datastore, does not break for the rest of the run when it is used
 * too early
 *
 * @author mcawful
 */
class PanelUserTableTest {

    /**
     * A use before the datastore is loaded fails with a clear message, and the next use tries again rather than failing on a
     * class that could not be initialized
     */
    @Test
    void anEarlyUseFailsClearlyAndCanBeRetried() {
        assumeTrue(Datastore2.current() == null, "A datastore is loaded in this test run");
        for (int i = 0; i < 2; i++) {
            IllegalStateException ex = assertThrows(IllegalStateException.class, PanelUserTable::instance);
            assertTrue(ex.getMessage().contains("before the datastore was loaded"), ex.getMessage());
        }
    }
}
