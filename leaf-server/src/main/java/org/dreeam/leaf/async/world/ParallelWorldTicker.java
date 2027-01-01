package org.dreeam.leaf.async.world;

import ca.spottedleaf.moonrise.common.util.TickThread;
import io.papermc.paper.threadedregions.EntityScheduler;
import io.papermc.paper.threadedregions.scheduler.FoliaGlobalRegionScheduler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import org.dreeam.leaf.config.modules.async.MultithreadedTracker;
import org.dreeam.leaf.config.modules.async.SparklyPaperParallelWorldTicking;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

@NullMarked
public final class ParallelWorldTicker implements AutoCloseable {
    private static final Comparator<ServerLevel> HEAVIEST_FIRST = (a, b) -> Long.compare(b.pwt$lastTickNanos, a.pwt$lastTickNanos);

    private final MinecraftServer server;
    private final BiConsumer<ServerLevel, BooleanSupplier> tickLevel;
    private final ArrayList<ServerLevel> submitOrder = new ArrayList<>();
    private final ArrayList<WorldTick> pendingTicks = new ArrayList<>();
    private final ArrayList<EntityScheduler> deferredEntities = new ArrayList<>();
    private @Nullable PendingReloads pendingReloads;
    private @Nullable ArrayDeque<Runnable> draining;
    private int reloadBudget = PendingReloads.MAX_REQUESTS;

    public ParallelWorldTicker(final MinecraftServer server, final BiConsumer<ServerLevel, BooleanSupplier> tickLevel) {
        this.server = server;
        this.tickLevel = tickLevel;
    }

    public void deferEntityTasks(final EntityScheduler scheduler) {
        this.deferredEntities.add(scheduler);
    }

    public Iterable<ServerLevel> levelsToTick() {
        // Global callbacks may have teleported the entity since its deadline was reached.
        for (int i = 0; i < this.deferredEntities.size(); ++i) {
            final EntityScheduler scheduler = this.deferredEntities.get(i);
            if (!scheduler.isRetired() && scheduler.entity.getHandleRaw().level() instanceof ServerLevel level
                && this.server.getLevel(level.dimension()) == level && level.pwt$worldTasks != null) {
                level.pwt$worldTasks.entities.add(scheduler);
            }
        }
        this.deferredEntities.clear();
        if (this.server.levelKeys().size() <= SparklyPaperParallelWorldTicking.threads) {
            return this.server.getAllLevels();
        }
        for (final ServerLevel level : this.server.getAllLevels()) {
            this.submitOrder.add(level);
        }
        this.submitOrder.sort(HEAVIEST_FIRST);
        return this.submitOrder;
    }

    public void submit(final ServerLevel level, final BooleanSupplier haveTime, final boolean skipHopperEvents) throws InterruptedException {
        final WorldTick tick = new WorldTick(level, () -> {
            TickThread.ServerLevelTickThread thread = null;
            try {
                thread = (TickThread.ServerLevelTickThread) Thread.currentThread();
                bindChunkCaches(level);
                thread.currentTickingServerLevel = level;
                thread.skipHopperEvents = skipHopperEvents;
                this.tickLevel.accept(level, haveTime);
                return null;
            } finally {
                if (thread != null) {
                    thread.blockLockCheckEvent = null;
                    thread.currentTickingServerLevel = null;
                }
                this.server.serverLevelTickingSemaphore.release();
            }
        });
        this.server.serverLevelTickingSemaphore.acquire();
        // Shutdown may have started while the main thread was waiting for a worker.
        if (!this.server.isRunning()) {
            this.server.serverLevelTickingSemaphore.release();
            return;
        }
        final int index = this.pendingTicks.size();
        try {
            this.pendingTicks.add(tick);
            level.tickExecutor.execute(tick);
        } catch (RuntimeException | Error failure) {
            this.server.serverLevelTickingSemaphore.release();
            if (this.pendingTicks.size() > index) {
                this.pendingTicks.remove(index);
            }
            throw failure;
        }
    }

