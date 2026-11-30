// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper;

import java.util.logging.Level;
import java.io.File;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.paper.internal.PaperRuntime;
import xyz.gortex.gmcplugins.core.paper.internal.command.PluginControl;

/**
 * G-Core entry point for Paper and Purpur 1.16.5. Consumers obtain
 * {@link xyz.gortex.gmcplugins.core.GCoreApi} from the Bukkit {@code ServicesManager}.
 */
public final class GCorePaperPlugin extends JavaPlugin {
    private static final String PAPER_MARKER = "com.destroystokyo.paper.event.server.AsyncTabCompleteEvent";
    private PaperRuntime runtime;

    @Override
    public void onEnable() {
        if (!paperApiPresent()) {
            getLogger().severe("G-Core legacy requires Paper or Purpur 1.16.5; Spigot is not supported");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        try {
            runtime = PaperRuntime.start(this);
            File options = new File(getDataFolder(), "plugin-management.yml");
            if (!options.isFile()) {
                saveResource("plugin-management.yml", false);
            }
            PluginCommand control = getCommand("gcore");
            if (control != null) {
                PluginControl actions = new PluginControl(this,
                        runtime.api().services().require(GCoreServiceKeys.CONFIGURATION),
                        YamlConfiguration.loadConfiguration(options).getStringList("lifecycle-allowlist"));
                control.setExecutor(actions);
                control.setTabCompleter(actions);
            }
        } catch (RuntimeException failure) {
            getLogger().log(Level.SEVERE, "G-Core failed to start", failure);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
        PaperRuntime current = runtime;
        runtime = null;
        if (current != null) current.close();
    }

    private static boolean paperApiPresent() {
        try {
            Class.forName(PAPER_MARKER, false, GCorePaperPlugin.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException missing) {
            return false;
        }
    }
}
