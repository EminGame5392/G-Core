// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.config.ConfigNodes;

class LocalePackCompilerTest {
    @Test
    void acceptsStringTemplatesAndRejectsInvalidRootOrTemplate() {
        LocalePackCompiler compiler = new LocalePackCompiler();

        assertTrue(compiler.compile(
                LocalePackId.of("g-test", "ru_RU"),
                ConfigNodes.mapping(Collections.singletonMap(
                        "ready", ConfigNodes.scalar("<green>Готово</green>"))))
                .isSuccess());
        assertFalse(compiler.compile(
                LocalePackId.of("g-test", "ru_RU"), ConfigNodes.scalar("wrong"))
                .isSuccess());
        assertFalse(compiler.compile(
                LocalePackId.of("g-test", "ru_RU"),
                ConfigNodes.mapping(Collections.singletonMap(
                        "ready", ConfigNodes.scalar("<red>broken"))))
                .isSuccess());
    }
}
