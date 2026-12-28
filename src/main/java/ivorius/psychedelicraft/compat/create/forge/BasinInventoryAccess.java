package ivorius.psychedelicraft.compat.create.forge;

import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.basin.BasinInventory;
import com.simibubi.create.foundation.item.SmartInventory;
import ivorius.psychedelicraft.Psychedelicraft;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

public record BasinInventoryAccess(MethodHandle extract, MethodHandle stackable, MethodHandle stackableRelaxed,
		MethodHandle acceptOutputs) {
	public static BasinInventoryAccess resolve(MethodHandles.Lookup lookup) {
		try {
			Class<?> helper = Class.forName("net.minecraftforge.items.ItemHandlerHelper", false, BasinBlockEntity.class.getClassLoader());
			MethodType compare = MethodType.methodType(boolean.class, ItemStack.class, ItemStack.class);
			return new BasinInventoryAccess(
					lookup.findVirtual(SmartInventory.class, "extractItem", MethodType.methodType(ItemStack.class, int.class, int.class, boolean.class)),
					lookup.findStatic(helper, "canItemStacksStack", compare),
					lookup.findStatic(helper, "canItemStacksStackRelaxed", compare),
					lookup.findVirtual(BasinBlockEntity.class, "acceptOutputsInner", MethodType.methodType(boolean.class, List.class, List.class, boolean.class)));
		} catch (ReflectiveOperationException | LinkageError e) {
			Psychedelicraft.LOGGER.warn("Could not bind Create Basin inventory methods", e);
			return null;
		}
	}

	public boolean canExtract(SmartInventory input, int slot) throws Throwable {
		ItemStack extracted = (ItemStack) extract.invokeExact(input, slot, 1, true);
		return extracted.getCount() == 1;
	}

	public boolean acceptsSide(BasinBlockEntity basin, List<ItemStack> outputs) throws Throwable {
		List<?> fluids = List.of();
		return (boolean) acceptOutputs.invokeExact(basin, outputs, fluids, true);
	}

	public boolean unchanged(Inventory inventory, ItemStack[] snapshot) throws Throwable {
		if (inventory.size() != snapshot.length) {
			return false;
		}
		for (int slot = 0; slot < snapshot.length; slot++) {
			if (!sameStack(snapshot[slot], inventory.getStack(slot))) {
				return false;
			}
		}
		return true;
	}

	public boolean sameStack(ItemStack expected, ItemStack actual) throws Throwable {
		return expected.isEmpty() ? actual.isEmpty()
				: expected.getCount() == actual.getCount() && (boolean) stackable.invokeExact(expected, actual);
	}

	public ItemStack[] planOutputs(BasinInventory inventory, ItemStack[] snapshot, List<ItemStack> outputs, boolean packagerMode) throws Throwable {
		ItemStack[] result = snapshot.clone();
		for (ItemStack output : outputs) {
			ItemStack remaining = output.copy();
			boolean merge = remaining.isStackable();
			if (merge) {
				for (int slot = 0; slot < result.length && !remaining.isEmpty(); slot++) {
					if ((boolean) stackableRelaxed.invokeExact(result[slot], remaining)) {
						remaining = insert(inventory, result, slot, remaining, packagerMode);
					}
				}
			}
			for (int slot = 0; slot < result.length && !remaining.isEmpty(); slot++) {
				if (!merge || result[slot].isEmpty()) {
					remaining = insert(inventory, result, slot, remaining, packagerMode);
				}
			}
			if (!remaining.isEmpty()) {
				return null;
			}
		}
		return result;
	}

	private ItemStack insert(BasinInventory inventory, ItemStack[] slots, int slot, ItemStack stack, boolean packagerMode) throws Throwable {
		ItemStack current = slots[slot];
		if (!packagerMode) {
			int firstEmpty = -1;
			// preserve the basin's one slot per compatible stack and first empty slot rules
			for (int i = 0; i < slots.length; i++) {
				if (i != slot && (boolean) stackable.invokeExact(stack, slots[i])) {
					return stack;
				}
				if (firstEmpty == -1 && slots[i].isEmpty()) {
					firstEmpty = i;
				}
			}
			if (current.isEmpty() && firstEmpty != slot) {
				return stack;
			}
		}
		Inventory output = inventory;
		if (!output.isValid(slot, stack) || (!current.isEmpty() && !(boolean) stackable.invokeExact(stack, current))) {
			return stack;
		}
		int limit = Math.min(inventory.getSlotLimit(slot), stack.getMaxCount());
		int inserted = Math.min(stack.getCount(), limit - current.getCount());
		if (inserted <= 0) {
			return stack;
		}
		slots[slot] = current.isEmpty() ? stack.copyWithCount(inserted) : current.copyWithCount(current.getCount() + inserted);
		return stack.copyWithCount(stack.getCount() - inserted);
	}
}
