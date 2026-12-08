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

import org.springframework.stereotype.Component;

import tv.phantombot.web.panel.user.PanelCredentialHooks;

/**
 * Removes and moves the passkeys, setup links and passkey sessions of changed panel users
 *
 * @author mcawful
 */
@Component
public final class PasskeyCredentialHooks implements PanelCredentialHooks {

    @Override
    public void removeCredentials(String username) {
        PanelPasskeyHandler.deletePasskeys(username);
    }

    @Override
    public void moveCredentials(String username, String newUsername) {
        PanelPasskeyHandler.renamePasskeys(username, newUsername);
    }

    @Override
    public void endSessions(String username) {
        PanelSessionManager.revokeUser(username);
    }
}
