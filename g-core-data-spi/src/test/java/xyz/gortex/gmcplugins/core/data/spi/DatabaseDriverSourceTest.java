// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.spi;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverPropertyInfo;
import java.sql.SQLFeatureNotSupportedException;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.data.SqlDialect;

class DatabaseDriverSourceTest {
    private final ClassLoader loader = getClass().getClassLoader();

    @Test
    void loadsAndCachesDriversByDialect() {
        Map<SqlDialect, String> names = new EnumMap<SqlDialect, String>(SqlDialect.class);
        names.put(SqlDialect.SQLITE, TestDriver.class.getName());
        names.put(SqlDialect.MYSQL, "missing.Driver");
        names.put(SqlDialect.MARIADB, String.class.getName());
        names.put(SqlDialect.POSTGRESQL, NoDefaultConstructor.class.getName());
        DatabaseDriverSource source = DatabaseDriverSource.fromClassNames(loader, names);

        Optional<Driver> first = source.driver(SqlDialect.SQLITE);
        assertTrue(first.get() instanceof TestDriver);
        assertSame(first.get(), source.driver(SqlDialect.SQLITE).get());
        assertFalse(source.driver(SqlDialect.MYSQL).isPresent());
        assertFalse(source.driver(SqlDialect.MARIADB).isPresent());
        assertFalse(source.driver(SqlDialect.POSTGRESQL).isPresent());
    }

    @Test
    void unmappedDialectIsUnavailable() {
        DatabaseDriverSource source = DatabaseDriverSource.fromClassNames(
                loader, new EnumMap<SqlDialect, String>(SqlDialect.class));
        assertFalse(source.driver(SqlDialect.SQLITE).isPresent());
        assertThrows(NullPointerException.class, () -> source.driver(null));
        assertFalse(DatabaseDriverSource.load(loader, null).isPresent());
    }

    public static final class TestDriver implements Driver {
        @Override public Connection connect(String url, Properties info) { return null; }
        @Override public boolean acceptsURL(String url) { return false; }
        @Override public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) {
            return new DriverPropertyInfo[0];
        }
        @Override public int getMajorVersion() { return 1; }
        @Override public int getMinorVersion() { return 0; }
        @Override public boolean jdbcCompliant() { return false; }
        @Override public Logger getParentLogger() throws SQLFeatureNotSupportedException {
            throw new SQLFeatureNotSupportedException();
        }
    }

    public abstract static class NoDefaultConstructor implements Driver {
        protected NoDefaultConstructor(String ignored) {
        }
    }
}
