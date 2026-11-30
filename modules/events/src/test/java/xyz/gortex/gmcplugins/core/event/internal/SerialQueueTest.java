// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.Test;

class SerialQueueTest {
    /** Executor that runs tasks only when the test asks. */
    static final class ManualExecutor implements java.util.concurrent.Executor {
        final ArrayDeque<Runnable> tasks = new ArrayDeque<Runnable>();

        @Override
        public void execute(Runnable command) {
            tasks.add(command);
        }

        void runAll() {
            while (!tasks.isEmpty()) {
                tasks.poll().run();
            }
        }
    }

    @Test
    void runsTasksInOrderWithOneDrainAndBoundsTheQueue() {
        ManualExecutor executor = new ManualExecutor();
        SerialQueue queue = new SerialQueue(3, executor);
        List<Integer> seen = new ArrayList<Integer>();
        assertTrue(queue.offer(() -> seen.add(1)));
        assertTrue(queue.offer(() -> {
            throw new IllegalStateException("isolated");
        }));
        assertTrue(queue.offer(() -> seen.add(3)));
        assertFalse(queue.offer(() -> seen.add(4)));
        assertEquals(1, executor.tasks.size());
        assertEquals(3, queue.size());
        executor.runAll();
        assertEquals(java.util.Arrays.asList(1, 3), seen);
        assertTrue(queue.offer(() -> seen.add(5)));
        executor.runAll();
        assertEquals(5, seen.get(2).intValue());
    }

    @Test
    void longQueuesYieldBetweenBatches() {
        ManualExecutor executor = new ManualExecutor();
        SerialQueue queue = new SerialQueue(SerialQueue.BATCH * 2, executor);
        int[] count = {0};
        for (int index = 0; index < SerialQueue.BATCH + 1; index++) {
            queue.offer(() -> count[0]++);
        }
        executor.tasks.poll().run();
        assertEquals(SerialQueue.BATCH, count[0]);
        assertEquals(1, executor.tasks.size());
        executor.runAll();
        assertEquals(SerialQueue.BATCH + 1, count[0]);
    }

    @Test
    void closeDiscardsPendingAndRejectsNew() {
        ManualExecutor executor = new ManualExecutor();
        SerialQueue queue = new SerialQueue(4, executor);
        int[] count = {0};
        queue.offer(() -> count[0]++);
        queue.offer(() -> queue.close());
        queue.offer(() -> count[0]++);
        executor.runAll();
        assertEquals(1, count[0]);
        assertTrue(queue.closed());
        assertEquals(0, queue.size());
        assertFalse(queue.offer(() -> count[0]++));
    }

    @Test
    void rejectedDrainClearsTheQueueAndErrorsDoNotWedgeIt() {
        SerialQueue rejected = new SerialQueue(2, task -> {
            throw new RejectedExecutionException("stopped");
        });
        assertFalse(rejected.offer(() -> { }));
        assertEquals(0, rejected.size());

        ManualExecutor executor = new ManualExecutor();
        SerialQueue queue = new SerialQueue(2, executor);
        queue.offer(() -> {
            throw new AssertionError("error");
        });
        assertThrows(AssertionError.class, () -> executor.tasks.poll().run());
        int[] count = {0};
        assertTrue(queue.offer(() -> count[0]++));
        executor.runAll();
        assertEquals(1, count[0]);
        assertThrows(IllegalArgumentException.class, () -> new SerialQueue(0, executor));
    }
}
