// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Explicit, reflection-free configuration schema factories. */
public final class Schemas {
    private static final Pattern FIELD_NAME = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");
    private static final Pattern DURATION = Pattern.compile("([0-9]+)(ms|s|m|h|d)");

    private Schemas() {
        throw new AssertionError("No instances");
    }

    public static ConfigurationSchema<String> string() {
        return scalar(value -> GCoreResult.success(value), Function.identity());
    }

    public static ConfigurationSchema<Boolean> bool() {
        return scalar(value -> {
            if ("true".equals(value)) {
                return GCoreResult.success(Boolean.TRUE);
            }
            if ("false".equals(value)) {
                return GCoreResult.success(Boolean.FALSE);
            }
            return failure("CONFIG_BOOLEAN_INVALID");
        }, String::valueOf);
    }

    public static ConfigurationSchema<Integer> integer(int minimum, int maximum) {
        if (minimum > maximum) {
            throw new IllegalArgumentException("minimum must not exceed maximum");
        }
        return scalar(value -> {
            try {
                int parsed = Integer.parseInt(value);
                return parsed < minimum || parsed > maximum
                        ? failure("CONFIG_INTEGER_OUT_OF_RANGE")
                        : GCoreResult.success(Integer.valueOf(parsed));
            } catch (NumberFormatException error) {
                return failure("CONFIG_INTEGER_INVALID");
            }
        }, String::valueOf);
    }

    public static ConfigurationSchema<BigDecimal> decimal(
            BigDecimal minimum, BigDecimal maximum) {
        BigDecimal checkedMinimum = Objects.requireNonNull(minimum, "minimum");
        BigDecimal checkedMaximum = Objects.requireNonNull(maximum, "maximum");
        if (checkedMinimum.compareTo(checkedMaximum) > 0) {
            throw new IllegalArgumentException("minimum must not exceed maximum");
        }
        return scalar(value -> {
            try {
                BigDecimal parsed = new BigDecimal(value);
                return parsed.compareTo(checkedMinimum) < 0
                                || parsed.compareTo(checkedMaximum) > 0
                        ? failure("CONFIG_DECIMAL_OUT_OF_RANGE")
                        : GCoreResult.success(parsed);
            } catch (NumberFormatException error) {
                return failure("CONFIG_DECIMAL_INVALID");
            }
        }, BigDecimal::toPlainString);
    }

    public static <E> ConfigurationSchema<E> enumeration(Map<String, E> values) {
        Map<String, E> copy = new LinkedHashMap<String, E>(
                Objects.requireNonNull(values, "values"));
        for (Map.Entry<String, E> entry : copy.entrySet()) {
            requireFieldName(entry.getKey());
            Objects.requireNonNull(entry.getValue(), "enum value");
        }
        Map<E, String> encoded = new LinkedHashMap<E, String>();
        for (Map.Entry<String, E> entry : copy.entrySet()) {
            if (encoded.put(entry.getValue(), entry.getKey()) != null) {
                throw new IllegalArgumentException("enum values must be unique");
            }
        }
        return scalar(value -> {
            E parsed = copy.get(value);
            return parsed == null
                    ? failure("CONFIG_ENUM_INVALID")
                    : GCoreResult.success(parsed);
        }, value -> {
            String result = encoded.get(value);
            if (result == null) {
                throw new IllegalArgumentException("enum value is not mapped");
            }
            return result;
        });
    }

    public static ConfigurationSchema<Duration> duration() {
        return scalar(value -> {
            Matcher matcher = DURATION.matcher(value);
            if (!matcher.matches()) {
                return failure("CONFIG_DURATION_INVALID");
            }
            try {
                long amount = Long.parseLong(matcher.group(1));
                String unit = matcher.group(2);
                if ("ms".equals(unit)) {
                    return GCoreResult.success(Duration.ofMillis(amount));
                }
                if ("s".equals(unit)) {
                    return GCoreResult.success(Duration.ofSeconds(amount));
                }
                if ("m".equals(unit)) {
                    return GCoreResult.success(Duration.ofMinutes(amount));
                }
                if ("h".equals(unit)) {
                    return GCoreResult.success(Duration.ofHours(amount));
                }
                return GCoreResult.success(Duration.ofDays(amount));
            } catch (ArithmeticException | NumberFormatException error) {
                return failure("CONFIG_DURATION_INVALID");
            }
        }, value -> value.toMillis() + "ms");
    }

