package org.dreeam.leaf.async.world;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PortalProcessor;
import net.minecraft.world.level.Level;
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

        final PortalProcessor portal = source.portalProcess;
        portal.setParallelAsScheduled();
        final PendingTeleport request = new PendingTeleport(
            source.getId(), level.dimension(), portal, portal.getParallelTeleportId(), portal.getEntryPosition().immutable()
        );
        if (!source.getBukkitEntity().taskScheduler.schedule(request, request::finish, 0)) {
            request.finish(source);
        }
        return null;
    }

    // Bukkit can replace a transition or start a nested teleport with the same cause.
    public static @Nullable TeleportGuard beforeTeleport(final Entity entity, final TeleportTransition transition) {
        final PortalProcessor portal = entity.portalProcess;
        if (portal == null || !portal.isParallelTeleportPending()) {
            return null;
        }
        final BlockPos deferredEntry = portal.parallelDestination == transition ? portal.getEntryPosition().immutable() : null;
        return new TeleportGuard(portal, portal.getParallelTeleportId(), deferredEntry);
    }

    public record TeleportGuard(PortalProcessor portal, int requestId, @Nullable BlockPos deferredEntry) {
        private boolean isPending() {
            return this.portal.getParallelTeleportId() == this.requestId && this.portal.isParallelTeleportPending();
        }

        public boolean isStale(final Entity entity) {
            return this.deferredEntry != null && (entity.portalProcess != this.portal || !this.isPending()
                || !this.deferredEntry.equals(this.portal.getEntryPosition()) || !entity.valid || !entity.canUsePortal(false));
        }

        public void onSuccess() {
            if (this.deferredEntry == null && this.isPending()) {
                this.portal.confirmParallelAsHandled();
            }
        }
    }

    // A dimension transfer can forward both the scheduler and the processor to a different entity.
    private record PendingTeleport(
        int entityId, ResourceKey<Level> dimension, PortalProcessor portal, int requestId, BlockPos entry
    ) implements Consumer<Entity> {
        @Override
        public void accept(final Entity entity) {
            try {
                if (!(entity.level() instanceof ServerLevel current) || !this.isCurrent(entity, current)) {
                    return;
                }
                final TeleportTransition destination = this.portal.getPortalDestination(current, entity);
                // Portal events may move the entity or start another request on the same processor.
                if (destination != null && this.isCurrent(entity, current)) {
                    this.portal.parallelDestination = destination;
                    entity.teleportToPortalDestination(current, destination);
                }
            } finally {
                this.finish(entity);
            }
        }

        private boolean isCurrent(final Entity entity, final ServerLevel current) {
            return entity.portalProcess == this.portal && this.portal.getParallelTeleportId() == this.requestId
                && this.portal.isParallelTeleportPending() && this.entry.equals(this.portal.getEntryPosition())
                && entity.getId() == this.entityId && entity.level() == current && current.getServer().getLevel(this.dimension) == current
                && entity.valid && entity.isAlive() && entity.canUsePortal(false);
        }

        private void finish(final Entity entity) {
            if (this.portal.getParallelTeleportId() != this.requestId) {
                return;
            }
            this.portal.parallelDestination = null;
            if (this.portal.isParallelCancelledByPlugin()) {
                if (entity.portalProcess == this.portal) {
                    entity.portalProcess = null;
                }
            } else if (this.portal.isParallelTeleportPending()) {
                this.portal.confirmParallelAsHandled();
            }
        }
    }
}
