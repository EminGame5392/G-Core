// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTransientConnectionException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import xyz.gortex.gmcplugins.core.data.DatabaseException;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/** Builds {@link DatabaseException}s with redacted context. */
final class DatabaseErrors {
    private DatabaseErrors() {
        throw new AssertionError("No instances");
    }

    static DatabaseException of(String code) {
        return of(code, Collections.<String, String>emptyMap(), null);
    }

    static DatabaseException of(String code, Throwable cause) {
        return of(code, Collections.<String, String>emptyMap(), cause);
    }

    static DatabaseException of(String code, Map<String, String> context, Throwable cause) {
        GCoreProblem problem = GCoreProblem.of(code,
                "gcore.error.database." + code.toLowerCase(Locale.ROOT).replace('_', '-'))
                .withContext(context);
        return new DatabaseException(problem, cause);
    }

    static Map<String, String> context(String... pairs) {
        Map<String, String> context = new LinkedHashMap<String, String>();
        for (int index = 0; index + 1 < pairs.length; index += 2) {
            context.put(pairs[index], pairs[index + 1]);
        }
        return context;
    }

    /**
     * Whether a failure means the connection, not the SQL, is at fault.
     *
     * @param failure SQL failure
     * @return {@code true} for connection-class failures
     */
    static boolean isConnectionFailure(SQLException failure) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current instanceof SQLTransientConnectionException
                    || current instanceof SQLNonTransientConnectionException
                    || current instanceof SQLRecoverableException) {
                return true;
            }
            if (current instanceof SQLException) {
                String state = ((SQLException) current).getSQLState();
                if (state != null && state.startsWith("08")) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Converts a work failure. User runtime exceptions pass through unchanged.
     *
     * @param failure failure
     * @return exception to complete the stage with
     */
    static Throwable translate(Throwable failure) {
        Throwable current = failure;
        while ((current instanceof CompletionException || current instanceof ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        if (current instanceof SQLException) {
            SQLException sql = (SQLException) current;
            if (isConnectionFailure(sql)) {
                return of(DatabaseException.UNAVAILABLE, sql);
            }
            return of(DatabaseException.SQL, context(
                    "sqlState", String.valueOf(sql.getSQLState()),
                    "vendorCode", String.valueOf(sql.getErrorCode())), sql);
        }
        return current;
    }
}