    public static <T> ConfigurationSchema<List<T>> list(ConfigurationSchema<T> element) {
        ConfigurationSchema<T> checked = Objects.requireNonNull(element, "element");
        return schema(node -> {
            if (node.type() != ConfigNodeType.SEQUENCE) {
                return failure("CONFIG_SEQUENCE_EXPECTED");
            }
            List<T> decoded = new ArrayList<T>();
            for (ConfigNode child : node.sequence()) {
                GCoreResult<T> value = checked.decode(child);
                if (!value.isSuccess()) {
                    return GCoreResult.failure(value.problem().get());
                }
                decoded.add(value.value().get());
            }
            return GCoreResult.success(Collections.unmodifiableList(decoded));
        }, values -> {
            List<ConfigNode> encoded = new ArrayList<ConfigNode>();
            for (T value : values) {
                encoded.add(checked.encode(value));
            }
            return ConfigNodes.sequence(encoded);
        });
    }

    public static <T> ConfigurationSchema<Set<T>> set(ConfigurationSchema<T> element) {
        ConfigurationSchema<T> checked = Objects.requireNonNull(element, "element");
        return schema(node -> {
            GCoreResult<List<T>> list = Schemas.list(checked).decode(node);
            if (!list.isSuccess()) {
                return GCoreResult.failure(list.problem().get());
            }
            Set<T> values = new LinkedHashSet<T>(list.value().get());
            if (values.size() != list.value().get().size()) {
                return failure("CONFIG_SET_DUPLICATE");
            }
            return GCoreResult.success(Collections.unmodifiableSet(values));
        }, values -> {
            List<ConfigNode> encoded = new ArrayList<ConfigNode>();
            for (T value : values) {
                encoded.add(checked.encode(value));
            }
            return ConfigNodes.sequence(encoded);
        });
    }

    public static <T> ConfigurationSchema<Map<String, T>> map(
            ConfigurationSchema<T> valueSchema) {
        ConfigurationSchema<T> checked = Objects.requireNonNull(valueSchema, "valueSchema");
        return schema(node -> {
            if (node.type() != ConfigNodeType.MAPPING) {
                return failure("CONFIG_MAPPING_EXPECTED");
            }
            Map<String, T> decoded = new LinkedHashMap<String, T>();
            for (Map.Entry<String, ConfigNode> entry : node.mapping().entrySet()) {
                GCoreResult<T> value = checked.decode(entry.getValue());
                if (!value.isSuccess()) {
                    return GCoreResult.failure(value.problem().get());
                }
                decoded.put(entry.getKey(), value.value().get());
            }
            return GCoreResult.success(Collections.unmodifiableMap(decoded));
        }, values -> {
            Map<String, ConfigNode> encoded = new LinkedHashMap<String, ConfigNode>();
            for (Map.Entry<String, T> entry : values.entrySet()) {
                encoded.put(entry.getKey(), checked.encode(entry.getValue()));
            }
            return ConfigNodes.mapping(encoded);
        });
    }

    public static <T> ConfigurationSchema<T> custom(
            ConfigCodec<T> codec, Function<T, ConfigValidation> validator) {
        return new Schema<T>(
                Objects.requireNonNull(codec, "codec"),
                Objects.requireNonNull(validator, "validator"),
                node -> ConfigValidation.valid());
    }

    public static <T> ConfigurationSchema<T> validated(
            ConfigurationSchema<T> schema, Function<T, ConfigValidation> validator) {
        ConfigurationSchema<T> base = Objects.requireNonNull(schema, "schema");
        Function<T, ConfigValidation> checked = Objects.requireNonNull(validator, "validator");
        return new Schema<T>(base.codec(), value -> {
            ConfigValidation first = base.validate(value);
            return first.isValid() ? checked.apply(value) : first;
        }, base::validateNode);
    }

    public static <B> ObjectBuilder<B> object(Supplier<B> builderFactory) {
        return new ObjectBuilder<B>(builderFactory);
    }

