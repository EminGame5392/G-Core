// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command;

import java.util.List;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Parses one command token into a typed value. */
public interface ArgumentType<T> {
    String id();

    GCoreResult<T> parse(String input);

    List<String> examples();
}
