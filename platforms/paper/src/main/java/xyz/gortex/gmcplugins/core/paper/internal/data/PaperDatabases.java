// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import xyz.gortex.gmcplugins.core.config.SecretValue;
import xyz.gortex.gmcplugins.core.config.internal.secret.SecretResolverChain;
import xyz.gortex.gmcplugins.core.config.internal.secret.SecretSource;
import xyz.gortex.gmcplugins.core.data.SqlDialect;
import xyz.gortex.gmcplugins.core.data.internal.DataSettings;
import xyz.gortex.gmcplugins.core.data.internal.SecretResolver;
import xyz.gortex.gmcplugins.core.data.spi.DatabaseDriverSource;

/**
 * Data-layer wiring of the legacy platform. SQLite and MySQL Connector/J come from the
 * Purpur server (its classes win in the plugin class loader); MariaDB and PostgreSQL drivers
 * are bundled and relocated, so the string constants below are rewritten by Shadow.
 */
public final class PaperDatabases {
    static final int MAX_SECRET_BYTES = 4096;

    private PaperDatabases() {
        throw new AssertionError("No instances");
    }

    public static Map<SqlDialect, String> driverClasses() {
        Map<SqlDialect, String> names = new EnumMap<SqlDialect, String>(SqlDialect.class);
        names.put(SqlDialect.SQLITE, "org.sqlite.JDBC");
        names.put(SqlDialect.MYSQL, "com.mysql.cj.jdbc.Driver");
        names.put(SqlDialect.MARIADB, "org.mariadb.jdbc.Driver");
        names.put(SqlDialect.POSTGRESQL, "org.postgresql.Driver");
        return Collections.unmodifiableMap(names);
    }

    public static DatabaseDriverSource drivers(ClassLoader loader) {
        return DatabaseDriverSource.fromClassNames(loader, driverClasses());
    }

    /**
     * Writes {@code configs/gcore/databases.yml} on first start; an existing file is kept.
     *
     * @param configs G-Core configuration root
     * @return whether the file was created
     * @throws IOException when the file cannot be written
     */
    public static boolean writeDefaultSettings(Path configs) throws IOException {
        Path file = configs.resolve("gcore").resolve("databases.yml");
        Files.createDirectories(file.getParent());
        try {
            Files.write(file, DataSettings.DEFAULT_YAML.getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            return true;
        } catch (FileAlreadyExistsException exists) {
            return false;
        }
    }

    /**
     * Resolves {@code ${ENV:NAME}} from the process environment and {@code ${SECRET:key}}
     * from the file {@code secrets/<key>} in the G-Core directory.
     *
     * @param secrets secrets directory
     * @return resolver
     */
    public static SecretResolver secrets(Path secrets) {
        SecretResolverChain chain = new SecretResolverChain(System.getenv(),
                Collections.<SecretSource>singletonList(new DirectorySecretSource(secrets)));
        return chain::resolve;
    }

    /** One file per secret key; trailing line breaks are ignored. */
    static final class DirectorySecretSource implements SecretSource {
        private final Path directory;

        DirectorySecretSource(Path directory) {
            this.directory = Objects.requireNonNull(directory, "directory");
        }

        @Override
        public Optional<SecretValue> find(String key) {
            Path file = directory.resolve(key).normalize();
            if (!file.getParent().equals(directory.normalize())
                    || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                return Optional.empty();
            }
            try {
                if (Files.size(file) > MAX_SECRET_BYTES) {
                    return Optional.empty();
                }
                String value = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                int end = value.length();
                while (end > 0 && (value.charAt(end - 1) == '\n' || value.charAt(end - 1) == '\r')) {
                    end--;
                }
                return Optional.of(SecretValue.of(value.substring(0, end).toCharArray()));
            } catch (IOException unreadable) {
                return Optional.empty();
            }
        }
    }
}
