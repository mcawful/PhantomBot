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

import java.util.List;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import tv.phantombot.datastore2.Datastore2;

/**
 * Finds {@link PanelUser panel users}: the logins from botlogin.txt first, then the users stored in the database
 *
 * @author gmt2001
 * @author mcawful
 */
@Component
public final class PanelUserRepository {

    private final ObjectProvider<Datastore2> datastore2Provider;
    private final ObjectProvider<ConfigLogins> configLoginsProvider;

    /**
     * Constructor
     *
     * @param datastore2Provider the database
     * @param configLoginsProvider the logins from botlogin.txt, built when first used, once the panel password is set
     */
    public PanelUserRepository(ObjectProvider<Datastore2> datastore2Provider, ObjectProvider<ConfigLogins> configLoginsProvider) {
        this.datastore2Provider = datastore2Provider;
        this.configLoginsProvider = configLoginsProvider;
    }

    /**
     * Looks up a panel user by their username, ignoring case
     *
     * @param username the username to lookup
     * @return the {@link PanelUser}; {@code null} if not found
     */
    public PanelUser findByName(String username) {
        PanelUser configUser = this.configLoginsProvider.getObject().find(username);

        if (configUser != null) {
            return configUser;
        }

        return this.datastore2Provider.getObject().dslContext().fetchOne(PanelUserTable.instance(),
                PanelUserTable.instance().USERNAME.equalIgnoreCase(username));
    }

    /**
     * Looks up a panel user by their websocket token
     *
     * @param token the websocket token to lookup
     * @return the {@link PanelUser}; {@code null} if not found
     */
    public PanelUser findByToken(String token) {
        PanelUser configUser = this.configLoginsProvider.getObject().findByToken(token);

        if (configUser != null) {
            return configUser;
        }

        return this.datastore2Provider.getObject().dslContext().fetchOne(PanelUserTable.instance(), PanelUserTable.instance().TOKEN.eq(token));
    }

    /**
     * Gets a list of all users, except for the logins from botlogin.txt
     *
     * @return a list of users
     */
    public List<PanelUser> findAll() {
        return this.datastore2Provider.getObject().dslContext().fetch(PanelUserTable.instance());
    }

    /**
     * Indicates if the user with the specified username exists, ignoring case
     *
     * @param username the username to check
     * @return {@code true} if the username already exists in the database or is a login from botlogin.txt
     */
    public boolean exists(String username) {
        return this.configLoginsProvider.getObject().find(username) != null || this.isStored(username);
    }

    /**
     * Indicates if a user with the specified username is stored in the database
     *
     * @param username the username to check
     * @return {@code true} if the username is stored in the database
     */
    public boolean isStored(String username) {
        return this.datastore2Provider.getObject().dslContext().fetchExists(PanelUserTable.instance(),
                PanelUserTable.instance().USERNAME.equalIgnoreCase(username));
    }
}
