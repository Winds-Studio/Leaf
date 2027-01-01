package org.dreeam.leaf.async.world;

import ca.spottedleaf.moonrise.common.util.TickThread;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Redstone;
import net.minecraft.world.phys.shapes.Shapes;
import org.bukkit.Bukkit;
import org.bukkit.block.Biome;
import org.bukkit.block.data.BlockData;
import org.bukkit.craftbukkit.block.CraftBlock;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.craftbukkit.util.CraftVoxelShape;
import org.bukkit.entity.Player;
import org.bukkit.util.VoxelShape;
import org.dreeam.leaf.config.modules.async.SparklyPaperParallelWorldTicking;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

@NullMarked
public final class ParallelBlockAccess {
    public static final String STRICT_READ = "PWT: Async unsafe block read (strict mode): ";

    private ParallelBlockAccess() {}

    // Strict failures must propagate, so check before entering any fallback handler.
    public static void checkRead(final CraftBlock block, final String reason) {
        if (SparklyPaperParallelWorldTicking.asyncUnsafeReadHandling == UnsafeReadPolicy.STRICT
            && block.getLevel() instanceof ServerLevel level) {
            TickThread.ensureTickThread(level, block.getPosition(), reason);
        }
    }

    public static void logReadFailure(final CraftBlock block, final String method, final Exception cause) {
        if (cause instanceof net.minecraft.server.level.ServerChunkCache.CrossWorldChunkLoadException blocked) {
            throw blocked;
        }
        final String suffix = block.getLevel() instanceof ServerLevel ? "" : " (Not a ServerLevel)";
        Bukkit.getLogger().log(java.util.logging.Level.SEVERE, "PWT: Direct access failed for " + method + suffix, cause);
    }

    public static BlockState getBlockState(final CraftBlock block) {
        checkRead(block, STRICT_READ + "getBlockState");
        try {
            return block.getLevel().getBlockState(block.getPosition());
        } catch (Exception e) {
            logReadFailure(block, "getBlockState", e);
            return Blocks.AIR.defaultBlockState();
        }
    }

    public static byte getLightLevel(final CraftBlock block) {
        checkRead(block, STRICT_READ + "getLightLevel");
        try {
            if (block.getLevel() instanceof Level level) {
                return (byte) level.getMaxLocalRawBrightness(block.getPosition());
            }
            Bukkit.getLogger().warning("PWT: getLightLevel called on non-Level - returning 0");
        } catch (Exception e) {
            logReadFailure(block, "getLightLevel", e);
        }
        return 0;
    }

    public static byte getLightFrom(final CraftBlock block, final LightLayer layer) {
        final boolean sky = layer == LightLayer.SKY;
        checkRead(block, sky ? STRICT_READ + "getLightFromSky" : STRICT_READ + "getLightFromBlocks");
        try {
            return (byte) block.getLevel().getBrightness(layer, block.getPosition());
        } catch (Exception e) {
            logReadFailure(block, sky ? "getLightFromSky" : "getLightFromBlocks", e);
            return 0;
        }
    }

    public static Biome getBiome(final CraftBlock block, final boolean computed) {
        checkRead(block, computed ? STRICT_READ + "getComputedBiome" : STRICT_READ + "getBiome");
        try {
            return computed
                ? block.getWorld().getComputedBiome(block.getX(), block.getY(), block.getZ())
                : block.getWorld().getBiome(block.getX(), block.getY(), block.getZ());
        } catch (Exception e) {
            logReadFailure(block, computed ? "getComputedBiome" : "getBiome", e);
            return Biome.PLAINS;
        }
    }

    public static boolean isBlockPowered(final CraftBlock block) {
        checkRead(block, STRICT_READ + "isBlockPowered");
        try {
            if (block.getLevel() instanceof Level level) {
                return level.getDirectSignalTo(block.getPosition()) > Redstone.SIGNAL_MIN;
            }
            Bukkit.getLogger().warning("PWT: isBlockPowered called on non-Level - returning false");
        } catch (Exception e) {
            logReadFailure(block, "isBlockPowered", e);
        }
        return false;
    }

    public static boolean isBlockIndirectlyPowered(final CraftBlock block) {
        checkRead(block, STRICT_READ + "isBlockIndirectlyPowered");
        try {
            if (block.getLevel() instanceof Level level) {
                return level.hasNeighborSignal(block.getPosition());
            }
            Bukkit.getLogger().warning("PWT: isBlockIndirectlyPowered called on non-Level - returning false");
        } catch (Exception e) {
            logReadFailure(block, "isBlockIndirectlyPowered", e);
        }
        return false;
    }

    public static boolean isBlockFacePowered(final CraftBlock block, final Direction direction) {
        checkRead(block, STRICT_READ + "isBlockFacePowered");
        try {
            if (block.getLevel() instanceof Level level) {
                return level.hasSignal(block.getPosition(), direction);
            }
            Bukkit.getLogger().warning("PWT: isBlockFacePowered called on non-Level - returning false");
        } catch (Exception e) {
            logReadFailure(block, "isBlockFacePowered", e);
        }
        return false;
    }

    public static float getBreakSpeed(final CraftBlock block, final Player player) {
        checkRead(block, STRICT_READ + "getBreakSpeed");
        try {
            return block.getBlockState().getDestroyProgress(((CraftPlayer) player).getHandle(), block.getLevel(), block.getPosition());
        } catch (Exception e) {
            logReadFailure(block, "getBreakSpeed", e);
            return 0.0F;
        }
    }

    public static boolean isPassable(final CraftBlock block) {
        checkRead(block, STRICT_READ + "isPassable");
        try {
            return block.getBlockState().getCollisionShape(block.getLevel(), block.getPosition()).isEmpty();
        } catch (Exception e) {
            logReadFailure(block, "isPassable", e);
            return true;
        }
    }

    public static VoxelShape getCollisionShape(final CraftBlock block) {
        checkRead(block, STRICT_READ + "getCollisionShape");
        try {
            return new CraftVoxelShape(block.getBlockState().getCollisionShape(block.getLevel(), block.getPosition()));
        } catch (Exception e) {
            logReadFailure(block, "getCollisionShape", e);
            return new CraftVoxelShape(Shapes.empty());
        }
    }

    public static boolean canPlace(final CraftBlock block, final BlockData data) {
        checkRead(block, STRICT_READ + "canPlace");
        try {
            return ((CraftBlockData) data).getState().canSurvive(block.getLevel(), block.getPosition());
        } catch (Exception e) {
            logReadFailure(block, "canPlace", e);
            return false;
        }
    }

    public static void checkWrite(final LevelAccessor level, final BlockPos position) {
        if (SparklyPaperParallelWorldTicking.enabled && level instanceof ServerLevel world) {
            TickThread.ensureTickThread(world, position, "Cannot modify world asynchronously");
        }
    }

    public static @Nullable ServerLevel checkWorldWrite(final CraftBlock block, final String operation, final String reason) {
        if (!(block.getLevel() instanceof ServerLevel level)) {
            Bukkit.getLogger().warning("PWT: Attempted " + operation + " on non-ServerLevel - safety not guaranteed.");
            return null;
        }
        TickThread.ensureTickThread(level, block.getPosition(), reason);
        return level;
    }

    public static @Nullable ServerLevel getLevelForTick(final CraftBlock block, final String operation, final String reason) {
        return SparklyPaperParallelWorldTicking.enabled ? checkWorldWrite(block, operation, reason) : block.getLevel().getMinecraftWorld();
    }
}
