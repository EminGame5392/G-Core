// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.spi;

import java.util.Collections;
import xyz.gortex.gmcplugins.core.gui.GuiScreen;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.localization.MessageArguments;
import xyz.gortex.gmcplugins.core.localization.MessageKey;

final class GuiTestFixtures {
    private GuiTestFixtures() {
    }

    static GuiScreen screen(String id) {
        return GuiScreen.of(
                id,
                9,
                LocalizedMessage.of(
                        MessageKey.of("g-test", "gui." + id), MessageArguments.empty()),
                Collections.emptyMap(),
                null,
                null);
    }
}
