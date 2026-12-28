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

import net.minecraft.core.NonNullList;
import net.minecraft.util.Mth;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import net.caffeinemc.mods.lithium.api.inventory.LithiumDefaultedList;
import net.caffeinemc.mods.lithium.common.block.entity.inventory_change_tracking.InventoryChangeTracker;
import net.caffeinemc.mods.lithium.common.util.change_tracking.ChangeSubscriber;

public class LithiumStackList extends NonNullList<ItemStack> implements LithiumDefaultedList, ChangeSubscriber.CountChangeSubscriber<ItemStack> {
    int maxCountPerStack;

    protected int cachedSignalStrength;
    ComparatorUpdatePattern cachedComparatorUpdatePattern;

    private boolean signalStrengthOverride;

    private long modCount;
    private int occupiedSlots;
    private int fullSlots;
    private boolean fullSlotsDirty;

    LithiumDoubleStackList parent; //only used for double chests

    InventoryChangeTracker nextInventoryModificationCallback;

    public LithiumStackList(NonNullList<ItemStack> original, int maxCountPerStack) {
        super(original.list, ItemStack.EMPTY);
        this.maxCountPerStack = maxCountPerStack;

        this.cachedSignalStrength = -1;
        this.cachedComparatorUpdatePattern = null;
        this.modCount = 0;
        this.signalStrengthOverride = false;

        this.occupiedSlots = 0;
        this.fullSlots = 0;
        int size = this.size();
        for (int i = 0; i < size; i++) {
            ItemStack stack = this.get(i);
            if (!stack.isEmpty()) {
                this.occupiedSlots++;
                if (stack.getMaxStackSize() <= stack.getCount()) {
                    this.fullSlots++;
                }
                stack.lithium$subscribe(this, i);
            }
        }

        this.nextInventoryModificationCallback = null;
    }

    public LithiumStackList(int maxCountPerStack) {
        super(null, ItemStack.EMPTY);
        this.maxCountPerStack = maxCountPerStack;
        this.cachedSignalStrength = -1;
        this.nextInventoryModificationCallback = null;
    }

    public long getModCount() {
        return this.modCount;
    }

    public void setMaxCountPerStack(int maxCountPerStack) {
        if (this.maxCountPerStack != maxCountPerStack) {
            this.maxCountPerStack = maxCountPerStack;
            this.changed();
        }
    }

    public void changedALot() {
        this.changed();

        //fix the slot mapping of all stacks in the inventory
        //fix occupied/full slot counters
        this.occupiedSlots = 0;
        this.fullSlots = 0;
        this.fullSlotsDirty = false;
        int size = this.size();
        for (int i = 0; i < size; i++) {
            ItemStack stack = this.get(i);
            if (!stack.isEmpty()) {
                this.occupiedSlots++;
                if (stack.getMaxStackSize() <= stack.getCount()) {
                    this.fullSlots++;
                }
                stack.lithium$unsubscribe(this);
            }
        }
        for (int i = 0; i < size; i++) {
            ItemStack stack = this.get(i);
            if (!stack.isEmpty()) {
                stack.lithium$subscribe(this, i);
            }
        }

    }

    /**
     * Method that must be invoked before or after a change of the inventory to update important values. If done too
     * early or too late, behavior might be incorrect.
     */
    public void changed() {
        this.cachedSignalStrength = -1;
        if (this.parent == null) {
            this.cachedComparatorUpdatePattern = null;
        } else {
            this.parent.invalidateComparatorCache();
        }
        this.modCount++;

        InventoryChangeTracker inventoryModificationCallback = this.nextInventoryModificationCallback;
        if (inventoryModificationCallback != null) {
            this.nextInventoryModificationCallback = null;
            inventoryModificationCallback.lithium$emitContentModified();
        }
    }

    @Override
    public ItemStack set(int index, ItemStack element) {
        ItemStack previous = super.set(index, element);

        //Handle vanilla's item stack resurrection in HopperBlockEntity extract(Hopper hopper, Inventory inventory, int slot, Direction side):
        // Item stacks are set to 0 items, then back to 1. Then inventory.set(index, element) is called.
        // At this point, the LithiumStackList unsubscribed from the stack when it reached 0.
        // Handle: If the previous == element, and the stack is not subscribed, we handle it as if an empty stack was replaced.
        if (previous == element && !element.isEmpty()) {
            boolean isSubscribed = previous.lithium$isSubscribedWithData(this, index);
            if (!isSubscribed) {
                previous = ItemStack.EMPTY;
            }
        }

        if (previous != element) {
            if (!previous.isEmpty()) {
                previous.lithium$unsubscribeWithData(this, index);
            }
            if (!element.isEmpty()) {
                element.lithium$subscribe(this, index);
            }

            this.occupiedSlots += (previous.isEmpty() ? 1 : 0) - (element.isEmpty() ? 1 : 0);
            this.fullSlots += (element.getCount() >= element.getMaxStackSize() ? 1 : 0) - (previous.getCount() >= previous.getMaxStackSize() ? 1 : 0);
            this.changed();
        }

        return previous;
    }

    @Override
    public void add(int slot, ItemStack element) {
        super.add(slot, element);
        if (!element.isEmpty()) {
            element.lithium$subscribe(this, this.indexOf(element));
        }
        this.changedALot();
    }

    @Override
    public ItemStack remove(int index) {
        ItemStack previous = super.remove(index);
        if (!previous.isEmpty()) {
            previous.lithium$unsubscribeWithData(this, index);
        }
        this.changedALot();
        return previous;
    }

