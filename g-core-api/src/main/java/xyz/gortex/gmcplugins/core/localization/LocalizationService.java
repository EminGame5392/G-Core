// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization;

/** Resolves neutral messages and renders plain-text output. */
public interface LocalizationService {
    LocalizedMessage message(MessageKey key, MessageArguments arguments);

    String renderPlain(LocalizedMessage message, LocaleContext localeContext);
}