    /** close finishes this batch before shutdown can access any world, even after partial submission. */
    @Override
    public void close() {
        RuntimeException failure = null;
        for (int i = 0; i < this.pendingTicks.size(); ++i) {
            final WorldTick tick = this.pendingTicks.get(i);
            for (;;) {
                try {
                    tick.get();
                    break;
                } catch (InterruptedException | ExecutionException e) {
                    if (failure == null) {
                        failure = new RuntimeException(e);
                    } else {
                        failure.addSuppressed(e);
                    }
                    if (e instanceof ExecutionException) {
                        break;
                    }
                    // Retry the same tick; propagate the interrupt as a cause without interrupting shutdown I/O.
                }
            }
            bindChunkCaches(tick.level);
        }
        this.pendingTicks.clear();
        this.submitOrder.clear();
        if (failure != null) {
            throw failure;
        }
    }

    public synchronized PendingReloads pendingReloads(final @Nullable Collection<String> target) {
        if (this.pendingReloads == null) {
            this.pendingReloads = new PendingReloads(target);
        } else if (target != null && this.pendingReloads.revision != this.server.getPackRepository().pwt$revision()) {
            // A discovery handler may have read the old catalog before the registrar published its changes.
            this.pendingReloads.rebase(target);
        }
        return this.pendingReloads;
    }

    // Close each projection before another reload can observe it, even while world ticks are paused.
    public void finishReload() {
        final PendingReloads nested = this.pendingReloads;
        this.pendingReloads = null;
        if (nested != null) this.drain(nested.requests);
    }

    private void drain(final ArrayDeque<Runnable> requests) {
        if (requests.isEmpty()) return;
        this.reloadBudget -= requests.size();
        if (this.draining != null) {
            // Run callback requests before the next sibling without growing the Java stack.
            while (!requests.isEmpty()) this.draining.addFirst(requests.removeLast());
            return;
        }
        this.draining = requests;
        try {
            while (!requests.isEmpty()) {
                if (!this.server.isRunning() || this.server.isStopped() || this.server.hasStopped()) {
                    MinecraftServer.LOGGER.warn("Discarding {} pending datapack requests on shutdown", requests.size());
                    return;
                }
                try {
                    requests.removeFirst().run();
                } catch (RuntimeException failure) {
                    MinecraftServer.LOGGER.warn("Failed to apply a deferred datapack change", failure);
                }
            }
        } finally {
            this.draining = null;
            this.reloadBudget = PendingReloads.MAX_REQUESTS;
        }
    }

    public final class PendingReloads {
        private static final int MAX_REQUESTS = 64;
        private final ArrayDeque<Runnable> requests = new ArrayDeque<>();
        private PackRepository view = server.getPackRepository();
        private @Nullable PackRepository lastReload;
        private int revision = this.view.pwt$revision();
        private int scans;
        private @Nullable HashSet<String> edited;

        private PendingReloads(final @Nullable Collection<String> target) {
            if (target != null) this.rebase(target);
        }

        private void rebase(final Collection<String> target) {
            final PackRepository live = server.getPackRepository();
            this.revision = live.pwt$revision();
            if (this.edited == null) {
                this.view = live.pwt$withIds(target);
            } else {
                // Keep explicit edits from discovery callbacks and add any automatically enabled packs.
                final ArrayList<String> merged = new ArrayList<>(this.view.getSelectedIds());
                for (final String id : target) {
                    if (!this.edited.contains(id) && !merged.contains(id)) merged.add(id);
                }
                this.view = live.pwt$withIds(merged);
            }
            this.lastReload = this.view;
        }

        public synchronized PackRepository view() {
            return this.view;
        }

        // A scan is shared by the synchronous query and the eventual owner-side registrar event.
        public PackRepository refresh(final @Nullable Consumer<Map<String, Pack>> reload) {
            // Only scans serialize on this lock. Ordinary queries and edits do not wait for disk I/O.
            synchronized (this.requests) {
                synchronized (this) {
                    this.checkCapacity();
                }
                return this.publish(server.getPackRepository().pwt$scan(), reload);
            }
        }

