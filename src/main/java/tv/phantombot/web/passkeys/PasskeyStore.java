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
package tv.phantombot.web.passkeys;

import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

import tv.phantombot.datastore2.Datastore2;
import tv.phantombot.web.passkeys.PanelPasskeySetupTable.SetupLinkRecord;
import tv.phantombot.web.passkeys.PanelPasskeyTable.PasskeyRecord;
import tv.phantombot.web.panel.user.PanelCredentialHooks;

/**
 * Stores the passkeys and setup links of {@link tv.phantombot.web.panel.user.PanelUser panel users}, and removes or
 * moves them, with their sessions, when a panel user changes.
 *
 * <p>Every change to passkeys and setup links that must be one step runs under {@link #locked(Supplier)}, so a link
 * adds only one passkey, a user who signs in with passkeys only keeps their last one, and a reset, delete or rename
 * leaves no passkey of a link behind. It is also one database transaction, so a failure part way changes nothing in the
 * database; sessions it ended in memory stay ended.</p>
 *
 * @author mcawful
 */
@Repository
public final class PasskeyStore implements PanelCredentialHooks {

    /**
     * A setup link as stored
     *
     * @param username the name of the user the link was made for
     * @param expires when the link stops working, in milliseconds since the epoch
     */
    public record SetupLink(String username, long expires) {
    }

    private final ReentrantLock lock = new ReentrantLock();
    private final Datastore2 datastore2;
    private final PanelSessionStore sessions;
    private final TransactionTemplate transaction;

    /**
     * Constructor
     *
     * @param datastore2 the database
     * @param sessions the passkey sessions, ended with the passkeys they were started with
     */
    public PasskeyStore(Datastore2 datastore2, PanelSessionStore sessions) {
        this.datastore2 = datastore2;
        this.sessions = sessions;
        this.transaction = new TransactionTemplate(datastore2.transactionManager());
    }

    /**
     * @return the jOOQ context of the database
     */
    private DSLContext dsl() {
        return this.datastore2.dslContext();
    }

