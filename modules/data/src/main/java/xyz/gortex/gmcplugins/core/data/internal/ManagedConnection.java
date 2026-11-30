// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Connection handed to {@link xyz.gortex.gmcplugins.core.data.DatabaseWork}: transaction
 * control and close belong to G-Core, and the handle stops working after the work returns.
 */
final class ManagedConnection implements InvocationHandler {
    private static final Set<String> FORBIDDEN = Collections.unmodifiableSet(new HashSet<String>(
            Arrays.asList("close", "commit", "setAutoCommit", "abort", "setReadOnly",
                    "setCatalog", "setSchema", "setNetworkTimeout", "setTransactionIsolation")));

    private final Connection target;
    private final Connection proxy;
    private volatile boolean valid = true;

    private ManagedConnection(Connection target) {
        this.target = Objects.requireNonNull(target, "target");
        this.proxy = (Connection) Proxy.newProxyInstance(
                ManagedConnection.class.getClassLoader(), new Class<?>[] {Connection.class}, this);
    }

    static ManagedConnection wrap(Connection target) {
        return new ManagedConnection(target);
    }

    Connection connection() {
        return proxy;
    }

    void invalidate() {
        valid = false;
    }

    @Override
    public Object invoke(Object self, Method method, Object[] args) throws Throwable {
        String name = method.getName();
        int arity = args == null ? 0 : args.length;
        if (method.getDeclaringClass() == Object.class) {
            if ("equals".equals(name)) {
                return self == args[0];
            }
            if ("hashCode".equals(name)) {
                return System.identityHashCode(self);
            }
            return "ManagedConnection{" + (valid ? "active" : "ended") + '}';
        }
        if ("isClosed".equals(name) && !valid) {
            return Boolean.TRUE;
        }
        if (!valid) {
            throw new SQLException("The database session has ended", "08003");
        }
        if (FORBIDDEN.contains(name) || ("rollback".equals(name) && arity == 0)) {
            throw new SQLException("Connection." + name + " is managed by G-Core");
        }
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        }
    }
}
