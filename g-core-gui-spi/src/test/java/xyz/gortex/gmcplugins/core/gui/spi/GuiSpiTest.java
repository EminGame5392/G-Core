// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.gui.GuiClickType;
import xyz.gortex.gmcplugins.core.gui.GuiCloseReason;
import xyz.gortex.gmcplugins.core.gui.GuiScreen;
import xyz.gortex.gmcplugins.core.gui.GuiSubject;

class GuiSpiTest {
    @Test
    void platformDragCopiesSlotsAndAlwaysCancelsNativeTransfer() {
        Set<Integer> slots = new HashSet<Integer>(Arrays.asList(1, 2));
        GuiPlatformDrag drag = GuiPlatformDrag.cancelled(3L, slots);
        slots.clear();

        assertEquals(3L, drag.revision());
        assertEquals(new HashSet<Integer>(Arrays.asList(1, 2)), drag.slots());
        assertTrue(drag.nativeOperationCancelled());
        assertThrows(UnsupportedOperationException.class, () -> drag.slots().add(4));
        assertThrows(IllegalArgumentException.class,
                () -> GuiPlatformDrag.cancelled(0L, new HashSet<Integer>()));
    }

    @Test
    void platformClickCanOnlyRepresentCancelledNativeOperation() {
        GuiPlatformClick click = GuiPlatformClick.cancelled(
                4L, 7, GuiClickType.SHIFT_LEFT);

        assertEquals(4L, click.revision());
        assertEquals(7, click.slot());
        assertEquals(GuiClickType.SHIFT_LEFT, click.type());
        assertTrue(click.nativeOperationCancelled());
        assertThrows(IllegalArgumentException.class,
                () -> GuiPlatformClick.cancelled(-1L, 0, GuiClickType.LEFT));
        assertThrows(IllegalArgumentException.class,
                () -> GuiPlatformClick.cancelled(0L, -1, GuiClickType.LEFT));
    }

    @Test
    void backendResultExposesSessionOnlyForOpenedView() {
        GuiBackendSession session = new GuiBackendSession() {
            @Override public GuiBackendResult render(GuiView view) {
                return GuiBackendResult.applied();
            }
            @Override public GuiBackendResult close() {
                return GuiBackendResult.closed();
            }
        };

        GuiBackendResult opened = GuiBackendResult.opened(session);

        assertEquals(GuiBackendResult.Status.OPENED, opened.status());
        assertEquals(session, opened.session().get());
        assertEquals(GuiBackendResult.Status.APPLIED, GuiBackendResult.applied().status());
        assertEquals(GuiBackendResult.Status.CLOSED, GuiBackendResult.closed().status());
        assertEquals(GuiBackendResult.Status.UNAVAILABLE,
                GuiBackendResult.unavailable().status());
        assertEquals(GuiBackendResult.Status.FAILED, GuiBackendResult.failed().status());
        assertFalse(GuiBackendResult.failed().session().isPresent());
    }

    @Test
    void viewAndCloseEventKeepRevisionContext() {
        GuiSubject subject = GuiSubject.of(UUID.randomUUID(), "gortex");
        GuiScreen screen = GuiTestFixtures.screen("main");
        UUID sessionId = UUID.randomUUID();
        GuiView view = GuiView.of(sessionId, 2L, subject, screen);
        GuiPlatformClose close = GuiPlatformClose.of(2L, GuiCloseReason.PLAYER);

        assertEquals(sessionId, view.sessionId());
        assertEquals(2L, view.revision());
        assertEquals(subject, view.subject());
        assertEquals(screen, view.screen());
        assertEquals(2L, close.revision());
        assertEquals(GuiCloseReason.PLAYER, close.reason());
        assertThrows(IllegalArgumentException.class,
                () -> GuiView.of(sessionId, -1L, subject, screen));
    }
}
