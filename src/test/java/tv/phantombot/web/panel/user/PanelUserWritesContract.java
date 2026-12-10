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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * Checks that deleting, renaming, resetting and creating a panel user change the user and their passkeys and setup links
 * together, on a real datastore
 *
 * @author mcawful
 */
abstract class PanelUserWritesContract extends PanelUserDatabase {

    /**
     * Deleting a user removes them, their passkeys and their setup links
     */
    @Test
    void deleteRemovesTheUserAndTheirCredentials() {
        this.userWithCredentials("alice");

        assertFalse(this.service.delete("alice").isError());

        assertNull(this.repository.findByName("alice"));
        assertEquals(0, this.store.count("alice"));
        assertNull(this.store.findLink("link-alice"));
    }

    /**
     * Resetting the password gives a new one, clears the websocket token and removes the passkeys and setup links
     */
    @Test
    void resetReplacesThePasswordAndRemovesTheCredentials() {
        PanelUser before = this.userWithCredentials("bob");

        assertFalse(this.service.resetPassword("bob").isError());

        PanelUser after = this.repository.findByName("bob");
        assertNotEquals(before.getPassword(), after.getPassword());
        assertNull(after.getToken());
        assertEquals(0, this.store.count("bob"));
        assertNull(this.store.findLink("link-bob"));
    }

    /**
     * Renaming a user moves their passkeys to the new name and ends their setup links
     */
    @Test
    void renameMovesThePasskeys() {
        this.userWithCredentials("carol");

        assertFalse(this.service.edit("carol", "dave", null, true).isError());

        assertNull(this.repository.findByName("carol"));
        assertNotNull(this.repository.findByName("dave"));
        assertEquals(0, this.store.count("carol"));
        assertEquals(1, this.store.count("dave"));
        assertNull(this.store.findLink("link-carol"));
    }

    /**
     * A new user does not take over passkeys left under their name
     */
    @Test
    void createRemovesPasskeysLeftUnderTheName() {
        this.store.add("id-erin", "credential-erin", "erin", "public-key", "http://localhost:25000", 0L, "Key");

        assertFalse(this.service.create("erin", true).isError());

        assertNotNull(this.repository.findByName("erin"));
        assertEquals(0, this.store.count("erin"));
    }

    /**
     * A new setup link replaces the user's earlier one
     */
    @Test
    void aNewLinkReplacesTheOldOne() {
        this.userWithCredentials("frank");

        this.store.replaceLink("frank", "second-link", System.currentTimeMillis() + 60000L);

        assertNull(this.store.findLink("link-frank"));
        assertEquals("frank", this.store.findLink("second-link").username());
    }
}
