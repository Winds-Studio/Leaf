package org.dreeam.leaf.async.world;

import ca.spottedleaf.moonrise.common.util.TickThread;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.dreeam.leaf.config.modules.async.SparklyPaperParallelWorldTicking;
import org.jspecify.annotations.NullMarked;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

@NullMarked
public final class ParallelWorldTicker {
    private static final Comparator<ServerLevel> HEAVIEST_FIRST = (a, b) -> Long.compare(b.pwt$lastTickNanos, a.pwt$lastTickNanos);

    private final MinecraftServer server;
    private final BiConsumer<ServerLevel, BooleanSupplier> tickLevel;
    private final ArrayList<ServerLevel> submitOrder = new ArrayList<>();
    private final ArrayList<Future<ServerLevel>> pendingTicks = new ArrayList<>();

    public ParallelWorldTicker(final MinecraftServer server, final BiConsumer<ServerLevel, BooleanSupplier> tickLevel) {
        this.server = server;
        this.tickLevel = tickLevel;
    }

    public Iterable<ServerLevel> levelsToTick() {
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
        this.server.serverLevelTickingSemaphore.acquire();
        try {
            this.pendingTicks.add(level.tickExecutor.submit(() -> {
                try {
                    bindChunkCaches(level);
                    final var thread = (TickThread.ServerLevelTickThread) Thread.currentThread();
                    thread.currentTickingServerLevel = level;
                    thread.skipHopperEvents = skipHopperEvents;
                    this.tickLevel.accept(level, haveTime);
                    return level;
                } finally {
                    final var thread = TickThread.currentServerLevelTickThread();
                    if (thread != null) {
                        thread.currentTickingServerLevel = null;
                    }
                    this.server.serverLevelTickingSemaphore.release();
                }
            }));
        } catch (RejectedExecutionException rejected) {
            this.server.serverLevelTickingSemaphore.release();
            throw rejected;
        }
    }

    public void awaitCompletion() throws InterruptedException, ExecutionException {
        for (int i = 0; i < this.pendingTicks.size(); ++i) {
            bindChunkCaches(this.pendingTicks.get(i).get());
        }
    }

    public void clear() {
        this.pendingTicks.clear();
        this.submitOrder.clear();
    }

    // Executor submission and Future.get() publish the two non-thread-safe caches together.
    private static void bindChunkCaches(final ServerLevel level) {
        level.getChunkSource().fullChunksNonSync.setThread();
        level.moonrise$getChunkTaskScheduler().chunkHolderManager.chunkHoldersNoSync.setThread();
    }
}
