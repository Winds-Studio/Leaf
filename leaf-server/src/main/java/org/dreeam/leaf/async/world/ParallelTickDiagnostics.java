package org.dreeam.leaf.async.world;

import ca.spottedleaf.moonrise.common.util.TickThread;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import org.apache.commons.lang3.ThreadUtils;
import org.dreeam.leaf.config.modules.async.SparklyPaperParallelWorldTicking;
import org.jspecify.annotations.NullMarked;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.util.function.BiConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;

@NullMarked
public final class ParallelTickDiagnostics {
    private ParallelTickDiagnostics() {}

    public static void dump(final Logger logger, final BiConsumer<ThreadInfo, Logger> dumpThread) {
        if (!SparklyPaperParallelWorldTicking.enabled) {
            return;
        }

        logger.log(Level.SEVERE, "Parallel world ticking thread dump");
        final var threads = ManagementFactory.getThreadMXBean();
        for (final Thread thread : ThreadUtils.getAllThreads()) {
            if (thread instanceof TickThread.ServerLevelTickThread) {
                final ThreadInfo info = threads.getThreadInfo(thread.threadId(), Integer.MAX_VALUE);
                if (info != null) {
                    dumpThread.accept(info, logger);
                }
            }
        }
        logger.log(Level.SEVERE, "------------------------------");
    }

    public static String describe(final MinecraftServer server, final boolean hardThrow) {
        final var thread = TickThread.currentServerLevelTickThread();
        final String level = thread == null ? "" : "; Currently ticking level: "
            + (thread.currentTickingServerLevel == null ? "null" : thread.currentTickingServerLevel.getWorld().getName());
        return "Is tick thread? " + TickThread.isTickThread() + "; Is server level tick thread? " + (thread != null) + level
            + "; Is iterating over levels? " + server.isIteratingOverLevels + "; Are we going to hard throw? " + hardThrow;
    }

    public static boolean traceContainers() {
        return SparklyPaperParallelWorldTicking.enabled && SparklyPaperParallelWorldTicking.logContainerCreationStacktraces;
    }

    public static void logContainerClose(final ServerPlayer player) {
        if (traceContainers()) {
            MinecraftServer.LOGGER.warn("Closing {} inventory that was created at", player.getBukkitEntity().getName(), player.containerMenu.containerCreationStacktrace);
        }
    }

    public static boolean checkContainerWorld(final BaseContainerBlockEntity container, final Player player) {
        if (!SparklyPaperParallelWorldTicking.enabled || !(player instanceof ServerPlayer serverPlayer) || container.getLevel() == serverPlayer.level()) {
            return true;
        }
        final var pos = container.getBlockPos();
        MinecraftServer.LOGGER.warn("Player {} ({}) attempted to open a BlockEntity @ {} {}, {}, {} while they were in a different world {} than the block themselves!",
            serverPlayer.getScoreboardName(), serverPlayer.getStringUUID(), container.getLevel().getWorld().getName(),
            pos.getX(), pos.getY(), pos.getZ(), serverPlayer.level().getWorld().getName());
        return false;
    }
}