    /**
     * Runs an action as one step with every other change to passkeys and setup links, in one database transaction
     *
     * @param <T> the type of the result
     * @param action the action
     * @return the result of the action
     */
    public <T> T locked(Supplier<T> action) {
        // The lock comes first, so a change that waits for it holds no connection or database lock meanwhile
        this.lock.lock();
        try {
            return this.transaction.execute(status -> action.get());
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * Runs an action as one step with every other change to passkeys and setup links, in one database transaction
     *
     * @param action the action
     */
    public void locked(Runnable action) {
        this.locked(() -> {
            action.run();
            return null;
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public <T> T inOneStep(Supplier<T> change) {
        return this.locked(change);
    }

    /**
     * Finds a passkey
     *
     * @param idHash the primary key of the passkey
     * @return the passkey; {@code null} if there is none
     */
    public PasskeyRecord find(String idHash) {
        return this.dsl().fetchOne(PanelPasskeyTable.instance(), PanelPasskeyTable.instance().IDHASH.eq(idHash));
    }

    /**
     * Lists the passkeys of a panel user
     *
     * @param username the user's name
     * @return the passkeys
     */
    public List<PasskeyRecord> list(String username) {
        return this.dsl().fetch(PanelPasskeyTable.instance(), PanelPasskeyTable.instance().USERNAME.equalIgnoreCase(username));
    }

    /**
     * Counts the passkeys of a panel user
     *
     * @param username the user's name
     * @return the number of passkeys
     */
    public int count(String username) {
        return this.dsl().fetchCount(PanelPasskeyTable.instance(), PanelPasskeyTable.instance().USERNAME.equalIgnoreCase(username));
    }

    /**
     * Checks if a panel user has a passkey
     *
     * @param username the user's name
     * @return {@code true} if the user has at least one passkey
     */
    public boolean hasAny(String username) {
        return this.dsl().fetchExists(PanelPasskeyTable.instance(), PanelPasskeyTable.instance().USERNAME.equalIgnoreCase(username));
    }

    /**
     * Checks if a passkey is stored
     *
     * @param idHash the primary key of the passkey
     * @return {@code true} if it is stored
     */
    public boolean exists(String idHash) {
        return this.dsl().fetchExists(PanelPasskeyTable.instance(), PanelPasskeyTable.instance().IDHASH.eq(idHash));
    }

    /**
     * Stores a new passkey
     *
     * @param idHash the primary key of the passkey
     * @param credentialId the credential ID, base64url encoded
     * @param username the name of the user who gets the passkey
     * @param publicKey the public key, base64url encoded
     * @param origin the origin the passkey was registered on
     * @param signCount the signature counter
     * @param name the name of the passkey
     */
    public void add(String idHash, String credentialId, String username, String publicKey, String origin, long signCount, String name) {
        PasskeyRecord passkey = new PasskeyRecord();
        passkey.values(idHash, credentialId, username, publicKey, origin, signCount, name, System.currentTimeMillis());
        passkey.insert();
    }

    /**
     * Saves the new signature counter of a passkey after a sign-in, if nothing changed the passkey since it was read:
     * a second sign-in with the same counter, as a cloned authenticator would make, or a removal or move of the
     * passkey with its user. Must run under {@link #locked(Supplier)}
     *
     * @param passkey the passkey as it was read before the sign-in
     * @param signCount the new signature counter
     * @return {@code true} if the passkey was unchanged and the counter is saved
     */
    public boolean updateSignCount(PasskeyRecord passkey, long signCount) {
        Condition unchanged = PanelPasskeyTable.instance().IDHASH.eq(passkey.idHash())
                .and(PanelPasskeyTable.instance().USERNAME.eq(passkey.username()))
                .and(PanelPasskeyTable.instance().SIGNCOUNT.eq(passkey.signCount()));
        // Some databases count only the rows an update changes, so a counter that stays the same is only looked up
        return signCount == passkey.signCount() ? this.dsl().fetchExists(PanelPasskeyTable.instance(), unchanged)
                : this.dsl().update(PanelPasskeyTable.instance()).set(PanelPasskeyTable.instance().SIGNCOUNT, signCount)
                        .where(unchanged).execute() > 0;
    }

    /**
     * Removes one passkey of a panel user and ends the sessions started with it
     *
     * @param username the user's name
     * @param idHash the primary key of the passkey
     * @return {@code true} if the user had the passkey
     */
    public boolean delete(String username, String idHash) {
        return this.locked(() -> {
            if (this.dsl().deleteFrom(PanelPasskeyTable.instance()).where(PanelPasskeyTable.instance().IDHASH.eq(idHash))
                    .and(PanelPasskeyTable.instance().USERNAME.equalIgnoreCase(username)).execute() == 0) {
                return false;
            }

            this.sessions.endPasskey(idHash);
            return true;
        });
    }

    /**
     * Makes a setup link for a panel user, replacing any earlier link of the user
     *
     * @param username the user's name
     * @param tokenHash the SHA-256 of the token of the link; the token itself is never stored
     * @param expires when the link stops working, in milliseconds since the epoch
     */
    public void replaceLink(String username, String tokenHash, long expires) {
        this.locked(() -> {
            this.deleteLinks(username);
            SetupLinkRecord link = new SetupLinkRecord();
            link.values(tokenHash, username, expires);
            link.insert();
        });
    }

    /**
     * Finds a setup link
     *
     * @param tokenHash the SHA-256 of the token of the link
     * @return the link; {@code null} if there is none
     */
    public SetupLink findLink(String tokenHash) {
        SetupLinkRecord link = this.dsl().fetchOne(PanelPasskeySetupTable.instance(), PanelPasskeySetupTable.instance().TOKENHASH.eq(tokenHash));
        return link == null ? null : new SetupLink(link.username(), link.expires());
    }

    /**
     * Removes the setup links of a panel user, along with every link that has expired
     *
     * @param username the user's name
     */
    public void deleteLinks(String username) {
        this.dsl().deleteFrom(PanelPasskeySetupTable.instance())
                .where(PanelPasskeySetupTable.instance().USERNAME.equalIgnoreCase(username))
                .or(PanelPasskeySetupTable.instance().EXPIRES.lt(System.currentTimeMillis())).execute();
    }

    /**
     * Removes all passkeys and setup links of a panel user and ends their sessions. Called when the user is deleted,
     * so a later user with the same name does not inherit them, and when their password is reset, so nobody who had
     * access keeps it
     *
     * @param username the user's name
     */
    @Override
    public void removeCredentials(String username) {
        this.locked(() -> {
            this.dsl().deleteFrom(PanelPasskeyTable.instance()).where(PanelPasskeyTable.instance().USERNAME.equalIgnoreCase(username)).execute();
            this.deleteLinks(username);
            this.sessions.endUser(username);
        });
    }

    /**
     * Moves all passkeys of a panel user to a new username and ends their sessions. Called when the user is renamed.
     * Passkeys and setup links that were left under the new name are removed first, so the user does not inherit
     * them, and the user's setup links stop working
     *
     * @param username the user's current name
     * @param newUsername the user's new name
     */
    @Override
    public void moveCredentials(String username, String newUsername) {
        this.locked(() -> {
            this.removeCredentials(newUsername);
            this.dsl().update(PanelPasskeyTable.instance()).set(PanelPasskeyTable.instance().USERNAME, newUsername)
                    .where(PanelPasskeyTable.instance().USERNAME.equalIgnoreCase(username)).execute();
            this.deleteLinks(username);
            this.sessions.endUser(username);
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void endSessions(String username) {
        this.sessions.endUser(username);
    }
}
