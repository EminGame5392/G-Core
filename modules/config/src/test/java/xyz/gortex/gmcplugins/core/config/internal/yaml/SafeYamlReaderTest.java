// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal.yaml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import xyz.gortex.gmcplugins.core.config.ConfigNode;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

class SafeYamlReaderTest {
    private final SafeYamlReader reader = new SafeYamlReader();

    @ParameterizedTest
    @MethodSource("hostileYaml")
    void hostileYamlIsRejected(String yaml) {
        GCoreResult<ConfigNode> result =
                reader.read(bytes(yaml), YamlSecurityLimits.defaults());

        assertFalse(result.isSuccess());
        assertEquals("CONFIG_PARSE", result.problem().get().code());
    }

    static Stream<String> hostileYaml() {
        return Stream.of(
                "key: 1\nkey: 2\n",
                "value: !!java.lang.Runtime {}\n",
                "recursive: &a {child: *a}\n",
                "value: !!binary SGVsbG8=\n",
                "---\nfirst: true\n---\nsecond: true\n");
    }

    @Test
    void safeCoreTagsBecomeImmutableTree() {
        GCoreResult<ConfigNode> result = reader.read(bytes(
                "enabled: true\ncount: 12\nworlds:\n  - world\n  - world_nether\n"),
                YamlSecurityLimits.defaults());

        assertTrue(result.isSuccess());
        ConfigNode root = result.value().get();
        assertEquals("true", root.mapping().get("enabled").scalar().get());
        assertEquals("12", root.mapping().get("count").scalar().get());
        assertEquals(2, root.mapping().get("worlds").sequence().size());
    }

    @Test
    void everyConfiguredBoundaryRejectsOneOverLimit() {
        YamlSecurityLimits limits = YamlSecurityLimits.of(32, 3, 1, 5, 8);

        assertFailure(repeat('a', 33), limits);
        assertFailure("a:\n  b:\n    c:\n      d: 1\n", limits);
        assertFailure("a: &x [1]\nb: *x\nc: *x\n", limits);
        assertFailure("a: [1, 2, 3, 4, 5]\n", limits);
        assertFailure("value: 123456789\n", limits);
    }

    @Test
    void exactCustomLimitsAreAccepted() {
        YamlSecurityLimits limits = YamlSecurityLimits.of(32, 3, 1, 5, 8);

        GCoreResult<ConfigNode> result = reader.read(bytes("a: [1, 2]\n"), limits);

        assertTrue(result.isSuccess());
    }

    @Test
    void invalidUtf8IsRejected() {
        byte[] invalid = new byte[] {(byte) 0xC3, (byte) 0x28};

        assertFalse(reader.read(invalid, YamlSecurityLimits.defaults()).isSuccess());
    }

    private void assertFailure(String yaml, YamlSecurityLimits limits) {
        assertFalse(reader.read(bytes(yaml), limits).isSuccess(), yaml);
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static String repeat(char value, int count) {
        char[] result = new char[count];
        Arrays.fill(result, value);
        return new String(result);
    }
}
