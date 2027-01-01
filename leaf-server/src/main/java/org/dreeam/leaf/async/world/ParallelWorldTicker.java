package org.dreeam.leaf.async.world;

import ca.spottedleaf.moonrise.common.util.TickThread;
import io.papermc.paper.threadedregions.EntityScheduler;
import io.papermc.paper.threadedregions.scheduler.FoliaGlobalRegionScheduler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.repository.Pack;
import org.dreeam.leaf.config.modules.async.MultithreadedTracker;
import org.dreeam.leaf.config.modules.async.SparklyPaperParallelWorldTicking;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

@NullMarked
public final class ParallelWorldTicker implements AutoCloseable {
    private static final Comparator<ServerLevel> HEAVIEST_FIRST = (a, b) -> Long.compare(b.pwt$lastTickNanos, a.pwt$lastTickNanos);

    private final MinecraftServer server;
    private final BiConsumer<ServerLevel, BooleanSupplier> tickLevel;
    private final ArrayList<ServerLevel> submitOrder = new ArrayList<>();
    private final ArrayList<WorldTick> pendingTicks = new ArrayList<>();
    private final ArrayList<EntityScheduler> deferredEntities = new ArrayList<>();
    private @Nullable PendingReloads pendingReloads;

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

    public synchronized PendingReloads pendingReloads() {
        if (this.pendingReloads == null) this.pendingReloads = new PendingReloads(this.server);
        return this.pendingReloads;
    }

    public static final class PendingReloads {
        private static final int MAX_REQUESTS = 64;
        private final MinecraftServer server;
        private final ArrayDeque<Runnable> requests = new ArrayDeque<>();
        private @Nullable List<Pack> selected;

        private PendingReloads(final MinecraftServer server) {
            this.server = server;
        }

        public synchronized Collection<Pack> selected() {
            return this.selected == null ? this.server.getPackRepository().getSelectedPacks() : this.selected;
        }

        public synchronized void enqueue(final Runnable request) {
            if (!this.server.isRunning() || this.requests.size() >= MAX_REQUESTS) {
                throw new IllegalStateException("Server is stopping or the world batch has too many reload requests");
            }
            this.requests.addLast(request);
        }

        // Commands return the projected count immediately; replay the edit, not this snapshot, on the owner.
        public synchronized void change(final List<Pack> selected, final Runnable request) {
            this.enqueue(request);
            this.selected = List.copyOf(selected);
        }

        private void drain() {
            while (!this.requests.isEmpty()) {
                if (!this.server.isRunning() || this.server.hasStopped()) {
                    MinecraftServer.LOGGER.warn("Discarding {} pending datapack requests on shutdown", this.requests.size());
                    return;
                }
                try {
                    this.requests.removeFirst().run();
                } catch (RuntimeException failure) {
                    MinecraftServer.LOGGER.warn("Failed to apply a deferred datapack change", failure);
                }
            }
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
        // Future.get published all world requests. Reentrant reloads belong to the next batch.
        final PendingReloads reloads = this.pendingReloads;
        this.pendingReloads = null;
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
        if (reloads != null) reloads.drain();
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
