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

import java.util.function.Supplier;

/**
 * What else must change with a {@link PanelUser panel user}: their passkeys, setup links and passkey sessions. Called by
 * {@link PanelUserService} in a fixed order, and implemented by the passkey storage, which does not depend on the
 * panel user changes
 *
 * @author mcawful
 */
public interface PanelCredentialHooks {

    /**
     * Removes the passkeys and setup links of a name and ends its sessions: before a user is created, so they do not
     * inherit what was left under the name, and before a user is deleted or has their password reset, so nobody who
     * had access keeps it
     *
     * @param username the user's name
     */
    void removeCredentials(String username);

    /**
     * Runs a change of a user and of their credentials as one step: with no other change to credentials at the same
     * time, and in one database transaction, so a failure part way changes nothing in the database. Sessions it ended in
     * memory stay ended
     *
     * @param <T> the type of the result
     * @param change the change; an exception it throws rolls it back and is thrown on
     * @return the result of the change
     */
    <T> T inOneStep(Supplier<T> change);

    /**
     * Runs a change of a user and of their credentials as one step, as {@link #inOneStep(Supplier)}, for a change with no result
     *
     * @param change the change; an exception it throws rolls it back and is thrown on
     */
    default void inOneStep(Runnable change) {
        this.inOneStep(() -> {
            change.run();
            return null;
        });
    }

    /**
     * Moves the passkeys of a renamed user to the new name and ends their sessions, after the new name is in use
     *
     * @param username the user's old name
     * @param newUsername the user's new name
     */
    void moveCredentials(String username, String newUsername);

    /**
     * Ends the sessions of a user who was disabled
     *
     * @param username the user's name
     */
    void endSessions(String username);
}
