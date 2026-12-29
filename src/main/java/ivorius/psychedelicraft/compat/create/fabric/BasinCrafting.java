package ivorius.psychedelicraft.compat.create.fabric;

import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import ivorius.psychedelicraft.compat.create.BasinCrafting.Input;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.CraftingRecipe;

import java.util.List;

public final class BasinCrafting {
	private BasinCrafting() {}

	public static boolean apply(BasinBlockEntity basin, CraftingRecipe recipe, boolean simulate) {
		return ivorius.psychedelicraft.compat.create.BasinCrafting.apply(basin, recipe,
				(selected, outputs) -> transfer(basin, selected, outputs, simulate));
	}

	private static boolean transfer(BasinBlockEntity basin, List<Input> selected, List<ItemStack> outputs, boolean simulate) {
		SlottedStorage<ItemVariant> input = basin.getInputInventory();
		try (Transaction transaction = Transaction.openNested(Transaction.getCurrentUnsafe())) {
			for (Input entry : selected) {
				if (input.getSlot(entry.slot()).extract(ItemVariant.of(entry.stack()), 1, transaction) != 1) {
					return false;
				}
			}
			if (!basin.acceptOutputs(outputs, List.of(), transaction)) {
				return false;
			}
			if (!simulate) {
				transaction.commit();
			}
			return true;
		}
	}
}
