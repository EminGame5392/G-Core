// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;

class ManagedConnectionTest {
    @Test
    void forbidsTransactionControlAndEndsWithTheWork() throws Exception {
        FakeJdbc jdbc = new FakeJdbc((sql, parameters) -> {
            throw new SQLException("from driver", "42000");
        });
        ManagedConnection managed = ManagedConnection.wrap(jdbc.connection());
        Connection connection = managed.connection();
        assertEquals("ManagedConnection{active}", connection.toString());
        assertEquals(connection, connection);
        assertNotEquals(connection, jdbc.connection());
        assertEquals(System.identityHashCode(connection), connection.hashCode());
        assertFalse(connection.isClosed());
        assertTrue(assertThrows(SQLException.class, connection::close).getMessage().contains("close"));
        assertTrue(assertThrows(SQLException.class, connection::commit).getMessage().contains("commit"));
        assertTrue(assertThrows(SQLException.class, connection::rollback).getMessage().contains("rollback"));
        assertTrue(assertThrows(SQLException.class, () -> connection.setAutoCommit(true))
                .getMessage().contains("setAutoCommit"));
        connection.rollback(null);
        assertEquals("42000", assertThrows(SQLException.class,
                () -> connection.createStatement().execute("SELECT 1")).getSQLState());

        managed.invalidate();
        assertTrue(connection.isClosed());
        assertEquals("ManagedConnection{ended}", connection.toString());
        assertEquals("08003", assertThrows(SQLException.class, connection::createStatement)
                .getSQLState());
    }
}
