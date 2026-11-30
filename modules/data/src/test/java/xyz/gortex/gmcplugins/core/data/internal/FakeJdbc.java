// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Scripted JDBC connection that records SQL; used for engines without a local server. */
final class FakeJdbc {
    /** Answers a query or update; may throw {@link SQLException}. */
    @FunctionalInterface
    interface Responder {
        List<Object[]> answer(String sql, List<Object> parameters) throws SQLException;
    }

    final List<String> log = new CopyOnWriteArrayList<String>();
    private final Responder responder;
    private boolean closed;

    FakeJdbc(Responder responder) {
        this.responder = responder;
    }

    static List<Object[]> rows(Object[]... rows) {
        List<Object[]> result = new ArrayList<Object[]>();
        Collections.addAll(result, rows);
        return result;
    }

    static List<Object[]> none() {
        return Collections.emptyList();
    }

    Connection connection() {
        return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "createStatement": return statement(null);
                        case "prepareStatement": return statement((String) args[0]);
                        case "commit": log.add("COMMIT"); return null;
                        case "rollback": log.add("ROLLBACK"); return null;
                        case "close": closed = true; return null;
                        case "isClosed": return closed;
                        case "getAutoCommit": return Boolean.FALSE;
                        case "abort": log.add("ABORT"); return null;
                        case "toString": return "FakeConnection";
                        case "hashCode": return System.identityHashCode(proxy);
                        case "equals": return proxy == args[0];
                        default: return null;
                    }
                });
    }

    private Object statement(String prepared) {
        List<Object> parameters = new ArrayList<Object>();
        return Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {PreparedStatement.class}, (proxy, method, args) -> {
                    String name = method.getName();
                    if (name.startsWith("set") && args != null && args.length == 2
                            && args[0] instanceof Integer) {
                        parameters.add(args[1]);
                        return null;
                    }
                    switch (name) {
                        case "execute":
                            run(args != null && args.length > 0 ? (String) args[0] : prepared,
                                    parameters);
                            return Boolean.FALSE;
                        case "executeUpdate":
                            run(args != null && args.length > 0 ? (String) args[0] : prepared,
                                    parameters);
                            return 1;
                        case "executeQuery":
                            return resultSet(run(args != null && args.length > 0
                                    ? (String) args[0] : prepared, parameters));
                        case "close": return null;
                        default: return null;
                    }
                });
    }

    private List<Object[]> run(String sql, List<Object> parameters) throws SQLException {
        log.add(sql);
        try {
            List<Object[]> answer = responder.answer(sql, new ArrayList<Object>(parameters));
            return answer == null ? none() : answer;
        } finally {
            parameters.clear();
        }
    }

    private static ResultSet resultSet(List<Object[]> rows) {
        int[] cursor = {-1};
        return (ResultSet) Proxy.newProxyInstance(FakeJdbc.class.getClassLoader(),
                new Class<?>[] {ResultSet.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "next": return ++cursor[0] < rows.size();
                        case "close": return null;
                        case "getObject": return value(rows, cursor[0], args);
                        case "getBoolean": return Boolean.TRUE.equals(value(rows, cursor[0], args));
                        case "getInt": return ((Number) value(rows, cursor[0], args)).intValue();
                        case "getLong": return ((Number) value(rows, cursor[0], args)).longValue();
                        case "getString": return String.valueOf(value(rows, cursor[0], args));
                        default: return null;
                    }
                });
    }

    private static Object value(List<Object[]> rows, int row, Object[] args) {
        return rows.get(row)[(Integer) args[0] - 1];
    }

    /** Minimal provider over a fake connection. */
    static class Provider implements ConnectionProvider {
        private final Connection connection;
        final List<String> events = new CopyOnWriteArrayList<String>();

        Provider(Connection connection) {
            this.connection = connection;
        }

        @Override public Connection acquire() { events.add("acquire"); return connection; }
        @Override public void begin(Connection c, boolean readOnly) { events.add("begin:" + readOnly); }
        @Override public void commit(Connection c) throws SQLException { c.commit(); }
        @Override public void rollback(Connection c) throws SQLException { c.rollback(); }
        @Override public void release(Connection c, boolean broken) { events.add("release:" + broken); }
        @Override public void abort(Connection c) { events.add("abort"); }
        @Override public int active() { return 0; }
        @Override public void close() { events.add("close"); }
    }
}
