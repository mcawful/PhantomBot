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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import tv.phantombot.web.panel.user.PanelUserHandler.PanelMessage;

/**
 * Checks what {@link PanelUserService} refuses, and the order in which it changes a user and the user's passkeys and sessions: passkeys
 * go before the user row is deleted or reset, and are moved or sessions ended only after a rename or a disable was saved
 *
 * @author mcawful
 */
class PanelUserServiceTest {

    private final PanelUserRepository repository = mock(PanelUserRepository.class);
    private final PanelCredentialHooks hooks = mock(PanelCredentialHooks.class);
    private final PanelUserService service = new PanelUserService(this.repository, mock(PanelPermissionService.class), this.hooks);
    private final PanelUser user = mock(PanelUser.class);

    @BeforeEach
    void setUp() {
        when(this.repository.findByName("alice")).thenReturn(this.user);
        when(this.user.canBeEdited()).thenReturn(true);
        // As the passkey store does, without its lock and transaction
        when(this.hooks.inOneStep(any(Supplier.class))).thenAnswer(invocation -> invocation.<Supplier<?>>getArgument(0).get());
        doCallRealMethod().when(this.hooks).inOneStep(any(Runnable.class));
    }

    /**
     * Each change refuses a user that does not exist, and touches no passkey
     */
    @Test
    void refusesAnUnknownUser() {
        assertEquals(PanelMessage.UserNotFound.result(), this.service.delete("bob"));
        assertEquals(PanelMessage.UserNotFound.result(), this.service.resetPassword("bob"));
        assertEquals(PanelMessage.UserNotFound.result(), this.service.changePassword("bob", "a", "b"));
        assertEquals(PanelMessage.UserNotFound.result(), this.service.edit("bob", "carol", Map.of(), true));
        verifyNoInteractions(this.hooks);
    }

    /**
     * A login from {@code botlogin.txt} can not be changed from the panel
     *
     * @throws Exception never; the user is a mock
     */
    @Test
    void refusesAConfigLogin() throws Exception {
        when(this.user.canBeEdited()).thenReturn(false);

        assertEquals(PanelMessage.UserIsConfig.result(), this.service.delete("alice"));
        assertEquals(PanelMessage.UserIsConfig.result(), this.service.resetPassword("alice"));
        assertEquals(PanelMessage.UserIsConfig.result(), this.service.changePassword("alice", "a", "b"));
        assertEquals(PanelMessage.UserIsConfig.result(), this.service.edit("alice", "carol", Map.of(), true));
        assertEquals(PanelMessage.UserIsConfig.result(), this.service.removePassword(this.user));
        verify(this.user, never()).doupdate();
        verify(this.user, never()).dodelete();
        verifyNoInteractions(this.hooks);
    }

    /**
     * Deleting removes the passkeys first; if that fails, the user stays
     *
     * @throws Exception never; the user is a mock
     */
    @Test
    void deleteRemovesThePasskeysFirst() throws Exception {
        assertEquals(PanelMessage.Success.result("User successfully deleted"), this.service.delete("alice"));
        InOrder order = inOrder(this.hooks, this.user);
        order.verify(this.hooks).removeCredentials("alice");
        order.verify(this.user).dodelete();

        PanelUser other = mock(PanelUser.class);
        when(other.canBeEdited()).thenReturn(true);
        when(this.repository.findByName("dave")).thenReturn(other);
        doThrow(new IllegalStateException("Made-up failure")).when(this.hooks).removeCredentials("dave");
        assertEquals(PanelMessage.SaveError.result(), this.service.delete("dave"));
        verify(other, never()).dodelete();
    }

    /**
     * A password reset removes the passkeys and the websocket token before it saves, and answers with the new password
     *
     * @throws Exception never; the user is a mock
     */
    @Test
    void resetRemovesThePasskeysAndTheToken() throws Exception {
        when(this.user.generateNewPassword()).thenReturn("madeUpNewPassword");

        assertEquals(PanelMessage.Success.result("madeUpNewPassword"), this.service.resetPassword("alice"));
        InOrder order = inOrder(this.hooks, this.user);
        order.verify(this.hooks).removeCredentials("alice");
        order.verify(this.user).setToken(null);
        order.verify(this.user).doupdate();
    }

    /**
     * A rename moves the passkeys only after the new name was saved, and disabling ends the sessions after the save
     *
     * @throws Exception never; the user is a mock
     */
    @Test
    void renameMovesThePasskeysAfterTheSave() throws Exception {
        when(this.repository.exists("carol")).thenReturn(false, true);

        assertEquals(PanelMessage.Success.result("User successfully edited"), this.service.edit("alice", "carol", Map.of(), false));
        InOrder order = inOrder(this.user, this.hooks);
        order.verify(this.user).changeUsername("carol");
        order.verify(this.user).doupdate();
        order.verify(this.hooks).moveCredentials("alice", "carol");
        order.verify(this.hooks).endSessions("alice");
    }

    /**
     * A rename to a name in use, or one whose save fails, leaves the passkeys where they are
     *
     * @throws Exception never; the user is a mock
     */
    @Test
    void failedRenameKeepsThePasskeys() throws Exception {
        when(this.repository.exists("erin")).thenReturn(true);
        assertEquals(PanelMessage.UserAlreadyExists.result(), this.service.edit("alice", "erin", Map.of(), true));
        verify(this.user, never()).doupdate();

        when(this.repository.exists("carol")).thenReturn(false);
        doThrow(new IllegalStateException("Made-up failure")).when(this.user).doupdate();
        assertEquals(PanelMessage.SaveError.result(), this.service.edit("alice", "carol", Map.of(), true));
        verify(this.hooks, never()).moveCredentials(anyString(), anyString());
        verify(this.hooks, never()).removeCredentials(anyString());
    }

    /**
     * A new user does not take over passkeys left under its name, and a name in use is refused
     */
    @Test
    void createRemovesOldPasskeysFirst() {
        try (MockedStatic<PanelUser> panelUser = mockStatic(PanelUser.class)) {
            panelUser.when(() -> PanelUser.create(anyString(), anyMap(), anyBoolean(), anyBoolean(), anyBoolean())).thenAnswer(invocation -> {
                verify(this.hooks).removeCredentials("frank");
                return "madeUpTemporaryPassword";
            });

            assertEquals(PanelMessage.Success.result("madeUpTemporaryPassword"), this.service.create("frank", Map.of(), true, false, false));

            when(this.repository.exists("alice")).thenReturn(true);
            assertEquals(PanelMessage.UserAlreadyExists.result(), this.service.create("alice", Map.of(), true, false, false));
            verify(this.hooks, never()).removeCredentials("alice");
        }
    }

    /**
     * Changing the password needs the current one; a wrong one changes nothing
     *
     * @throws Exception never; the user is a mock
     */
    @Test
    void changePasswordNeedsTheCurrentOne() throws Exception {
        when(this.user.getPassword()).thenReturn("madeUpCurrent");

        assertEquals(PanelMessage.Error.result("Invalid password!"), this.service.changePassword("alice", "madeUpWrong", "madeUpNew"));
        verify(this.user, never()).changePassword(any());

        assertEquals(PanelMessage.Success.result("Password changed successfully"), this.service.changePassword("alice", "madeUpCurrent", "madeUpNew"));
        InOrder order = inOrder(this.user);
        order.verify(this.user).changePassword("madeUpNew");
        order.verify(this.user).doupdate();
    }
}
