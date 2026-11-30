// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Interface fakes for Bukkit types without a mocking library. Unanswered methods return
 * the neutral value of their return type, and every call is recorded.
 */
public final class Fakes {
    private Fakes() {
        throw new AssertionError("No instances");
    }

    public static <T> Builder<T> of(Class<T> type, Class<?>... extra) {
        return new Builder<T>(type, extra);
    }

    /** Recorded calls of a fake built by this class. */
    public static List<Call> calls(Object fake) {
        Handler handler = (Handler) Proxy.getInvocationHandler(fake);
        synchronized (handler.calls) {
            return new ArrayList<Call>(handler.calls);
        }
    }

    public static List<Call> calls(Object fake, String method) {
        List<Call> matching = new ArrayList<Call>();
        for (Call call : calls(fake)) if (call.method.equals(method)) matching.add(call);
        return matching;
    }

    /** One recorded method call. */
    public static final class Call {
        public final String method;
        public final Object[] args;

        Call(String method, Object[] args) {
            this.method = method;
            this.args = args == null ? new Object[0] : args;
        }

        @SuppressWarnings("unchecked")
        public <T> T arg(int index) {
            return (T) args[index];
        }
    }

    /** Fake builder; answers are keyed by method name. */
    public static final class Builder<T> {
        private final Class<T> type;
        private final Class<?>[] extra;
        private final Map<String, Function<Object[], Object>> answers =
                new HashMap<String, Function<Object[], Object>>();

        private Builder(Class<T> type, Class<?>[] extra) {
            this.type = type;
            this.extra = extra;
        }

        public Builder<T> on(String method, Function<Object[], Object> answer) {
            answers.put(method, answer);
            return this;
        }

        public Builder<T> returning(String method, Object value) {
            return on(method, args -> value);
        }

        public T build() {
            Class<?>[] interfaces = new Class<?>[extra.length + 1];
            interfaces[0] = type;
            System.arraycopy(extra, 0, interfaces, 1, extra.length);
            return type.cast(Proxy.newProxyInstance(Fakes.class.getClassLoader(), interfaces,
                    new Handler(type.getSimpleName(), answers)));
        }
    }

    private static final class Handler implements InvocationHandler {
        private final String name;
        private final Map<String, Function<Object[], Object>> answers;
        final List<Call> calls = new ArrayList<Call>();

        Handler(String name, Map<String, Function<Object[], Object>> answers) {
            this.name = name;
            this.answers = new HashMap<String, Function<Object[], Object>>(answers);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            String methodName = method.getName();
            if (method.getDeclaringClass() == Object.class) {
                if ("equals".equals(methodName)) return Boolean.valueOf(proxy == args[0]);
                if ("hashCode".equals(methodName)) return Integer.valueOf(System.identityHashCode(proxy));
                return "Fake" + name;
            }
            synchronized (calls) {
                calls.add(new Call(methodName, args));
            }
            Function<Object[], Object> answer = answers.get(methodName);
            if (answer != null) return answer.apply(args == null ? new Object[0] : args);
            return neutral(method.getReturnType());
        }

        private static Object neutral(Class<?> type) {
            if (type == boolean.class) return Boolean.FALSE;
            if (type == int.class) return Integer.valueOf(0);
            if (type == long.class) return Long.valueOf(0L);
            if (type == double.class) return Double.valueOf(0D);
            if (type == float.class) return Float.valueOf(0F);
            if (type == short.class) return Short.valueOf((short) 0);
            if (type == byte.class) return Byte.valueOf((byte) 0);
            if (type == char.class) return Character.valueOf('\0');
            if (type == Optional.class) return Optional.empty();
            if (type == List.class || type == Collection.class) return Collections.emptyList();
            if (type == Set.class) return Collections.emptySet();
            if (type == Map.class) return Collections.emptyMap();
            return null;
        }
    }
}
