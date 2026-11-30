// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.result;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GCoreResultTest {
    @Test
    void failureCarriesSafeProblemWithoutValue() {
        GCoreProblem problem =
                GCoreProblem.of("CONFIG_VALIDATION", "gcore.error.config.validation");

        GCoreResult<String> result = GCoreResult.failure(problem);

        assertFalse(result.isSuccess());
        assertSame(problem, result.problem().get());
        assertFalse(result.value().isPresent());
    }

    @Test
    void successCarriesValueWithoutProblem() {
        GCoreResult<String> result = GCoreResult.success("ready");

        assertTrue(result.isSuccess());
        assertTrue(result.problem().isPresent() == false);
        assertTrue(result.value().isPresent());
    }

    @Test
    void resultRejectsNullSides() {
        assertThrows(NullPointerException.class, () -> GCoreResult.success(null));
        assertThrows(NullPointerException.class, () -> GCoreResult.failure(null));
    }

    @Test
    void problemCopiesContextAndCarriesCorrelationId() {
        Map<String, String> context = new LinkedHashMap<String, String>();
        context.put("field", "port");

        GCoreProblem problem = GCoreProblem.of("CONFIG_VALIDATION", "gcore.error.validation")
                .withContext(context)
                .withCorrelationId("reload-17");
        context.put("field", "changed");

        assertEquals("CONFIG_VALIDATION", problem.code());
        assertEquals("gcore.error.validation", problem.messageKey());
        assertEquals("port", problem.context().get("field"));
        assertEquals("reload-17", problem.correlationId().get());
        assertThrows(
                UnsupportedOperationException.class,
                () -> problem.context().put("extra", "value"));
    }

    @Test
    void problemRejectsBlankIdentifiersAndNullContext() {
        assertThrows(IllegalArgumentException.class, () -> GCoreProblem.of(" ", "key"));
        assertThrows(IllegalArgumentException.class, () -> GCoreProblem.of("CODE", " "));
        assertThrows(
                NullPointerException.class,
                () -> GCoreProblem.of("CODE", "key").withContext(null));
        assertThrows(
                IllegalArgumentException.class,
                () -> GCoreProblem.of("CODE", "key").withCorrelationId(" "));
        assertFalse(
                GCoreProblem.of("CODE", "key")
                        .withContext(Collections.<String, String>emptyMap())
                        .correlationId()
                        .isPresent());
    }
}
