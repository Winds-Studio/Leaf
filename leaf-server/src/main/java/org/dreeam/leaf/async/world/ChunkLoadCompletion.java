package org.dreeam.leaf.async.world;

import ca.spottedleaf.moonrise.common.util.TickThread;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.ChunkHolderManager;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.ChunkTaskScheduler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.dreeam.leaf.config.modules.async.SparklyPaperParallelWorldTicking;

import java.util.function.Consumer;

public final class ChunkLoadCompletion {
    private ChunkLoadCompletion() {}

    public static void complete(final ServerLevel world,
                                final ChunkHolderManager manager,
                                final Consumer<? super LevelChunk> callback,
                                final LevelChunk chunk, final long chunkKey, final int minLevel, final Long chunkReference) {
        if (SparklyPaperParallelWorldTicking.enabled
            && callback instanceof ServerLevel.PwtChunkCallback<?> request
            && TickThread.isServerLevelTickThread() && !request.pwt$canCompleteInline()) {
            world.pwt$deferChunkCompletion(deliver -> finish(manager, callback, chunk, chunkKey, minLevel, chunkReference, deliver));
            return;
        }
        finish(manager, callback, chunk, chunkKey, minLevel, chunkReference, true);
    }

    private static void finish(final ChunkHolderManager manager,
                               final Consumer<? super LevelChunk> callback,
                               final LevelChunk chunk, final long chunkKey, final int minLevel, final Long chunkReference,
                               final boolean deliver) {
        try {
            if (!deliver) {
                ((ServerLevel.PwtChunkCallback<?>) callback).pwt$discard();
            } else if (callback != null) {
                manager.pwt$acceptChunkCallback(callback, chunk);
            }
        } finally {
            if (chunkReference != null) {
                manager.removeTicketAtLevel(ChunkTaskScheduler.CHUNK_LOAD, chunkKey, minLevel, chunkReference);
            }
        }
    }
}
