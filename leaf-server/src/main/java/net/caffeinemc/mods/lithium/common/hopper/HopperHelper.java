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

    public static ComparatorUpdatePattern determineComparatorUpdatePattern(Container from, LithiumStackList fromStackList,
                                                                            @Nullable CompoundContainer parentInventory,
                                                                            @Nullable LithiumDoubleStackList parentStackList, int slotOffset) {
        if ((parentInventory == null) != (parentStackList == null) || (slotOffset != 0 && parentInventory == null)) {
            throw new IllegalArgumentException();
        }
        if (from instanceof HopperBlockEntity || !(from instanceof BaseContainerBlockEntity)) {
            return ComparatorUpdatePattern.NO_UPDATE;
        }

        Container measuredContainer = parentInventory != null ? parentInventory : from;
        LithiumStackList measuredStackList = parentStackList != null ? parentStackList : fromStackList;
        int containerSize = measuredContainer.getContainerSize();
        int inventoryEnd = slotOffset + from.getContainerSize();
        WorldlyContainer sidedInventory = from instanceof WorldlyContainer sided ? sided : null;
        int[] availableSlots = sidedInventory != null ? sidedInventory.getSlotsForFace(Direction.DOWN) : null;

        // Sum in comparator order, including the other chest half and slots not exposed to the hopper.
        float weightSum = 0.0F;
        float minReducedWeightSum = Float.MAX_VALUE;
        float firstSlotReducedWeightSum = 0.0F;
        int firstExtractable = Integer.MAX_VALUE;
        for (int i = 0; i < containerSize; i++) {
            ItemStack stack = measuredStackList.get(i);
            if (stack.isEmpty()) {
                continue;
            }

            int limit = measuredContainer.getMaxStackSize(stack);
            int count = stack.getCount();
            float weight = Math.min(1.0F, (float) count / limit);
            int slot = i - slotOffset;
            int order = slot >= 0 && i < inventoryEnd ? getExtractionOrder(slot, availableSlots) : -1;
            if (order >= 0 && canTakeItem(stack, from, slot, sidedInventory)) {
                // Subtracting 1 / limit from the final sum can cross a signal threshold due to rounding.
                float reduced = count == 1 ? weightSum : weightSum + Math.min(1.0F, (float) (count - 1) / limit);
                minReducedWeightSum = Math.min(minReducedWeightSum + weight, reduced);
                if (order < firstExtractable) {
                    firstSlotReducedWeightSum = reduced;
                    firstExtractable = order;
                } else {
                    firstSlotReducedWeightSum += weight;
                }
            } else {
                firstSlotReducedWeightSum += weight;
                minReducedWeightSum += weight;
            }
            weightSum += weight;
        }
        if (firstExtractable == Integer.MAX_VALUE) {
            return ComparatorUpdatePattern.NO_UPDATE;
        }

        int signalStrength = Mth.lerpDiscrete(weightSum / containerSize, 0, 15);
        int reducedSignalStrength = Mth.lerpDiscrete(minReducedWeightSum / containerSize, 0, 15);
        if (reducedSignalStrength == signalStrength) {
            return ComparatorUpdatePattern.UPDATE;
        }
        int firstSlotReducedSignalStrength = Mth.lerpDiscrete(firstSlotReducedWeightSum / containerSize, 0, 15);
        return firstSlotReducedSignalStrength == reducedSignalStrength
            ? ComparatorUpdatePattern.DECREMENT_UPDATE_INCREMENT_UPDATE
            : ComparatorUpdatePattern.UPDATE_DECREMENT_UPDATE_INCREMENT_UPDATE;
    }

    private static int getExtractionOrder(int slot, int @Nullable [] availableSlots) {
        if (availableSlots == null || (slot < availableSlots.length && availableSlots[slot] == slot)) {
            return slot;
        }
        return org.apache.commons.lang3.ArrayUtils.indexOf(availableSlots, slot);
    }

    private static boolean canTakeItem(ItemStack itemStack, Container measuredContainer, int fromSlot, @Nullable WorldlyContainer sidedInventory) {
        return sidedInventory == null || sidedInventory.canTakeItemThroughFace(fromSlot, itemStack, Direction.DOWN);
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
