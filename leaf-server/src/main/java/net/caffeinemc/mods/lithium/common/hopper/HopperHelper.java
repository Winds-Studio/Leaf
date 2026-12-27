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
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;
import net.caffeinemc.mods.lithium.common.util.DirectionConstants;
import net.caffeinemc.mods.lithium.common.world.WorldHelper;

import java.util.Map;

public class HopperHelper {

    public static boolean tryMoveItems(Container to, ItemStack stack, @Nullable Direction fromDirection, int amount) {
        final int limit = Math.min(amount, stack.getCount());
        final ItemStack transferChecker = to.lithium$itemInsertionTestRequiresStackSize1() ? stack.copyWithCount(1) : stack;
        final WorldlyContainer sided = to instanceof WorldlyContainer worldly ? worldly : null;
        final int[] slots = sided != null && fromDirection != null ? sided.getSlotsForFace(fromDirection) : null;
        final int size = slots != null ? slots.length : to.getContainerSize();
        int remaining = limit;
        for (int i = 0; i < size && remaining > 0; i++) {
            final int slot = slots != null ? slots[i] : i;
            final ItemStack current = to.getItem(slot);
            if (!to.canPlaceItem(slot, transferChecker) || (sided != null && !sided.canPlaceItemThroughFace(slot, transferChecker, fromDirection))) {
                continue;
            }
            final int count = Math.min(remaining, to.getMaxStackSize(stack) - current.getCount());
            if (count <= 0) {
                continue;
            }
            if (current.isEmpty()) {
                to.setItem(slot, stack.split(count));
            } else if (ItemStack.isSameItemSameComponents(current, stack)) {
                stack.shrink(count);
                current.grow(count);
            } else {
                continue;
            }
            remaining -= count;
        }
        return remaining < limit;
    }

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

    public static void updateHopperOnUpdateSuppression(Level level, BlockPos pos, LevelChunk worldChunk, boolean inventoryChange) {
        //Small performance improvement when getting block entities within the same chunk.
        Map<BlockPos, BlockEntity> blockEntities = WorldHelper.areNeighborsWithinSameChunk(pos) ? worldChunk.getBlockEntities() : null;
        if (blockEntities != null && blockEntities.isEmpty()) {
            return;
        }
        for (Direction direction : DirectionConstants.ALL) {
            // Paper only filters occluding blocks on the output side, never above a hopper.
            if (!inventoryChange && direction == Direction.DOWN) {
                continue;
            }
            BlockPos offsetPos = pos.relative(direction);
            BlockEntity hopper = blockEntities != null ? blockEntities.get(offsetPos) : level.lithium$getLoadedExistingBlockEntity(offsetPos);
            if (hopper instanceof HopperBlockEntity hopperBlockEntity) {
                hopperBlockEntity.lithium$invalidateCacheOnNeighborUpdate(direction.getOpposite());
            }
        }
    }
}
