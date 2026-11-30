// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.text;

import net.kyori.adventure.text.Component;
import xyz.gortex.gmcplugins.core.localization.MessageArgument;

/** Explicit trusted Adventure component argument. */
public final class ComponentMessageArgument extends MessageArgument {
    private ComponentMessageArgument(Component component) {
        super(Type.EXTENSION, component);
    }

    public static ComponentMessageArgument of(Component component) {
        return new ComponentMessageArgument(java.util.Objects.requireNonNull(component, "component"));
    }

    public Component component() {
        return (Component) value();
    }
}