    private static <T> ConfigurationSchema<T> scalar(
            Function<String, GCoreResult<T>> parser, Function<T, String> formatter) {
        return schema(node -> node.type() == ConfigNodeType.SCALAR
                        ? parser.apply(node.scalar().get())
                        : failure("CONFIG_SCALAR_EXPECTED"),
                value -> ConfigNodes.scalar(formatter.apply(value)));
    }

    private static <T> ConfigurationSchema<T> schema(
            Function<ConfigNode, GCoreResult<T>> decoder,
            Function<T, ConfigNode> encoder) {
        ConfigCodec<T> codec = new ConfigCodec<T>() {
            @Override
            public GCoreResult<T> decode(ConfigNode node) {
                return decoder.apply(Objects.requireNonNull(node, "node"));
            }

            @Override
            public ConfigNode encode(T value) {
                return encoder.apply(Objects.requireNonNull(value, "value"));
            }
        };
        return new Schema<T>(codec, value -> ConfigValidation.valid(),
                node -> ConfigValidation.valid());
    }

    private static <T> GCoreResult<T> failure(String code) {
        return GCoreResult.failure(GCoreProblem.of(code, "gcore.error.config"));
    }

    private static String requireFieldName(String value) {
        Objects.requireNonNull(value, "field name");
        if (!FIELD_NAME.matcher(value).matches()) {
            throw new IllegalArgumentException("field name must match " + FIELD_NAME.pattern());
        }
        return value;
    }

    /** Builder for an explicitly mapped immutable object schema. */
    public static final class ObjectBuilder<B> {
        private final Supplier<B> builderFactory;
        private final List<Field<B, ?>> fields = new ArrayList<Field<B, ?>>();
        private UnknownKeyPolicy unknownKeyPolicy = UnknownKeyPolicy.REJECT;

        private ObjectBuilder(Supplier<B> builderFactory) {
            this.builderFactory = Objects.requireNonNull(builderFactory, "builderFactory");
        }

        public <V> ObjectBuilder<B> required(
                String name, ConfigurationSchema<V> schema, BiConsumer<B, V> setter) {
            fields.add(new Field<B, V>(
                    requireFieldName(name), schema, setter, true, null));
            return this;
        }

        public <V> ObjectBuilder<B> optional(
                String name,
                ConfigurationSchema<V> schema,
                V defaultValue,
                BiConsumer<B, V> setter) {
            fields.add(new Field<B, V>(
                    requireFieldName(name),
                    schema,
                    setter,
                    false,
                    Objects.requireNonNull(defaultValue, "defaultValue")));
            return this;
        }

        public ObjectBuilder<B> unknownKeys(UnknownKeyPolicy policy) {
            this.unknownKeyPolicy = Objects.requireNonNull(policy, "policy");
            return this;
        }

        public <T> ConfigurationSchema<T> build(Function<B, T> finisher) {
            Function<B, T> checkedFinisher = Objects.requireNonNull(finisher, "finisher");
            List<Field<B, ?>> snapshot = Collections.unmodifiableList(
                    new ArrayList<Field<B, ?>>(fields));
            ensureUniqueFields(snapshot);
            ConfigCodec<T> codec = new ConfigCodec<T>() {
                @Override
                public GCoreResult<T> decode(ConfigNode node) {
                    B builder = Objects.requireNonNull(builderFactory.get(), "builder");
                    for (Field<B, ?> field : snapshot) {
                        GCoreProblem problem = field.apply(builder, node.mapping().get(field.name));
                        if (problem != null) {
                            return GCoreResult.failure(problem);
                        }
                    }
                    return GCoreResult.success(
                            Objects.requireNonNull(checkedFinisher.apply(builder), "value"));
                }

                @Override
                public ConfigNode encode(T value) {
                    throw new UnsupportedOperationException(
                            "Object encoding requires explicit field extractors");
                }
            };
            return new Schema<T>(codec, value -> ConfigValidation.valid(),
                    node -> validateObjectNode(node, snapshot, unknownKeyPolicy));
        }

