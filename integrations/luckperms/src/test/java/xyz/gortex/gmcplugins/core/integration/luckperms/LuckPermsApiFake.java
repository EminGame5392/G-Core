// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.integration.luckperms;

import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.cacheddata.CachedDataManager;
import net.luckperms.api.cacheddata.CachedPermissionData;
import net.luckperms.api.context.ContextManager;
import net.luckperms.api.context.ContextSetFactory;
import net.luckperms.api.context.ImmutableContextSet;
import net.luckperms.api.model.user.User;
import net.luckperms.api.model.user.UserManager;
import net.luckperms.api.query.QueryOptions;
import net.luckperms.api.util.Tristate;

final class LuckPermsApiFake {
    private final UUID loadedId;
    private final Tristate result;
    private int loadCalls;
    private QueryOptions queryOptions;
    private String permission;

    LuckPermsApiFake(UUID loadedId, Tristate result) {
        this.loadedId = loadedId;
        this.result = result;
    }

    LuckPerms api() {
        UserManager manager = proxy(UserManager.class, (proxy, method, arguments) -> {
            if ("getUser".equals(method.getName()) && arguments[0] instanceof UUID) {
                return loadedId != null && loadedId.equals(arguments[0]) ? user() : null;
            }
            if ("loadUser".equals(method.getName())) {
                loadCalls++;
                return CompletableFuture.completedFuture(user());
            }
            return defaultValue(method.getReturnType());
        });
        ContextManager contexts = contextManager();
        return proxy(LuckPerms.class, (proxy, method, arguments) -> {
            if ("getUserManager".equals(method.getName())) {
                return manager;
            }
            if ("getContextManager".equals(method.getName())) {
                return contexts;
            }
            return defaultValue(method.getReturnType());
        });
    }

    int loadCalls() {
        return loadCalls;
    }

    QueryOptions queryOptions() {
        return queryOptions;
    }

    String permission() {
        return permission;
    }

    private User user() {
        CachedPermissionData permissions = proxy(
                CachedPermissionData.class,
                (proxy, method, arguments) -> {
                    if ("checkPermission".equals(method.getName())) {
                        permission = (String) arguments[0];
                        return result;
                    }
                    return defaultValue(method.getReturnType());
                });
        CachedDataManager cached = proxy(CachedDataManager.class, (proxy, method, arguments) -> {
            if ("getPermissionData".equals(method.getName())) {
                if (arguments != null && arguments.length == 1) {
                    queryOptions = (QueryOptions) arguments[0];
                }
                return permissions;
            }
            return defaultValue(method.getReturnType());
        });
        return proxy(User.class, (proxy, method, arguments) -> {
            if ("getUniqueId".equals(method.getName())) {
                return loadedId;
            }
            if ("getUsername".equals(method.getName())) {
                return "Alice";
            }
            if ("getCachedData".equals(method.getName())) {
                return cached;
            }
            return defaultValue(method.getReturnType());
        });
    }

    private static ContextManager contextManager() {
        ContextSetFactory factory = proxy(ContextSetFactory.class, (proxy, method, arguments) -> {
            if ("immutableBuilder".equals(method.getName())) {
                return contextBuilder();
            }
            return defaultValue(method.getReturnType());
        });
        return proxy(ContextManager.class, (proxy, method, arguments) -> {
            if ("getContextSetFactory".equals(method.getName())) {
                return factory;
            }
            if ("queryOptionsBuilder".equals(method.getName())) {
                return queryOptionsBuilder();
            }
            return defaultValue(method.getReturnType());
        });
    }

    private static ImmutableContextSet.Builder contextBuilder() {
        Map<String, String> values = new LinkedHashMap<String, String>();
        return proxy(ImmutableContextSet.Builder.class, (proxy, method, arguments) -> {
            if ("add".equals(method.getName()) && arguments.length == 2) {
                values.put((String) arguments[0], (String) arguments[1]);
                return proxy;
            }
            if ("build".equals(method.getName())) {
                return contextSet(values);
            }
            return defaultValue(method.getReturnType());
        });
    }

    private static ImmutableContextSet contextSet(Map<String, String> values) {
        Map<String, String> copy = new LinkedHashMap<String, String>(values);
        return proxy(ImmutableContextSet.class, (proxy, method, arguments) -> {
            if ("getAnyValue".equals(method.getName())) {
                return Optional.ofNullable(copy.get(arguments[0]));
            }
            if ("toFlattenedMap".equals(method.getName())) {
                return copy;
            }
            if ("isEmpty".equals(method.getName())) {
                return copy.isEmpty();
            }
            if ("size".equals(method.getName())) {
                return copy.size();
            }
            return defaultValue(method.getReturnType());
        });
    }

    private static net.luckperms.api.query.QueryOptions.Builder queryOptionsBuilder() {
        final ImmutableContextSet[] context = new ImmutableContextSet[1];
        return proxy(net.luckperms.api.query.QueryOptions.Builder.class,
                (proxy, method, arguments) -> {
                    if ("context".equals(method.getName())) {
                        context[0] = (ImmutableContextSet) arguments[0];
                        return proxy;
                    }
                    if ("build".equals(method.getName())) {
                        return queryOptions(context[0]);
                    }
                    return method.getReturnType().isInstance(proxy)
                            ? proxy
                            : defaultValue(method.getReturnType());
                });
    }

    private static QueryOptions queryOptions(ImmutableContextSet context) {
        return proxy(QueryOptions.class, (proxy, method, arguments) ->
                "context".equals(method.getName())
                        ? context
                        : defaultValue(method.getReturnType()));
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == char.class) {
            return '\0';
        }
        return 0;
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler);
    }
}
