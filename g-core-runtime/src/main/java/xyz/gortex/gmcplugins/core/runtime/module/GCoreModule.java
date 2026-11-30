// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

/**
 * Runtime component with an explicit lifecycle and dependency descriptor.
 */
public interface GCoreModule {
    /**
     * Returns the immutable module descriptor.
     *
     * @return module descriptor
     */
    ModuleDescriptor descriptor();

    /**
     * Prepares the module and its service registrations.
     *
     * @param context module-owned runtime context
     * @throws Exception when initialization cannot complete
     */
    void initialize(ModuleContext context) throws Exception;

    /**
     * Starts the initialized module.
     *
     * @throws Exception when startup cannot complete
     */
    void start() throws Exception;

    /**
     * Stops the module.
     *
     * @throws Exception when shutdown cannot complete cleanly
     */
    void stop() throws Exception;
}