        private static <B> void ensureUniqueFields(List<Field<B, ?>> fields) {
            Set<String> names = new LinkedHashSet<String>();
            for (Field<B, ?> field : fields) {
                if (!names.add(field.name)) {
                    throw new IllegalArgumentException("Duplicate field: " + field.name);
                }
            }
        }
    }

    private static <B> ConfigValidation validateObjectNode(
            ConfigNode node, List<Field<B, ?>> fields, UnknownKeyPolicy policy) {
        if (node.type() != ConfigNodeType.MAPPING) {
            return invalid("CONFIG_MAPPING_EXPECTED");
        }
        Map<String, Field<B, ?>> known = new LinkedHashMap<String, Field<B, ?>>();
        for (Field<B, ?> field : fields) {
            known.put(field.name, field);
        }
        List<GCoreProblem> problems = new ArrayList<GCoreProblem>();
        List<GCoreProblem> warnings = new ArrayList<GCoreProblem>();
        for (Field<B, ?> field : fields) {
            ConfigNode value = node.mapping().get(field.name);
            if (value == null && field.required) {
                problems.add(problem("CONFIG_FIELD_MISSING", field.name));
            } else if (value != null) {
                ConfigValidation nested = field.schema.validateNode(value);
                problems.addAll(nested.problems());
                warnings.addAll(nested.warnings());
            }
        }
        for (String key : node.mapping().keySet()) {
            if (!known.containsKey(key)) {
                if (policy == UnknownKeyPolicy.REJECT) {
                    problems.add(problem("CONFIG_UNKNOWN_KEY", key));
                } else if (policy == UnknownKeyPolicy.WARN) {
                    warnings.add(problem("CONFIG_UNKNOWN_KEY", key));
                }
            }
        }
        if (!problems.isEmpty()) {
            return ConfigValidation.invalid(problems);
        }
        return ConfigValidation.validWithWarnings(warnings);
    }

    private static ConfigValidation invalid(String code) {
        return ConfigValidation.invalid(Collections.singletonList(
                GCoreProblem.of(code, "gcore.error.config")));
    }

    private static GCoreProblem problem(String code, String field) {
        return GCoreProblem.of(code, "gcore.error.config")
                .withContext(Collections.singletonMap("field", field));
    }

    private static final class Schema<T> implements ConfigurationSchema<T> {
        private final ConfigCodec<T> codec;
        private final Function<T, ConfigValidation> validator;
        private final Function<ConfigNode, ConfigValidation> nodeValidator;

        private Schema(
                ConfigCodec<T> codec,
                Function<T, ConfigValidation> validator,
                Function<ConfigNode, ConfigValidation> nodeValidator) {
            this.codec = codec;
            this.validator = validator;
            this.nodeValidator = nodeValidator;
        }

        @Override
        public ConfigCodec<T> codec() {
            return codec;
        }

        @Override
        public ConfigValidation validate(T value) {
            return Objects.requireNonNull(validator.apply(value), "validation");
        }

        @Override
        public ConfigValidation validateNode(ConfigNode node) {
            return Objects.requireNonNull(
                    nodeValidator.apply(Objects.requireNonNull(node, "node")), "validation");
        }
    }

    private static final class Field<B, V> {
        private final String name;
        private final ConfigurationSchema<V> schema;
        private final BiConsumer<B, V> setter;
        private final boolean required;
        private final V defaultValue;

        private Field(
                String name,
                ConfigurationSchema<V> schema,
                BiConsumer<B, V> setter,
                boolean required,
                V defaultValue) {
            this.name = name;
            this.schema = Objects.requireNonNull(schema, "schema");
            this.setter = Objects.requireNonNull(setter, "setter");
            this.required = required;
            this.defaultValue = defaultValue;
        }

        private GCoreProblem apply(B builder, ConfigNode node) {
            if (node == null) {
                if (required) {
                    return problem("CONFIG_FIELD_MISSING", name);
                }
                setter.accept(builder, defaultValue);
                return null;
            }
            GCoreResult<V> decoded = schema.decode(node);
            if (!decoded.isSuccess()) {
                return decoded.problem().get();
            }
            setter.accept(builder, decoded.value().get());
            return null;
        }
    }
}
