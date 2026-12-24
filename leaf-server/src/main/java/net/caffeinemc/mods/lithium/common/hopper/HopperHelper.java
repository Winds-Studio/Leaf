/*
 * This file is part of Lithium
 *
 * Lithium is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Lithium is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Lithium. If not, see <https://www.gnu.org/licenses/>.
 */

package net.caffeinemc.mods.lithium.common.hopper;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;
import net.caffeinemc.mods.lithium.common.util.DirectionConstants;
import net.caffeinemc.mods.lithium.common.world.WorldHelper;

import java.util.Map;

public class HopperHelper {

    public static boolean tryMoveSingleItem(Container to, ItemStack stack, @Nullable Direction fromDirection) {
        ItemStack transferChecker;
        if (to.lithium$itemInsertionTestRequiresStackSize1()) {
            transferChecker = stack.copy();
            transferChecker.setCount(1);
        } else {
            transferChecker = stack;
        }

        WorldlyContainer toSided = to instanceof WorldlyContainer ? ((WorldlyContainer) to) : null;
        if (toSided != null && fromDirection != null) {
            int[] slots = toSided.getSlotsForFace(fromDirection);

            for (int slotIndex = 0; slotIndex < slots.length; ++slotIndex) {
                if (tryMoveSingleItem(to, toSided, stack, transferChecker, slots[slotIndex], fromDirection)) {
                    return true; //caller needs to take the item from the original inventory and call to.markDirty()
                }
            }
        } else {
            int j = to.getContainerSize();
            for (int slot = 0; slot < j; ++slot) {
                if (tryMoveSingleItem(to, toSided, stack, transferChecker, slot, fromDirection)) {
                    return true; //caller needs to take the item from the original inventory and call to.markDirty()
                }
            }
        }
        return false;
    }

    public static boolean tryMoveSingleItem(Container to, @Nullable WorldlyContainer toSided, ItemStack transferStack, ItemStack transferChecker, int targetSlot, @Nullable Direction fromDirection) {
        ItemStack toStack = to.getItem(targetSlot);
        if (to.canPlaceItem(targetSlot, transferChecker) && (toSided == null || toSided.canPlaceItemThroughFace(targetSlot, transferChecker, fromDirection))) {
            int toCount;
            if (toStack.isEmpty()) {
                ItemStack singleItem = transferStack.split(1);
                to.setItem(targetSlot, singleItem);
                return true; //caller needs to call to.markDirty()
            } else if (toStack.getMaxStackSize() > (toCount = toStack.getCount()) && to.getMaxStackSize() > toCount && ItemStack.isSameItemSameComponents(toStack, transferStack)) {
                transferStack.shrink(1);
                toStack.grow(1);
                return true; //caller needs to call to.markDirty()
            }
        }
        return false;
    }

    // Leaf start - Respect hopper-amount in cached transfers
    /** Moves up to amount items, visiting each eligible destination slot at most once. */
    public static int tryMoveItems(Container to, ItemStack stack, @Nullable Direction fromDirection, int amount) {
        final int limit = Math.min(amount, stack.getCount());
        if (limit <= 0) {
            return 0;
        }
        if (limit == 1) {
            return tryMoveSingleItem(to, stack, fromDirection) ? 1 : 0;
        }
        return tryMoveBulkItems(to, stack, fromDirection, limit);
    }

    private static int tryMoveBulkItems(Container to, ItemStack stack, @Nullable Direction fromDirection, int limit) {
        // Preserve Lithium's insertion-check contract without copying the source stack for ordinary containers.
        final ItemStack transferChecker = to.lithium$itemInsertionTestRequiresStackSize1() ? stack.copyWithCount(1) : stack;
        final WorldlyContainer sided = to instanceof WorldlyContainer worldly ? worldly : null;
        final int[] slots = sided != null && fromDirection != null ? sided.getSlotsForFace(fromDirection) : null;
        final int size = slots != null ? slots.length : to.getContainerSize();
        int remaining = limit;
        for (int i = 0; i < size && remaining > 0 && !stack.isEmpty(); ++i) {
            final int slot = slots != null ? slots[i] : i;
            remaining -= tryMoveItems(to, sided, stack, transferChecker, slot, fromDirection, remaining);
        }
        return limit - remaining;
    }

    private static int tryMoveItems(Container to, @Nullable WorldlyContainer sided, ItemStack stack, ItemStack transferChecker,
                                    int slot, @Nullable Direction fromDirection, int remaining) {
        final ItemStack destinationStack = to.getItem(slot);
        final boolean empty = destinationStack.isEmpty();
        if (!empty && !ItemStack.isSameItemSameComponents(destinationStack, stack)) {
            return 0;
        }
        final int space = to.getMaxStackSize(stack) - destinationStack.getCount();
        final int count = Math.min(Math.min(remaining, space), stack.getCount());
        if (count <= 0 || !to.canPlaceItem(slot, transferChecker) ||
            (sided != null && !sided.canPlaceItemThroughFace(slot, transferChecker, fromDirection))) {
            return 0;
        }
        if (empty) {
            to.setItem(slot, stack.split(count));
        } else {
            stack.shrink(count);
            destinationStack.grow(count);
        }
        return count;
    }
    // Leaf end - Respect hopper-amount in cached transfers

