// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

final class ServiceKeyTest {
    @Test
    void exposesIdentityParts() {
        ServiceKey<Runnable> key = ServiceKey.of("gcore", "scheduler", Runnable.class);

        assertEquals("gcore", key.namespace());
        assertEquals("scheduler", key.name());
        assertEquals(Runnable.class, key.type());
    }

    @Test
    void identityIncludesNamespaceNameAndType() {
        ServiceKey<Runnable> left = ServiceKey.of("gcore", "scheduler", Runnable.class);
        ServiceKey<Runnable> same = ServiceKey.of("gcore", "scheduler", Runnable.class);
        ServiceKey<AutoCloseable> otherType =
                ServiceKey.of("gcore", "scheduler", AutoCloseable.class);

        assertEquals(left, same);
        assertEquals(left.hashCode(), same.hashCode());
        assertNotEquals(left, otherType);
    }

    @Test
    void hasStableStringRepresentation() {
        ServiceKey<Runnable> key = ServiceKey.of("gcore", "scheduler", Runnable.class);

        assertEquals("gcore:scheduler<java.lang.Runnable>", key.toString());
    }

    @Test
    void rejectsNullIdentityParts() {
        assertThrows(
                NullPointerException.class,
                () -> ServiceKey.of(null, "scheduler", Runnable.class));
        assertThrows(
                NullPointerException.class,
                () -> ServiceKey.of("gcore", null, Runnable.class));
        assertThrows(
                NullPointerException.class,
                () -> ServiceKey.of("gcore", "scheduler", null));
    }

    @Test
    void rejectsEmptyOrWhitespaceIdentityParts() {
        assertThrows(
                IllegalArgumentException.class,
                () -> ServiceKey.of("", "scheduler", Runnable.class));
        assertThrows(
                IllegalArgumentException.class,
                () -> ServiceKey.of("gcore", "", Runnable.class));
        assertThrows(
                IllegalArgumentException.class,
                () -> ServiceKey.of("gcore ", "scheduler", Runnable.class));
        assertThrows(
                IllegalArgumentException.class,
                () -> ServiceKey.of("gcore", "bad name", Runnable.class));
    }

    @Test
    void rejectsIdentifiersOutsideStableFormat() {
        assertThrows(
                IllegalArgumentException.class,
                () -> ServiceKey.of("GCore", "scheduler", Runnable.class));
        assertThrows(
                IllegalArgumentException.class,
                () -> ServiceKey.of("-gcore", "scheduler", Runnable.class));
        assertThrows(
                IllegalArgumentException.class,
                () -> ServiceKey.of("gcore", "scheduler!", Runnable.class));
        assertThrows(
                IllegalArgumentException.class,
                () -> ServiceKey.of("gcore", repeat('a', 65), Runnable.class));
    }

    private static String repeat(char value, int count) {
        StringBuilder result = new StringBuilder(count);
        for (int index = 0; index < count; index++) {
            result.append(value);
        }
        return result.toString();
    }
}
