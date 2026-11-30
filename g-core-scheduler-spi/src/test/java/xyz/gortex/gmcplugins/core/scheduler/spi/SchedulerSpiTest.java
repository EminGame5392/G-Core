// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.scheduler.TaskTarget;

class SchedulerSpiTest {
    @Test
    void requestsValidateDelayAndInterval() {
        SchedulerRequest once = SchedulerRequest.once(TaskTarget.global(), Duration.ZERO);
        SchedulerRequest repeating = SchedulerRequest.repeating(
                TaskTarget.async(), Duration.ofMillis(1), Duration.ofSeconds(1));

        assertEquals(TaskTarget.global(), once.target());
        assertFalse(once.interval().isPresent());
        assertEquals(Duration.ofSeconds(1), repeating.interval().get());
        assertThrows(IllegalArgumentException.class,
                () -> SchedulerRequest.once(TaskTarget.global(), Duration.ofMillis(-1)));
        assertThrows(IllegalArgumentException.class,
                () -> SchedulerRequest.repeating(
                        TaskTarget.global(), Duration.ZERO, Duration.ZERO));
    }

    @Test
    void backendResultsExposeHandleOnlyWhenAccepted() {
        BackendTaskHandle handle = () -> true;
        BackendScheduleResult accepted = BackendScheduleResult.accepted(handle);

        assertEquals(BackendScheduleResult.Status.ACCEPTED, accepted.status());
        assertEquals(handle, accepted.handle().get());
        assertEquals(BackendScheduleResult.Status.UNAVAILABLE,
                BackendScheduleResult.unavailable().status());
        assertFalse(BackendScheduleResult.rejected().handle().isPresent());
        assertTrue(handle.cancel());
    }
}
