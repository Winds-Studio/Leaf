package org.dreeam.leaf.async.world;

import org.bukkit.plugin.Plugin;
import org.dreeam.leaf.config.modules.async.SparklyPaperParallelWorldTicking;

import java.util.Arrays;

public final class PendingPluginDisable implements AutoCloseable {
    private static final PendingPluginDisable[] EMPTY = new PendingPluginDisable[0];
    private static volatile PendingPluginDisable[] requests = EMPTY;

    private final Plugin plugin;
    private boolean disabling;

    private PendingPluginDisable(final Plugin plugin) {
        this.plugin = plugin;
    }

    public static boolean isEnabled(final Plugin plugin) {
        return plugin.isEnabled()
            && (!SparklyPaperParallelWorldTicking.worldSchedulerEnabled() || get(plugin) == null);
    }

    // PluginBase.equals compares names, including across plugin reloads.
    public static PendingPluginDisable get(final Plugin plugin) {
        for (final PendingPluginDisable request : requests) {
            if (request.plugin == plugin) return request;
        }
        return null;
    }

    public static synchronized PendingPluginDisable request(final Plugin plugin) {
        if (get(plugin) != null) return null;
        final PendingPluginDisable request = new PendingPluginDisable(plugin);
        final PendingPluginDisable[] next = Arrays.copyOf(requests, requests.length + 1);
        next[next.length - 1] = request;
        requests = next;
        return request;
    }

    // The plugin manager holds its monitor across callbacks, but onDisable can re-enter it.
    public boolean beginDisable() {
        if (this.disabling) return false;
        this.disabling = true;
        return true;
    }

    @Override
    public void close() {
        synchronized (PendingPluginDisable.class) {
            final PendingPluginDisable[] current = requests;
            for (int i = 0; i < current.length; ++i) {
                if (current[i] != this) continue;
                if (current.length == 1) {
                    requests = EMPTY;
                } else {
                    final PendingPluginDisable[] next = Arrays.copyOf(current, current.length - 1);
                    if (i < next.length) next[i] = current[next.length];
                    requests = next;
                }
                return;
            }
        }
    }
}
