// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.gortex.gmcplugins.core.data.SqlDialect;
import xyz.gortex.gmcplugins.core.data.internal.DataSettings;
import xyz.gortex.gmcplugins.core.data.internal.SecretResolver;

class PaperDatabasesTest {
    @TempDir
    Path directory;

    @Test
    void writesDefaultSettingsOnlyOnce() throws Exception {
        Path configs = directory.resolve("configs");
        assertTrue(PaperDatabases.writeDefaultSettings(configs));
        Path file = configs.resolve("gcore/databases.yml");
        assertEquals(DataSettings.DEFAULT_YAML,
                new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        Files.write(file, "custom".getBytes(StandardCharsets.UTF_8));
        assertFalse(PaperDatabases.writeDefaultSettings(configs));
        assertEquals("custom", new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
    }

    @Test
    void resolvesSecretFilesInsideTheDirectoryOnly() throws Exception {
        Path secrets = Files.createDirectories(directory.resolve("secrets"));
        Files.write(secrets.resolve("db-shared"), "p4ss\r\n".getBytes(StandardCharsets.UTF_8));
        Files.write(secrets.resolve("huge"), new byte[PaperDatabases.MAX_SECRET_BYTES + 1]);
        Files.createDirectories(secrets.resolve("folder"));
        SecretResolver resolver = PaperDatabases.secrets(secrets);

        assertEquals("p4ss", new String(resolver.resolve("${SECRET:db-shared}").value().get().reveal()));
        assertEquals("CONFIG_SECRET_MISSING",
                resolver.resolve("${SECRET:absent}").problem().get().code());
        assertFalse(resolver.resolve("${SECRET:huge}").isSuccess());
        assertFalse(resolver.resolve("${SECRET:folder}").isSuccess());
        assertEquals("CONFIG_SECRET_FORMAT", resolver.resolve("plain").problem().get().code());
        assertFalse(new PaperDatabases.DirectorySecretSource(secrets).find("../outside").isPresent());
    }

    @Test
    void driverSourceUsesServerAndBundledClassNames() {
        assertEquals("org.sqlite.JDBC", PaperDatabases.driverClasses().get(SqlDialect.SQLITE));
        assertEquals(4, PaperDatabases.driverClasses().size());
        // Test classpath has the bundled drivers but not the server's SQLite/MySQL drivers.
        assertTrue(PaperDatabases.drivers(getClass().getClassLoader())
                .driver(SqlDialect.POSTGRESQL).isPresent());
        assertTrue(PaperDatabases.drivers(getClass().getClassLoader())
                .driver(SqlDialect.MARIADB).isPresent());
        assertFalse(PaperDatabases.drivers(getClass().getClassLoader())
                .driver(SqlDialect.MYSQL).isPresent());
    }
}
