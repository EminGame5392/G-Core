// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.spi;

import java.lang.reflect.InvocationTargetException;
import java.sql.Driver;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import xyz.gortex.gmcplugins.core.data.SqlDialect;

/**
 * Platform boundary that tells the data module which JDBC drivers exist and from which class
 * loader they come. Drivers are used directly and never through {@code DriverManager}.
 */
public interface DatabaseDriverSource {
    /**
     * Returns a driver instance for a dialect.
     *
     * @param dialect SQL engine
     * @return driver, or empty when the platform has none
     */
    Optional<Driver> driver(SqlDialect dialect);

    /**
     * Loads drivers by class name from one class loader. A missing class means the dialect
     * is unavailable; the result is cached per dialect.
     *
     * @param loader class loader that sees the drivers
     * @param classNames driver class names by dialect
     * @return driver source
     */
    static DatabaseDriverSource fromClassNames(
            ClassLoader loader, Map<SqlDialect, String> classNames) {
        Objects.requireNonNull(loader, "loader");
        Map<SqlDialect, String> names = Collections.unmodifiableMap(
                new EnumMap<SqlDialect, String>(Objects.requireNonNull(classNames, "classNames")));
        Map<SqlDialect, Optional<Driver>> cache =
                new EnumMap<SqlDialect, Optional<Driver>>(SqlDialect.class);
        return dialect -> {
            Objects.requireNonNull(dialect, "dialect");
            synchronized (cache) {
                Optional<Driver> cached = cache.get(dialect);
                if (cached == null) {
                    cached = load(loader, names.get(dialect));
                    cache.put(dialect, cached);
                }
                return cached;
            }
        };
    }

    /**
     * Loads one driver class.
     *
     * @param loader class loader
     * @param className driver class name, may be {@code null}
     * @return driver, or empty when the class is absent or not a driver
     */
    static Optional<Driver> load(ClassLoader loader, String className) {
        if (className == null) {
            return Optional.empty();
        }
        try {
            Class<?> type = Class.forName(className, true, loader);
            if (!Driver.class.isAssignableFrom(type)) {
                return Optional.empty();
            }
            return Optional.of((Driver) type.getConstructor().newInstance());
        } catch (ClassNotFoundException | LinkageError | NoSuchMethodException
                | InstantiationException | IllegalAccessException
                | InvocationTargetException missing) {
            return Optional.empty();
        }
    }
}