    private static int calculateReducedSignalStrength(float contentWeight, int inventorySize, int inventoryMaxCountPerStack, int numOccupiedSlots, int itemStackCount, int itemStackMaxCount) {
        //contentWeight adaption can include rounding error for non-power of 2 max stack sizes, which do not exist in vanilla anyways
        int maxStackSize = Math.min(inventoryMaxCountPerStack, itemStackMaxCount);
        int newNumOccupiedSlots = numOccupiedSlots - (itemStackCount == 1 ? 1 : 0);
        float newContentWeight = contentWeight - (1f / (float) maxStackSize);
        newContentWeight /= (float) inventorySize;
        return Mth.floor(newContentWeight * 14.0F) + (newNumOccupiedSlots > 0 ? 1 : 0);
    }

    public static ComparatorUpdatePattern determineComparatorUpdatePattern(Container from, LithiumStackList fromStackList) {
        if ((from instanceof HopperBlockEntity) || !(from instanceof BaseContainerBlockEntity)) {
            return ComparatorUpdatePattern.NO_UPDATE;
        }
        //calculate the signal strength of the inventory, but also keep the content weight variable
        float contentWeight = 0f;
        int numOccupiedSlots = 0;

        // Leaf start - cache method call results to avoid repeated interface dispatch
        int containerSize = from.getContainerSize();
        int containerMaxStackSize = from.getMaxStackSize();

        for (int j = 0; j < containerSize; ++j) {
            // Leaf end - cache method call results to avoid repeated interface dispatch
            ItemStack itemStack = from.getItem(j);
            if (!itemStack.isEmpty()) {
                int maxStackSize = Math.min(containerMaxStackSize, itemStack.getMaxStackSize()); // Leaf - cache method call results to avoid repeated interface dispatch
                contentWeight += itemStack.getCount() / (float) maxStackSize;
                ++numOccupiedSlots;
            }
        }
        float f = contentWeight;
        f /= (float) containerSize; // Leaf - cache method call results to avoid repeated interface dispatch
        int originalSignalStrength = Mth.floor(f * 14.0F) + (numOccupiedSlots > 0 ? 1 : 0);


        ComparatorUpdatePattern updatePattern = ComparatorUpdatePattern.NO_UPDATE;
        //check the signal strength change when failing to extract from each slot
        int[] availableSlots = from instanceof WorldlyContainer ? ((WorldlyContainer) from).getSlotsForFace(Direction.DOWN) : null;
        WorldlyContainer sidedInventory = from instanceof WorldlyContainer ? (WorldlyContainer) from : null;
        int fromSize = availableSlots != null ? availableSlots.length : containerSize; // Leaf - cache method call results to avoid repeated interface dispatch
        for (int i = 0; i < fromSize; i++) {
            int fromSlot = availableSlots != null ? availableSlots[i] : i;
            ItemStack itemStack = fromStackList.get(fromSlot);
            if (!itemStack.isEmpty() && (sidedInventory == null || sidedInventory.canTakeItemThroughFace(fromSlot, itemStack, Direction.DOWN))) {
                int newSignalStrength = calculateReducedSignalStrength(contentWeight, containerSize, containerMaxStackSize, numOccupiedSlots, itemStack.getCount(), itemStack.getMaxStackSize()); // Leaf - cache method call results to avoid repeated interface dispatch
                if (newSignalStrength != originalSignalStrength) {
                    updatePattern = updatePattern.thenDecrementUpdateIncrementUpdate();
                } else {
                    updatePattern = updatePattern.thenUpdate();
                }
                if (!updatePattern.isChainable()) {
                    break; //if the pattern is indistinguishable from all extensions of the pattern, stop iterating
                }
            }
        }
        return updatePattern;
    }

    public static Container replaceDoubleInventory(Container blockInventory) {
        if (blockInventory instanceof CompoundContainer doubleInventory) {
            doubleInventory = LithiumDoubleInventory.getLithiumInventory(doubleInventory);
            if (doubleInventory != null) {
                return doubleInventory;
            }
        }
        return blockInventory;
    }

    public static void updateHopperOnUpdateSuppression(Level level, BlockPos pos, int flags, LevelChunk worldChunk, boolean stateChange) {
        if ((flags & Block.UPDATE_NEIGHBORS) == 0 && stateChange) {
            //No block updates were sent. We need to update nearby hoppers to avoid outdated inventory caches being used

            //Small performance improvement when getting block entities within the same chunk.
            Map<BlockPos, BlockEntity> blockEntities = WorldHelper.areNeighborsWithinSameChunk(pos) ? worldChunk.getBlockEntities() : null;
            if (blockEntities == null || !blockEntities.isEmpty()) {
                for (Direction direction : DirectionConstants.ALL) {
                    BlockPos offsetPos = pos.relative(direction);
                    //Directly get the block entity instead of getting the block state first. Maybe that is faster, maybe not.
                    BlockEntity hopper = blockEntities != null ? blockEntities.get(offsetPos) : level.lithium$getLoadedExistingBlockEntity(offsetPos);
                    if (hopper instanceof HopperBlockEntity hopperBlockEntity) {
                        hopperBlockEntity.lithium$invalidateCacheOnNeighborUpdate(direction == Direction.DOWN);
                    }
                }
            }
        }
    }
}
