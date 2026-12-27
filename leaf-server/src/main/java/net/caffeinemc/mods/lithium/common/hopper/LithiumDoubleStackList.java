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

import net.caffeinemc.mods.lithium.api.inventory.LithiumInventory;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import net.caffeinemc.mods.lithium.common.block.entity.inventory_change_tracking.InventoryChangeTracker;
import org.jetbrains.annotations.Nullable;

/**
 * Class to allow DoubleInventory to have LithiumStackList optimizations.
 * The objects should be immutable and their state should be limited to the first and second inventory.
 * Other state must be managed carefully, as at any time objects of this class may be replaced with new instances.
 */
public class LithiumDoubleStackList extends LithiumStackList {
    private final LithiumStackList first;
    private final LithiumStackList second;
    final LithiumDoubleInventory doubleInventory;

    private long signalStrengthChangeCount;

    public LithiumDoubleStackList(LithiumDoubleInventory doubleInventory, LithiumStackList first, LithiumStackList second, int maxCountPerStack) {
        super(maxCountPerStack);
        this.first = first;
        this.second = second;
        this.doubleInventory = doubleInventory;
        this.invalidateComparatorCache();
    }

    void invalidateComparatorCache() {
        // Each half's pattern depends on both halves. A rolled-back count can also be reused by the next slot.
        this.cachedSignalStrength = -1;
        this.first.cachedComparatorUpdatePattern = null;
        this.second.cachedComparatorUpdatePattern = null;
    }

    public static LithiumDoubleStackList getOrCreate(LithiumInventory firstInv, LithiumInventory secondInv, LithiumStackList first, LithiumStackList second) {
        LithiumDoubleStackList parentStackList = first.parent;
        if (parentStackList == null || parentStackList != second.parent || parentStackList.first != first || parentStackList.second != second) {
            if (parentStackList != null) {
                parentStackList.doubleInventory.lithium$emitRemoved();
            }
            LithiumDoubleInventory newDoubleInventory = new LithiumDoubleInventory(firstInv, secondInv);
            parentStackList = new LithiumDoubleStackList(newDoubleInventory, first, second, newDoubleInventory.getMaxStackSize());
            newDoubleInventory.setDoubleStackList(parentStackList);
            first.parent = parentStackList;
            second.parent = parentStackList;
        }
        return parentStackList;
    }

    @Override
    public long getModCount() {
        return this.first.getModCount() + this.second.getModCount();
    }

    @Override
    public void changedALot() {
        throw new UnsupportedOperationException("Call changed() on the inventory half only!");
    }

    @Override
    public void changed() {
        throw new UnsupportedOperationException("Call changed() on the inventory half only!");
    }

    @Override
    public ItemStack set(int index, ItemStack element) {
        if (index >= this.first.size()) {
            return this.second.set(index - this.first.size(), element);
        } else {
            return this.first.set(index, element);
        }
    }

    @Override
    public void add(int slot, ItemStack element) {
        throw new UnsupportedOperationException("Call add(int value, ItemStack element) on the inventory half only!");
    }

    @Override
    public ItemStack remove(int index) {
        throw new UnsupportedOperationException("Call remove(int value, ItemStack element) on the inventory half only!");
    }

    @Override
    public void clear() {
        this.first.clear();
        this.second.clear();
    }

    @Override
    public int getSignalStrength(Container inventory) {
        //signal strength override state has to be stored in the halves, because this object may be replaced with a copy at any time
        boolean signalStrengthOverride = this.first.hasSignalStrengthOverride() || this.second.hasSignalStrengthOverride();
        if (signalStrengthOverride) {
            return 0;
        }
        int cachedSignalStrength = this.cachedSignalStrength;
        if (cachedSignalStrength == -1 || this.getModCount() != this.signalStrengthChangeCount) {
            this.maxCountPerStack = inventory.getMaxStackSize();
            cachedSignalStrength = this.calculateSignalStrength(Integer.MAX_VALUE);
            this.signalStrengthChangeCount = this.getModCount();
            this.cachedSignalStrength = cachedSignalStrength;
            return cachedSignalStrength;
        }
        return cachedSignalStrength;
    }

    @Override
    public void setReducedSignalStrengthOverride() {
        this.first.setReducedSignalStrengthOverride();
        this.second.setReducedSignalStrengthOverride();
    }

    @Override
    public void clearSignalStrengthOverride() {
        this.first.clearSignalStrengthOverride();
        this.second.clearSignalStrengthOverride();
    }

    @Override
    public void runComparatorUpdatePatternOnFailedExtract(Container thisInventory, @Nullable LithiumDoubleStackList parentStackList,
                                                         @Nullable CompoundContainer parentInventory, int slotOffset) {
        if (thisInventory instanceof CompoundContainer compoundContainer) {
            this.first.runComparatorUpdatePatternOnFailedExtract(compoundContainer.container1, this, compoundContainer, slotOffset);
            this.second.runComparatorUpdatePatternOnFailedExtract(compoundContainer.container2, this, compoundContainer, slotOffset + this.first.size());
        }
    }

    @NotNull
    @Override
    public ItemStack get(int index) {
        return index >= this.first.size() ? this.second.get(index - this.first.size()) : this.first.get(index);
    }

    @Override
    public int size() {
        return this.first.size() + this.second.size();
    }

    public void setNextInventoryModificationCallback(@NotNull InventoryChangeTracker nextInventoryModificationCallback) {
        throw new UnsupportedOperationException("Call setNextInventoryModificationCallback() on the inventory halves only!");
    }

    public void removeInventoryModificationCallback(@NotNull InventoryChangeTracker inventoryModificationCallback) {
        this.first.removeInventoryModificationCallback(inventoryModificationCallback);
        this.second.removeInventoryModificationCallback(inventoryModificationCallback);
    }

    @Override
    public boolean hasSignalStrengthOverride() {
        throw new UnsupportedOperationException("Call hasSignalStrengthOverride() on the inventory halves only!");
    }

    @Override
    int calculateSignalStrength(int inventorySize) {
        //Super call is fine here, since only correctly initialized fields are used
        return super.calculateSignalStrength(inventorySize);
    }

    @Override
    public boolean maybeSendsComparatorUpdatesOnFailedExtract() {
        return this.first.maybeSendsComparatorUpdatesOnFailedExtract() || this.second.maybeSendsComparatorUpdatesOnFailedExtract();
    }

    @Override
    public int getOccupiedSlots() {
        return this.first.getOccupiedSlots() + this.second.getOccupiedSlots();
    }

    @Override
    public int getFullSlots() {
        return this.first.getFullSlots() + this.second.getFullSlots();
    }

    @Override
    public void changedInteractionConditions() {
        this.first.changedInteractionConditions();
        this.second.changedInteractionConditions();
    }

    @Override
    public void lithium$notify(@Nullable ItemStack publisher, int subscriberData) {
        throw new UnsupportedOperationException("Call lithium$notify() on the inventory halves only!");
    }

    @Override
    public void lithium$forceUnsubscribe(ItemStack publisher, int subscriberData) {
        throw new UnsupportedOperationException("Call lithium$forceUnsubscribe() on the inventory halves only!");
    }

    @Override
    public void lithium$notifyCount(ItemStack stack, int index, int newCount) {
        throw new UnsupportedOperationException("Call lithium$notifyCount() on the inventory halves only!");
    }

    @Override
    public void rollbackModCount(int amount, int slot) {
        if (slot >= this.first.size()) {
            this.second.rollbackModCount(amount, slot - this.first.size());
        } else {
            this.first.rollbackModCount(amount, slot);
        }
    }
}
