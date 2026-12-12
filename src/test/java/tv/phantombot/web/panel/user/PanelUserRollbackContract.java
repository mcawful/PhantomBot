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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import tv.phantombot.web.passkeys.PasskeyStore;

/**
 * Checks that a change to a panel user and their passkeys which fails part way leaves everything as it was, on a real datastore
 * <p>
 * A made-up failure of one statement stands for a lost connection or a full disk
 *
 * @author mcawful
 */
abstract class PanelUserRollbackContract extends PanelUserDatabase {

    /**
     * A delete whose user row can not be removed keeps the user's passkeys and setup links
     */
    @Test
    void failedDeleteKeepsThePasskeys() {
        this.userWithCredentials("alice");
        this.failNext.failNext("delete from\\b.*phantombot2_PanelUser[^A-Za-z]");

        assertTrue(this.service.delete("alice").isError());

        assertNotNull(this.repository.findByName("alice"));
        assertEquals(1, this.store.count("alice"));
        assertNotNull(this.store.findLink("link-alice"));
    }

    /**
     * A reset whose new password can not be saved keeps the old password and the passkeys
     */
    @Test
    void failedResetKeepsThePasskeys() {
        PanelUser before = this.userWithCredentials("bob");
        this.failNext.failNext("update\\b.*phantombot2_PanelUser[^A-Za-z]");

        assertTrue(this.service.resetPassword("bob").isError());

        assertEquals(before.getPassword(), this.repository.findByName("bob").getPassword());
        assertEquals(1, this.store.count("bob"));
    }

    /**
     * A rename whose passkeys can not be moved keeps the old name, with the passkeys under it
     */
    @Test
    void failedRenameKeepsTheName() {
        this.userWithCredentials("carol");
        this.failNext.failNext("update\\b.*phantombot2_PanelPasskey[^A-Za-z]");

        assertTrue(this.service.edit("carol", "dave", null, true).isError());

        assertNotNull(this.repository.findByName("carol"));
        assertNull(this.repository.findByName("dave"));
        assertEquals(1, this.store.count("carol"));
    }

    /**
     * A new setup link that can not be saved leaves the old link working
     */
    @Test
    void failedLinkKeepsTheOldOne() {
        this.userWithCredentials("frank");
        this.failNext.failNext("insert into\\b.*phantombot2_PanelPasskeySetup[^A-Za-z]");

        assertThrows(RuntimeException.class,
                () -> this.store.replaceLink("frank", "second-link", System.currentTimeMillis() + 60000L));

        PasskeyStore.SetupLink link = this.store.findLink("link-frank");
        assertNotNull(link);
        assertEquals("frank", link.username());
    }

    /**
     * What a locked step leaves for after its commit, such as switching the main login to passkeys only, runs once the step is
     * saved and not when it fails
     */
    @Test
    void afterCommitRunsOnlyWhenTheStepIsSaved() {
        AtomicBoolean saved = new AtomicBoolean();
        this.addPasskeyThen("grace", saved);
        assertTrue(saved.get());

        this.failNext.failNext("insert into\\b.*phantombot2_PanelPasskey[^A-Za-z]");
        AtomicBoolean failed = new AtomicBoolean();
        assertThrows(RuntimeException.class, () -> this.addPasskeyThen("heidi", failed));
        assertFalse(failed.get());
        assertEquals(0, this.store.count("heidi"));
    }

    /**
     * Creates a user and adds a passkey in one locked step that sets a flag after its commit
     *
     * @param username the user's name
     * @param ran set once the step is saved
     */
    private void addPasskeyThen(String username, AtomicBoolean ran) {
        this.service.create(username, true);
        this.store.locked(() -> {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    ran.set(true);
                }
            });
            this.store.add("id-" + username, "credential-" + username, username, "public-key", "http://localhost:25000", 0L, "Key");
        });
    }
}
