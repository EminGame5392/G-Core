// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler.spi;

import java.util.Objects;
import java.util.Optional;

/** Adapter response without leaking platform exceptions. */
public final class BackendScheduleResult {
    public enum Status { ACCEPTED, UNAVAILABLE, REJECTED }

    private static final BackendScheduleResult UNAVAILABLE =
            new BackendScheduleResult(Status.UNAVAILABLE, null);
    private static final BackendScheduleResult REJECTED =
            new BackendScheduleResult(Status.REJECTED, null);

    private final Status status;
    private final BackendTaskHandle handle;

    private BackendScheduleResult(Status status, BackendTaskHandle handle) {
        this.status = Objects.requireNonNull(status, "status");
        this.handle = handle;
    }

    public static BackendScheduleResult accepted(BackendTaskHandle handle) {
        return new BackendScheduleResult(Status.ACCEPTED, Objects.requireNonNull(handle, "handle"));
    }
    public static BackendScheduleResult unavailable() { return UNAVAILABLE; }
    public static BackendScheduleResult rejected() { return REJECTED; }
    public Status status() { return status; }
    public Optional<BackendTaskHandle> handle() { return Optional.ofNullable(handle); }
}