        private synchronized PackRepository publish(final Map<String, Pack> scanned, final @Nullable Consumer<Map<String, Pack>> reload) {
            final Collection<String> selected = this.view.getSelectedIds();
            final PackRepository preview = server.getPackRepository().pwt$preview(scanned, selected);
            if (reload != null) {
                final Collection<String> disabled;
                if (this.lastReload == null) {
                    disabled = server.getWorldData().getDataConfiguration().dataPacks().getDisabled();
                } else {
                    disabled = new HashSet<>(this.lastReload.getAvailableIds());
                    disabled.removeAll(this.lastReload.getSelectedIds());
                }
                preview.setSelected(net.minecraft.server.commands.ReloadCommand.pwt$select(preview, selected, disabled), false);
            }
            final int expected = this.revision + this.scans;
            this.enqueue(() -> {
                final PackRepository live = server.getPackRepository();
                // A preceding owner callback may have published a newer catalog.
                final Map<String, Pack> current = live.pwt$revision() == expected ? scanned : live.pwt$scan();
                if (reload == null) server.pwt$discoverPacks(current, null);
                else reload.accept(current);
            });
            ++this.scans;
            if (reload != null) this.lastReload = preview;
            return this.view = preview;
        }

        private void checkCapacity() {
            if (!server.isRunning() || this.requests.size() >= reloadBudget) {
                throw new IllegalStateException("Server is stopping or the world batch has too many reload requests");
            }
        }

        private void enqueue(final Runnable request) {
            this.checkCapacity();
            this.requests.addLast(request);
        }

        // Commands return the projected count immediately; replay the edit, not this snapshot, on the owner.
        public synchronized void change(final String id, final List<Pack> selected, final Runnable request) {
            this.enqueue(request);
            if (Thread.currentThread() == server.getRunningThread()) {
                if (this.edited == null) this.edited = new HashSet<>();
                this.edited.add(id);
            }
            this.lastReload = this.view = this.view.pwt$withSelection(selected);
        }
    }

    public void discardPending(final Throwable failure) {
        this.pendingReloads = null;
        if (MultithreadedTracker.enabled) {
            for (final ServerLevel level : this.server.getAllLevels()) level.leaf$asyncTracker.discardPending();
        }
        // Exceptional completion can synchronously wait on another request in the same batch.
        final boolean previous = this.server.pwt$finishingWorldBatch;
        this.server.pwt$finishingWorldBatch = true;
        try {
            for (final ServerLevel level : this.server.getAllLevels()) level.pwt$drainChunkCompletions(false);
        } finally {
            this.server.pwt$finishingWorldBatch = previous;
        }
        if (Thread.interrupted()) {
            failure.addSuppressed(new InterruptedException("Interrupted during parallel world tick failure cleanup"));
        }
    }

    public void finishTick() {
        // Future.get published all requests. Tracker and chunk callbacks may start their own reloads.
        final PendingReloads reloads = this.pendingReloads;
        this.pendingReloads = null;
        if (MultithreadedTracker.enabled) {
            this.server.pwt$finishingWorldBatch = true;
            try {
                for (final ServerLevel level : this.server.getAllLevels()) {
                    level.leaf$asyncTracker.onTickEnd();
                }
            } catch (final Throwable failure) {
                this.discardPending(failure);
                throw failure;
            } finally {
                this.server.pwt$finishingWorldBatch = false;
            }
        }
        this.server.pwt$deliveringChunkCallbacks = true;
        try {
            for (final ServerLevel level : this.server.getAllLevels()) {
                if (this.server.getLevel(level.dimension()) == level) {
                    level.pwt$drainChunkCompletions(true);
                }
            }
        } finally {
            this.server.pwt$deliveringChunkCallbacks = false;
        }
        if (reloads != null) this.drain(reloads.requests);
    }

    public static final class WorldTasks extends FoliaGlobalRegionScheduler {
        private final ArrayList<EntityScheduler> entities = new ArrayList<>();

        public boolean runTasks(final ServerLevel level) {
            try {
                final boolean ranRegions = this.runWorldTick();
                if (this.entities.isEmpty()) return ranRegions;
                for (int i = 0; i < this.entities.size(); ++i) {
                    this.entities.get(i).runWorldTasks(level);
                }
                return true;
            } finally {
                this.entities.clear();
            }
        }
    }

    private static final class WorldTick extends FutureTask<Void> {
        private final ServerLevel level;

        private WorldTick(final ServerLevel level, final Callable<Void> task) {
            super(task);
            this.level = level;
        }
    }

    // Executor submission and Future.get() publish the two non-thread-safe caches together.
    private static void bindChunkCaches(final ServerLevel level) {
        level.getChunkSource().fullChunksNonSync.setThread();
        level.moonrise$getChunkTaskScheduler().chunkHolderManager.chunkHoldersNoSync.setThread();
    }
}
