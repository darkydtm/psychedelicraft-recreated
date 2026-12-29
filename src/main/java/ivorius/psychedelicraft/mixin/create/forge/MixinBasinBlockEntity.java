package ivorius.psychedelicraft.mixin.create.forge;

import com.simibubi.create.content.processing.basin.BasinBlock;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.basin.BasinInventory;
import com.simibubi.create.foundation.item.SmartInventory;
import ivorius.psychedelicraft.compat.create.BasinCrafting;
import ivorius.psychedelicraft.compat.create.BasinCrafting.Input;
import ivorius.psychedelicraft.compat.create.forge.BasinInventoryAccess;
import net.minecraft.block.BlockState;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.invoke.MethodHandles;
import java.util.Arrays;
import java.util.List;

@Mixin(value = BasinBlockEntity.class, remap = false)
abstract class MixinBasinBlockEntity implements BasinCrafting.ForgeTransfer {
	@Shadow protected List<ItemStack> spoutputBuffer;
	@Unique private static final BasinInventoryAccess PS_INVENTORIES = BasinInventoryAccess.resolve(MethodHandles.lookup());
	@Unique private boolean psychedelicraft$crafting;
	@Unique private boolean psychedelicraft$batchingSlots;

	@Override
	public boolean psychedelicraft$craft(CraftingRecipe recipe, boolean simulate) {
		BasinBlockEntity basin = (BasinBlockEntity) (Object) this;
		if (PS_INVENTORIES == null || psychedelicraft$crafting || !basin.canContinueProcessing()
				|| basin.getWorld() == null || basin.isRemoved()) {
			return false;
		}
		BlockState state = basin.getCachedState();
		if (!(state.getBlock() instanceof BasinBlock)) {
			return false;
		}

		psychedelicraft$crafting = true;
		try {
			SmartInventory input = basin.getInputInventory();
			ItemStack[] before = psychedelicraft$snapshot(input);
			return BasinCrafting.apply(basin, recipe,
					(selected, outputs) -> psychedelicraft$transfer(basin, input, before, state, selected, outputs, simulate));
		} finally {
			psychedelicraft$crafting = false;
		}
	}

	@Unique
	private boolean psychedelicraft$transfer(BasinBlockEntity basin, SmartInventory input, ItemStack[] before,
			BlockState state, List<Input> selected, List<ItemStack> outputs, boolean simulate) {
		try {
			ItemStack[] next = Arrays.copyOf(before, before.length);
			for (Input entry : selected) {
				int slot = entry.slot();
				if (next[slot].isEmpty() || before[slot].getCount() != entry.amount()
						|| !PS_INVENTORIES.sameStack(entry.stack(), before[slot].copyWithCount(1))) {
					return false;
				}
				int count = next[slot].getCount() - 1;
				next[slot] = count == 0 ? ItemStack.EMPTY : next[slot].copyWithCount(count);
			}

			if (state.get(BasinBlock.FACING) != Direction.DOWN) {
				if (basin.getCachedState() != state || !PS_INVENTORIES.acceptsSide(basin, outputs)) {
					return false;
				}
				List<ItemStack> batch = outputs.stream().map(ItemStack::copy).toList();
				// revalidate after the destination capability lookup, which can run external code
				if (!psychedelicraft$stillValid(basin, state, input, before, next, outputs.get(0))) {
					return false;
				}
				if (!simulate) {
					psychedelicraft$commit(basin, input, before, next, () -> spoutputBuffer.addAll(batch));
				}
				return true;
			}

			if (!(basin.getOutputInventory() instanceof BasinInventory output)) {
				return false;
			}
			boolean packagerMode = output.packagerMode;
			ItemStack[] oldOutputs = psychedelicraft$snapshot(output);
			ItemStack[] newOutputs = PS_INVENTORIES.planOutputs(output, oldOutputs, outputs, packagerMode);
			if (newOutputs == null || !psychedelicraft$stillValid(basin, state, input, before, next, outputs.get(0))
					|| !PS_INVENTORIES.unchanged(output, oldOutputs)
					|| output.packagerMode != packagerMode || basin.getOutputInventory() != output) {
				return false;
			}
			if (!simulate) {
				psychedelicraft$commit(basin, input, before, next,
						() -> psychedelicraft$writeChangedSlots(output, oldOutputs, newOutputs));
			}
			return true;
		} catch (RuntimeException | Error e) {
			throw e;
		} catch (Throwable t) {
			throw new IllegalStateException("Could not plan Create Basin crafting", t);
		}
	}

	@Unique
	private static boolean psychedelicraft$stillValid(BasinBlockEntity basin, BlockState state, SmartInventory input,
			ItemStack[] before, ItemStack[] next, ItemStack result) throws Throwable {
		var filter = basin.getFilter();
		if (filter == null || !filter.test(result) || !PS_INVENTORIES.unchanged(input, before)
				|| basin.getInputInventory() != input || basin.getWorld() == null
				|| basin.getCachedState() != state || basin.isRemoved() || !basin.canContinueProcessing()) {
			return false;
		}
		for (int slot = 0; slot < before.length; slot++) {
			if (before[slot] != next[slot] && !PS_INVENTORIES.canExtract(input, slot)) {
				return false;
			}
		}
		return true;
	}

	@Unique
	private void psychedelicraft$commit(BasinBlockEntity basin, Inventory input, ItemStack[] before, ItemStack[] next,
			Runnable acceptOutputs) {
		// defer live notifications until both inventories and the spout buffer are consistent
		psychedelicraft$batchingSlots = true;
		try {
			acceptOutputs.run();
			psychedelicraft$writeChangedSlots(input, before, next);
		} finally {
			psychedelicraft$batchingSlots = false;
		}
		basin.notifyChangeOfContents();
		basin.notifyUpdate();
	}

	@Unique
	private static ItemStack[] psychedelicraft$snapshot(Inventory inventory) {
		ItemStack[] slots = new ItemStack[inventory.size()];
		for (int slot = 0; slot < slots.length; slot++) {
			slots[slot] = inventory.getStack(slot).copy();
		}
		return slots;
	}

	@Unique
	private static void psychedelicraft$writeChangedSlots(Inventory inventory, ItemStack[] before, ItemStack[] after) {
		for (int slot = 0; slot < before.length; slot++) {
			if (before[slot] != after[slot]) {
				inventory.setStack(slot, after[slot]);
			}
		}
	}

	@Inject(method = "notifyUpdate", at = @At("HEAD"), cancellable = true)
	private void psychedelicraft$deferUpdate(CallbackInfo ci) {
		if (psychedelicraft$batchingSlots) {
			ci.cancel();
		}
	}
}
