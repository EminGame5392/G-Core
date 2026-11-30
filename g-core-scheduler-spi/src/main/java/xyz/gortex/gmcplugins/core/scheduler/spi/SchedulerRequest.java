// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler.spi;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import xyz.gortex.gmcplugins.core.scheduler.TaskTarget;

/** Immutable scheduling request passed to a platform adapter. */
public final class SchedulerRequest {
    private final TaskTarget target;
    private final Duration delay;
    private final Duration interval;

    private SchedulerRequest(TaskTarget target, Duration delay, Duration interval) {
        this.target = Objects.requireNonNull(target, "target");
        this.delay = requireDelay(delay);
        if (interval != null && (interval.isZero() || interval.isNegative())) {
            throw new IllegalArgumentException("interval must be positive");
        }
        this.interval = interval;
    }

    public static SchedulerRequest once(TaskTarget target, Duration delay) {
        return new SchedulerRequest(target, delay, null);
    }

    public static SchedulerRequest repeating(
            TaskTarget target, Duration initialDelay, Duration interval) {
        return new SchedulerRequest(target, initialDelay, Objects.requireNonNull(interval, "interval"));
    }

    public TaskTarget target() { return target; }
    public Duration delay() { return delay; }
    public Optional<Duration> interval() { return Optional.ofNullable(interval); }

    private static Duration requireDelay(Duration value) {
        Duration checked = Objects.requireNonNull(value, "delay");
        if (checked.isNegative()) throw new IllegalArgumentException("delay must not be negative");
        return checked;
    }
}
