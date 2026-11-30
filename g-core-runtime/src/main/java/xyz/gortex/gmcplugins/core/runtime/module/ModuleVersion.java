// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Semantic version used for module dependency resolution.
 */
public final class ModuleVersion implements Comparable<ModuleVersion> {
    private static final Pattern CORE_NUMBER = Pattern.compile("0|[1-9][0-9]*");
    private static final Pattern IDENTIFIER = Pattern.compile("[0-9A-Za-z-]+");
    private static final Pattern NUMERIC_IDENTIFIER = Pattern.compile("[0-9]+");

    private final BigInteger major;
    private final BigInteger minor;
    private final BigInteger patch;
    private final List<String> preRelease;
    private final String value;

    private ModuleVersion(
            BigInteger major,
            BigInteger minor,
            BigInteger patch,
            List<String> preRelease,
            String value) {
        this.major = major;
        this.minor = minor;
        this.patch = patch;
        this.preRelease = preRelease;
        this.value = value;
    }

    /**
     * Parses a strict Semantic Versioning 2.0.0 value.
     *
     * @param value version text
     * @return parsed version
     * @throws NullPointerException if {@code value} is {@code null}
     * @throws IllegalArgumentException if the value is not valid SemVer
     */
    public static ModuleVersion parse(String value) {
        Objects.requireNonNull(value, "value");
        String version = value;

        String buildPart = null;
        int buildSeparator = version.indexOf('+');
        if (buildSeparator >= 0) {
            buildPart = version.substring(buildSeparator + 1);
            version = version.substring(0, buildSeparator);
        }

        String preReleasePart = null;
        int preReleaseSeparator = version.indexOf('-');
        if (preReleaseSeparator >= 0) {
            preReleasePart = version.substring(preReleaseSeparator + 1);
            version = version.substring(0, preReleaseSeparator);
        }

        String[] core = version.split("\\.", -1);
        if (core.length != 3) {
            throw invalid(value);
        }

        BigInteger major = parseCoreNumber(core[0], value);
        BigInteger minor = parseCoreNumber(core[1], value);
        BigInteger patch = parseCoreNumber(core[2], value);
        List<String> preRelease = parseIdentifiers(preReleasePart, true, value);
        parseIdentifiers(buildPart, false, value);

        return new ModuleVersion(major, minor, patch, preRelease, value);
    }

    @Override
    public int compareTo(ModuleVersion other) {
        Objects.requireNonNull(other, "other");
        int comparison = major.compareTo(other.major);
        if (comparison != 0) {
            return comparison;
        }
        comparison = minor.compareTo(other.minor);
        if (comparison != 0) {
            return comparison;
        }
        comparison = patch.compareTo(other.patch);
        if (comparison != 0) {
            return comparison;
        }
        return comparePreRelease(preRelease, other.preRelease);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ModuleVersion)) {
            return false;
        }
        ModuleVersion that = (ModuleVersion) other;
        return major.equals(that.major)
                && minor.equals(that.minor)
                && patch.equals(that.patch)
                && preRelease.equals(that.preRelease);
    }

    @Override
    public int hashCode() {
        return Objects.hash(major, minor, patch, preRelease);
    }

    @Override
    public String toString() {
        return value;
    }

    private static BigInteger parseCoreNumber(String value, String completeVersion) {
        if (!CORE_NUMBER.matcher(value).matches()) {
            throw invalid(completeVersion);
        }
        return new BigInteger(value);
    }

    private static List<String> parseIdentifiers(
            String value, boolean rejectLeadingZero, String completeVersion) {
        if (value == null) {
            return Collections.emptyList();
        }
        String[] identifiers = value.split("\\.", -1);
        for (String identifier : identifiers) {
            if (!IDENTIFIER.matcher(identifier).matches()) {
                throw invalid(completeVersion);
            }
            if (rejectLeadingZero
                    && NUMERIC_IDENTIFIER.matcher(identifier).matches()
                    && identifier.length() > 1
                    && identifier.charAt(0) == '0') {
                throw invalid(completeVersion);
            }
        }
        return Collections.unmodifiableList(Arrays.asList(identifiers));
    }

    private static int comparePreRelease(List<String> left, List<String> right) {
        if (left.isEmpty()) {
            return right.isEmpty() ? 0 : 1;
        }
        if (right.isEmpty()) {
            return -1;
        }

        int sharedLength = Math.min(left.size(), right.size());
        for (int index = 0; index < sharedLength; index++) {
            int comparison = compareIdentifier(left.get(index), right.get(index));
            if (comparison != 0) {
                return comparison;
            }
        }
        return Integer.compare(left.size(), right.size());
    }

    private static int compareIdentifier(String left, String right) {
        boolean leftNumeric = NUMERIC_IDENTIFIER.matcher(left).matches();
        boolean rightNumeric = NUMERIC_IDENTIFIER.matcher(right).matches();
        if (leftNumeric && rightNumeric) {
            return new BigInteger(left).compareTo(new BigInteger(right));
        }
        if (leftNumeric) {
            return -1;
        }
        if (rightNumeric) {
            return 1;
        }
        return left.compareTo(right);
    }

    private static IllegalArgumentException invalid(String value) {
        return new IllegalArgumentException("Invalid semantic version: " + value);
    }
}
