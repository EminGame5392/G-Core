// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.data.SqlDialect;

class JdbcTargetTest {
    private final Path base = Paths.get("server", "plugins", "G-Core");

    @Test
    void sqliteResolvesFileInsideBaseDirectory() {
        JdbcTarget target = JdbcTarget.of(ProfileSettings.defaultSqlite(), new char[0], base);
        assertEquals("jdbc:sqlite:" + base.resolve("data/gcore.db").toAbsolutePath().normalize(),
                target.url());
        assertTrue(target.properties().isEmpty());
        assertEquals("JdbcTarget{<redacted>}", target.toString());
    }

    @Test
    void postgresqlUsesSslModeAndRoundsTimeoutUp() {
        ProfileSettings profile = ProfileSettings.builder(SqlDialect.POSTGRESQL).host("db")
                .database("gworld").username("gcore").connectionTimeout(Duration.ofMillis(1500))
                .ssl(ProfileSettings.SslMode.REQUIRE).build();
        JdbcTarget target = JdbcTarget.of(profile, "secret".toCharArray(), base);
        Properties properties = target.properties();
        assertEquals("jdbc:postgresql://db:5432/gworld", target.url());
        assertEquals("gcore", properties.getProperty("user"));
        assertEquals("secret", properties.getProperty("password"));
        assertEquals("require", properties.getProperty("sslmode"));
        assertEquals("2", properties.getProperty("connectTimeout"));
    }

    @Test
    void mysqlDisablesLocalInfileAndMapsSsl() {
        for (ProfileSettings.SslMode mode : ProfileSettings.SslMode.values()) {
            ProfileSettings profile = ProfileSettings.builder(SqlDialect.MYSQL).username("u")
                    .ssl(mode).build();
            JdbcTarget target = JdbcTarget.of(profile, new char[0], base);
            assertEquals("jdbc:mysql://127.0.0.1:3306/gcore", target.url());
            assertFalse(target.properties().containsKey("password"));
            assertEquals("false", target.properties().getProperty("allowLoadLocalInfile"));
            assertEquals(mode == ProfileSettings.SslMode.DISABLE ? "DISABLED"
                    : mode == ProfileSettings.SslMode.REQUIRE ? "REQUIRED" : "PREFERRED",
                    target.properties().getProperty("sslMode"));
        }
    }

    @Test
    void mariadbTreatsPreferAsEncrypted() {
        ProfileSettings prefer = ProfileSettings.builder(SqlDialect.MARIADB).username("u").build();
        ProfileSettings disable = ProfileSettings.builder(SqlDialect.MARIADB).username("u")
                .ssl(ProfileSettings.SslMode.DISABLE).build();
        assertEquals("jdbc:mariadb://127.0.0.1:3306/gcore",
                JdbcTarget.of(prefer, new char[0], base).url());
        assertEquals("trust", JdbcTarget.of(prefer, new char[0], base).properties().getProperty("sslMode"));
        assertEquals("disable",
                JdbcTarget.of(disable, new char[0], base).properties().getProperty("sslMode"));
        assertEquals("false",
                JdbcTarget.of(disable, new char[0], base).properties().getProperty("allowLocalInfile"));
    }
}
