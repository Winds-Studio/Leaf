package org.dreeam.leaf.async.world;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PortalProcessor;
import net.minecraft.world.level.portal.TeleportTransition;
import org.dreeam.leaf.config.modules.async.SparklyPaperParallelWorldTicking;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

@NullMarked
public final class ParallelPortal {
    private ParallelPortal() {}

    /** Returns the synchronous destination, or null if the portal has no destination or the teleport was deferred. */
    public static @Nullable TeleportTransition destinationOrSchedule(final Entity source, final ServerLevel level) {
        if (!SparklyPaperParallelWorldTicking.enabled) {
            return source.portalProcess.getPortalDestination(level, source);
        }

        source.portalProcess.setParallelAsScheduled();
        source.getBukkitEntity().taskScheduler.schedule(entity -> {
            final PortalProcessor portal = entity.portalProcess;
            if (portal == null) {
                return;
            }
            if (portal.isParallelCancelledByPlugin()) {
                entity.portalProcess = null;
                return;
            }

            final TeleportTransition destination = portal.getPortalDestination(level, entity);
            // The scheduler can supply a replacement entity, but canTeleport checks the original.
            if (destination != null && canTeleport(source, level, destination.newLevel())) {
                entity.teleport(destination);
            }
            if (entity.portalProcess != null) {
                entity.portalProcess.confirmParallelAsHandled();
            }
        }, null, 0);
        return null;
    }

    public static boolean canTeleport(final Entity source, final ServerLevel from, final ServerLevel to) {
        return from.isAllowedToEnterPortal(to) && (to.dimension() == from.dimension() || source.canTeleport(from, to));
    }
}