    @Override
    public void clear() {
        int size = this.size();
        for (int i = 0; i < size; i++) {
            ItemStack stack = this.get(i);
            if (!stack.isEmpty()) {
                stack.lithium$unsubscribeWithData(this, i);
            }
        }
        super.clear();
        this.changedALot();
    }

    public boolean hasSignalStrengthOverride() {
        return this.signalStrengthOverride;
    }

    public int getSignalStrength(Container inventory) {
        if (this.signalStrengthOverride) {
            return 0;
        }
        int signalStrength = this.cachedSignalStrength;
        if (signalStrength == -1) {
            return this.cachedSignalStrength = this.calculateSignalStrength(inventory.getContainerSize());
        }
        return signalStrength;
    }

    /**
     * [VanillaCopy] {@link net.minecraft.world.inventory.AbstractContainerMenu#getRedstoneSignalFromContainer(Container)}
     *
     * @return the signal strength for this inventory
     */
    int calculateSignalStrength(int inventorySize) {
        int i = 0;
        float f = 0.0F;

        inventorySize = Math.min(inventorySize, this.size());
        for (int j = 0; j < inventorySize; ++j) {
            ItemStack itemStack = this.get(j);
            if (!itemStack.isEmpty()) {
                f += getItemStackSignalStrength(this.maxCountPerStack, itemStack);
                ++i;
            }
        }

        f /= (float) inventorySize;
        return Mth.floor(f * 14.0F) + (i > 0 ? 1 : 0);
    }

    // Copied from Leaves's ItemOverstackUtils#getItemStackSignalStrength
    private static float getItemStackSignalStrength(int maxStackSize, ItemStack itemStack) {
        float result = (float) itemStack.getCount() / Math.min(maxStackSize, itemStack.getMaxStackSize());
        return Math.clamp(result, 0f, 1f);
    }

    public void setReducedSignalStrengthOverride() {
        this.signalStrengthOverride = true;
    }

    public void clearSignalStrengthOverride() {
        this.signalStrengthOverride = false;
    }


    public void runComparatorUpdatePatternOnFailedExtract(Container thisInventory, @Nullable LithiumDoubleStackList parentStackList,
                                                         @Nullable CompoundContainer parentInventory, int slotOffset) {
        if (thisInventory instanceof BlockEntity blockEntity) {
            if (this.cachedComparatorUpdatePattern == null) {
                this.cachedComparatorUpdatePattern = HopperHelper.determineComparatorUpdatePattern(
                    thisInventory, this, parentInventory, parentStackList, slotOffset
                );
            }
            this.cachedComparatorUpdatePattern.apply(blockEntity, parentStackList != null ? parentStackList : this);
        }
    }

    public boolean maybeSendsComparatorUpdatesOnFailedExtract() {
        return this.cachedComparatorUpdatePattern == null || this.cachedComparatorUpdatePattern != ComparatorUpdatePattern.NO_UPDATE;
    }

    public int getOccupiedSlots() {
        return this.occupiedSlots;
    }

    public int getFullSlots() {
        if (this.fullSlotsDirty) {
            int full = 0;
            for (int i = 0, size = this.size(); i < size; i++) {
                ItemStack stack = this.get(i);
                if (!stack.isEmpty() && stack.getCount() >= stack.getMaxStackSize()) {
                    full++;
                }
            }
            this.fullSlots = full;
            this.fullSlotsDirty = false;
        }
        return this.fullSlots;
    }

    @Override
    public void changedInteractionConditions() {
        this.changed();
    }


    /**
     * Links the stack list to the corresponding block entity to propagate the next inventory change
     */
    public void setNextInventoryModificationCallback(@NotNull InventoryChangeTracker nextInventoryModificationCallback) {
        if (this.nextInventoryModificationCallback != null && this.nextInventoryModificationCallback != nextInventoryModificationCallback) {
            this.nextInventoryModificationCallback.emitCallbackReplaced();
        }
        this.nextInventoryModificationCallback = nextInventoryModificationCallback;
    }

    public void removeInventoryModificationCallback(@NotNull InventoryChangeTracker inventoryModificationCallback) {
        if (this.nextInventoryModificationCallback != null && this.nextInventoryModificationCallback == inventoryModificationCallback) {
            this.nextInventoryModificationCallback = null;
        }
    }

    @Override
    public void lithium$notify(@Nullable ItemStack publisher, int subscriberData) {
        // Component notifications arrive before the new stack limit is visible.
        this.fullSlotsDirty = true;
        this.changed();
    }

    @Override
    public void lithium$forceUnsubscribe(ItemStack publisher, int subscriberData) {
        throw new UnsupportedOperationException("Cannot force unsubscribe on a LithiumStackList!");
    }

    @Override
    public void lithium$notifyCount(ItemStack stack, int index, int newCount) {
        assert stack == this.get(index);
        int count = stack.getCount();
        if (newCount <= 0) {
            stack.lithium$unsubscribeWithData(this, index);
        }
        int maxCount = stack.getMaxStackSize();
        this.occupiedSlots -= newCount <= 0 ? 1 : 0;
        this.fullSlots += (newCount >= maxCount ? 1 : 0) - (count >= maxCount ? 1 : 0);

        this.changed();
    }

    /**
     * A failed pull that restores the original stack must leave the modification count unchanged for other hoppers
     * reading the same inventory. The slot identifies the affected half of a double chest.
     */
    public void rollbackModCount(int amount, int slot) {
        this.modCount -= amount;
    }
}
