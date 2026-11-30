// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CollectionSchemaTest {
    @Test
    void collectionSchemasDecodeImmutableValues() {
        ConfigNode sequence = ConfigNodes.sequence(Arrays.asList(
                ConfigNodes.scalar("1"), ConfigNodes.scalar("2")));
        List<Integer> list = Schemas.list(Schemas.integer(0, 10)).decode(sequence).value().get();
        Set<Integer> set = Schemas.set(Schemas.integer(0, 10)).decode(sequence).value().get();
        Map<String, ConfigNode> source = new LinkedHashMap<String, ConfigNode>();
        source.put("min", ConfigNodes.scalar("1"));
        source.put("max", ConfigNodes.scalar("8"));
        Map<String, Integer> map = Schemas.map(Schemas.integer(0, 10))
                .decode(ConfigNodes.mapping(source)).value().get();

        assertEquals(Arrays.asList(1, 2), list);
        assertEquals(2, set.size());
        assertEquals(Integer.valueOf(8), map.get("max"));
        assertThrows(UnsupportedOperationException.class, () -> list.add(3));
        assertThrows(UnsupportedOperationException.class, () -> set.clear());
        assertThrows(UnsupportedOperationException.class, () -> map.clear());
    }

    @Test
    void setRejectsDuplicateDecodedElements() {
        ConfigNode duplicates = ConfigNodes.sequence(Arrays.asList(
                ConfigNodes.scalar("1"), ConfigNodes.scalar("1")));

        assertFalse(Schemas.set(Schemas.integer(0, 10)).decode(duplicates).isSuccess());
    }

    @Test
    void configNodesDefensivelyCopyTheirSources() {
        List<ConfigNode> sequenceSource = new java.util.ArrayList<ConfigNode>();
        sequenceSource.add(ConfigNodes.scalar("ready"));
        ConfigNode sequence = ConfigNodes.sequence(sequenceSource);
        sequenceSource.clear();
        Map<String, ConfigNode> mappingSource = new LinkedHashMap<String, ConfigNode>();
        mappingSource.put("state", ConfigNodes.scalar("ready"));
        ConfigNode mapping = ConfigNodes.mapping(mappingSource);
        mappingSource.clear();

        assertEquals(ConfigNodeType.NULL, ConfigNodes.nullNode().type());
        assertEquals(1, sequence.sequence().size());
        assertEquals("ready", mapping.mapping().get("state").scalar().get());
        assertThrows(UnsupportedOperationException.class, () -> sequence.sequence().clear());
        assertThrows(UnsupportedOperationException.class, () -> mapping.mapping().clear());
    }
}
