// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;
import xyz.gortex.gmcplugins.core.data.SqlDialect;

/** JDBC URL and connection properties of a profile. Never logged. */
final class JdbcTarget {
    private final String url;
    private final Properties properties;

    JdbcTarget(String url, Properties properties) {
        this.url = Objects.requireNonNull(url, "url");
        this.properties = new Properties();
        this.properties.putAll(Objects.requireNonNull(properties, "properties"));
    }

    /**
     * Builds the target of a profile. Hosts, database and user names were validated by the
     * schema, so they cannot inject URL parameters.
     *
     * @param profile profile settings
     * @param password resolved password, may be empty
     * @param baseDirectory G-Core data directory for SQLite files
     * @return JDBC target
     */
    static JdbcTarget of(ProfileSettings profile, char[] password, Path baseDirectory) {
        Properties properties = new Properties();
        SqlDialect engine = profile.engine();
        if (engine == SqlDialect.SQLITE) {
            Path file = baseDirectory.resolve(profile.file()).toAbsolutePath().normalize();
            return new JdbcTarget("jdbc:sqlite:" + file, properties);
        }
        properties.setProperty("user", profile.username());
        if (password.length > 0) {
            properties.setProperty("password", new String(password));
        }
        long connectMillis = profile.connectionTimeout().toMillis();
        String address = "//" + profile.host() + ':' + profile.port() + '/' + profile.database();
        switch (engine) {
            case POSTGRESQL:
                properties.setProperty("sslmode", profile.ssl().name().toLowerCase(Locale.ROOT));
                properties.setProperty("connectTimeout",
                        String.valueOf(Math.max(1L, (connectMillis + 999L) / 1000L)));
                properties.setProperty("ApplicationName", "G-Core");
                properties.setProperty("tcpKeepAlive", "true");
                return new JdbcTarget("jdbc:postgresql:" + address, properties);
            case MYSQL:
                properties.setProperty("sslMode", mysqlSsl(profile.ssl()));
                properties.setProperty("connectTimeout", String.valueOf(connectMillis));
                properties.setProperty("characterEncoding", "UTF-8");
                properties.setProperty("connectionTimeZone", "UTC");
                properties.setProperty("allowLoadLocalInfile", "false");
                properties.setProperty("allowMultiQueries", "false");
                properties.setProperty("allowPublicKeyRetrieval", "false");
                return new JdbcTarget("jdbc:mysql:" + address, properties);
            default:
                // MariaDB Connector/J 3 has no opportunistic TLS: prefer means encrypt.
                properties.setProperty("sslMode",
                        profile.ssl() == ProfileSettings.SslMode.DISABLE ? "disable" : "trust");
                properties.setProperty("connectTimeout", String.valueOf(connectMillis));
                properties.setProperty("allowLocalInfile", "false");
                properties.setProperty("allowMultiQueries", "false");
                return new JdbcTarget("jdbc:mariadb:" + address, properties);
        }
    }

    String url() {
        return url;
    }

    Properties properties() {
        Properties copy = new Properties();
        copy.putAll(properties);
        return copy;
    }

    private static String mysqlSsl(ProfileSettings.SslMode mode) {
        switch (mode) {
            case DISABLE: return "DISABLED";
            case REQUIRE: return "REQUIRED";
            default: return "PREFERRED";
        }
    }

    @Override
    public String toString() {
        return "JdbcTarget{<redacted>}";
    }
}
