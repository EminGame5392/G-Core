// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.text;

import java.util.List;
import net.kyori.adventure.text.Component;
import xyz.gortex.gmcplugins.core.localization.LocaleContext;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;

/** Adventure output extension for the neutral localization service. */
public interface TextLocalizationService {
    Component render(LocalizedMessage message, LocaleContext localeContext);

    List<Component> renderLines(LocalizedMessage message, LocaleContext localeContext);

    TextTitle renderTitle(LocalizedMessage message, LocaleContext localeContext);

    TextBossBar renderBossBar(LocalizedMessage message, LocaleContext localeContext);
}
