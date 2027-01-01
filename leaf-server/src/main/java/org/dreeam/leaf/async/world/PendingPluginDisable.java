package org.dreeam.leaf.async.world;

import org.bukkit.plugin.Plugin;
import org.dreeam.leaf.config.modules.async.SparklyPaperParallelWorldTicking;

import java.util.concurrent.CopyOnWriteArrayList;

public final class PendingPluginDisable implements AutoCloseable {
    private static final CopyOnWriteArrayList<PendingPluginDisable> REQUESTS = new CopyOnWriteArrayList<>();

    private final Plugin plugin;
    private boolean disabling;
    private boolean reenable;

    private PendingPluginDisable(final Plugin plugin) {
        this.plugin = plugin;
    }

    public static boolean isEnabled(final Plugin plugin) {
        return plugin.isEnabled() && !isPending(plugin);
    }

    public static boolean isPending(final Plugin plugin) {
        return SparklyPaperParallelWorldTicking.worldSchedulerEnabled() && get(plugin) != null;
    }

    // PluginBase.equals compares names, including across plugin reloads.
    public static PendingPluginDisable get(final Plugin plugin) {
        if (REQUESTS.isEmpty()) return null;
        for (final PendingPluginDisable request : REQUESTS) {
            if (request.plugin == plugin) return request;
        }
        return null;
    }

    public static synchronized PendingPluginDisable request(final Plugin plugin) {
        final PendingPluginDisable pending = get(plugin);
        if (pending != null) {
            pending.setReenable(false);
            return null;
        }
        final PendingPluginDisable request = new PendingPluginDisable(plugin);
        REQUESTS.add(request);
        return request;
    }

    public void setReenable(final boolean reenable) {
        // PluginDisableEvent runs before JavaPlugin clears its enabled flag; onDisable runs after it.
        if (!reenable || !this.disabling || !this.plugin.isEnabled()) this.reenable = reenable;
    }

    public boolean shouldReenable() {
        return this.reenable;
    }

    // The plugin manager holds its monitor across callbacks, but onDisable can re-enter it.
    public boolean beginDisable() {
        if (this.disabling) return false;
        this.disabling = true;
        return true;
    }

    @Override
    public void close() {
        REQUESTS.remove(this);
    }
}
