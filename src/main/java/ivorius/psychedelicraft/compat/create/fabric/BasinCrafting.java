package ivorius.psychedelicraft.compat.create.fabric;

import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.foundation.item.ItemHelper;
import com.simibubi.create.infrastructure.config.AllConfigs;
import ivorius.psychedelicraft.compat.create.MechanicalCraftingRemainders;
import ivorius.psychedelicraft.item.component.FluidCapacity;
import ivorius.psychedelicraft.item.component.ItemFluids;
import ivorius.psychedelicraft.recipe.BottleRecipe;
import ivorius.psychedelicraft.recipe.FluidAwareShapelessRecipe;
import ivorius.psychedelicraft.recipe.PouringRecipe;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.inventory.CraftingInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.Recipe;
import net.minecraft.util.collection.DefaultedList;

import java.util.ArrayList;
import java.util.List;

public final class BasinCrafting {
	private BasinCrafting() {}

	public static boolean allowsSingleInputMixing(Recipe<?> recipe) {
		return MechanicalCraftingRemainders.handles(recipe) && !(recipe instanceof BottleRecipe)
				&& (recipe instanceof PouringRecipe || recipe.getIngredients().size() == 1)
				&& AllConfigs.server().recipes.allowShapelessInMixer.get()
				&& !AllRecipeTypes.shouldIgnoreInAutomation(recipe);
	}

	public static boolean canCompress(FluidAwareShapelessRecipe recipe) {
		int size = recipe.getFluidAwareIngredients().size();
		if ((size != 4 && size != 9) || !AllConfigs.server().recipes.allowShapedSquareInPress.get()) {
			return false;
		}
		DefaultedList<Ingredient> ingredients = DefaultedList.of();
		var firstFluid = recipe.getFluidAwareIngredients().get(0).fluid();
		for (var ingredient : recipe.getFluidAwareIngredients()) {
			if (ingredient.receptical().isEmpty() || ingredient.receptical().get().isEmpty() || !ingredient.fluid().equals(firstFluid)) {
				return false;
			}
			ingredients.add(ingredient.receptical().get());
		}
		return ItemHelper.matchAllIngredients(ingredients);
	}

	public static boolean apply(BasinBlockEntity basin, CraftingRecipe recipe, boolean simulate) {
		if (basin.getWorld() == null || basin.getFilter() == null) {
			return false;
		}

		SlottedStorage<ItemVariant> input = basin.getInputInventory();
		List<Input> inputs = new ArrayList<>();
		int occupied = 0;
		for (int slot = 0; slot < input.getSlotCount(); slot++) {
			StorageView<ItemVariant> view = input.getSlot(slot);
			if (view.isResourceBlank() || view.getAmount() == 0) {
				continue;
			}
			occupied++;
			ItemVariant variant = view.getResource();
			if (isCandidate(recipe, variant.toStack())) {
				inputs.add(new Input(view, variant, (int) Math.min(9, view.getAmount())));
			}
		}

		if (recipe instanceof PouringRecipe) {
			// preserve the source-first crafting grid order without using basin outputs as inputs
			return occupied == 2 && inputs.size() == 2 && tryCraft(basin, recipe, simulate, inputs);
		}

		int count = recipe.getIngredients().size();
		return count > 0 && count <= 9 && select(basin, recipe, simulate, inputs, new ArrayList<>(), 0, count);
	}

	private static boolean isCandidate(CraftingRecipe recipe, ItemStack stack) {
		if (recipe instanceof PouringRecipe) {
			return FluidCapacity.get(stack) > 0;
		}
		if (recipe instanceof FluidAwareShapelessRecipe fluidAware) {
			return fluidAware.getFluidAwareIngredients().stream().anyMatch(ingredient -> ingredient.test(stack));
		}
		return recipe.getIngredients().stream().anyMatch(ingredient -> ingredient.test(stack));
	}

	private static boolean select(BasinBlockEntity basin, CraftingRecipe recipe, boolean simulate,
			List<Input> inputs, List<Input> selected, int index, int remaining) {
		if (remaining == 0) {
			return tryCraft(basin, recipe, simulate, selected);
		}
		if (index == inputs.size()) {
			return false;
		}

		Input input = inputs.get(index);
		int max = Math.min(input.amount(), remaining);
		for (int count = max; count >= 0; count--) {
			for (int i = 0; i < count; i++) {
				selected.add(input);
			}
			if (select(basin, recipe, simulate, inputs, selected, index + 1, remaining - count)) {
				return true;
			}
			selected.subList(selected.size() - count, selected.size()).clear();
		}
		return false;
	}

	private static boolean tryCraft(BasinBlockEntity basin, CraftingRecipe recipe, boolean simulate, List<Input> selected) {
		DefaultedList<ItemStack> stacks = DefaultedList.ofSize(9, ItemStack.EMPTY);
		for (int i = 0; i < selected.size(); i++) {
			stacks.set(i, selected.get(i).variant().toStack());
		}
		CraftingInventory inventory = new CraftingInventory(null, 3, 3, stacks);
		if (!recipe.matches(inventory, basin.getWorld())) {
			return false;
		}
		ItemStack output = recipe.craft(inventory, basin.getWorld().getRegistryManager());
		if (output.isEmpty() || !basin.getFilter().test(output)) {
			return false;
		}

		List<ItemStack> remainders = recipe.getRemainder(inventory);
		if (recipe instanceof PouringRecipe) {
			int received = ItemFluids.of(output).amount() - ItemFluids.of(stacks.get(1)).amount();
			int released = ItemFluids.of(stacks.get(0)).amount() - ItemFluids.of(remainders.get(0)).amount();
			if (received <= 0 || received != released) {
				return false;
			}
		}

		List<ItemStack> outputs = new ArrayList<>();
		outputs.add(output);
		for (ItemStack remainder : remainders) {
			if (!remainder.isEmpty()) {
				outputs.add(remainder);
			}
		}

		try (Transaction transaction = Transaction.openNested(Transaction.getCurrentUnsafe())) {
			for (Input input : selected) {
				if (input.view().extract(input.variant(), 1, transaction) != 1) {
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

	private record Input(StorageView<ItemVariant> view, ItemVariant variant, int amount) {}
}
