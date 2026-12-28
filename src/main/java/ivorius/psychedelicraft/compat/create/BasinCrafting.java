package ivorius.psychedelicraft.compat.create;

import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.foundation.item.ItemHelper;
import com.simibubi.create.infrastructure.config.AllConfigs;
import ivorius.psychedelicraft.item.component.FluidCapacity;
import ivorius.psychedelicraft.item.component.ItemFluids;
import ivorius.psychedelicraft.recipe.BottleRecipe;
import ivorius.psychedelicraft.recipe.FluidAwareShapelessRecipe;
import ivorius.psychedelicraft.recipe.PouringRecipe;
import net.minecraft.inventory.CraftingInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.Recipe;
import net.minecraft.util.collection.DefaultedList;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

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

	public static boolean apply(BasinBlockEntity basin, CraftingRecipe recipe,
			BiPredicate<List<Input>, List<ItemStack>> transfer) {
		if (basin.getWorld() == null || basin.getFilter() == null) {
			return false;
		}

		Inventory input = basin.getInputInventory();
		List<Input> inputs = new ArrayList<>();
		int occupied = 0;
		for (int slot = 0; slot < input.size(); slot++) {
			ItemStack stack = input.getStack(slot);
			if (stack.isEmpty()) {
				continue;
			}
			occupied++;
			ItemStack sample = stack.copyWithCount(1);
			if (isCandidate(recipe, sample)) {
				inputs.add(new Input(slot, sample, stack.getCount()));
			}
		}

		if (recipe instanceof PouringRecipe) {
			// preserve the source-first crafting grid order without using basin outputs as inputs
			return occupied == 2 && inputs.size() == 2 && tryCraft(basin, recipe, transfer, inputs);
		}

		int count = recipe.getIngredients().size();
		return count > 0 && count <= 9 && select(basin, recipe, transfer, inputs, new ArrayList<>(), 0, count);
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

	private static boolean select(BasinBlockEntity basin, CraftingRecipe recipe, BiPredicate<List<Input>, List<ItemStack>> transfer,
			List<Input> inputs, List<Input> selected, int index, int remaining) {
		if (remaining == 0) {
			return tryCraft(basin, recipe, transfer, selected);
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
			if (select(basin, recipe, transfer, inputs, selected, index + 1, remaining - count)) {
				return true;
			}
			selected.subList(selected.size() - count, selected.size()).clear();
		}
		return false;
	}

	private static boolean tryCraft(BasinBlockEntity basin, CraftingRecipe recipe,
			BiPredicate<List<Input>, List<ItemStack>> transfer, List<Input> selected) {
		DefaultedList<ItemStack> stacks = DefaultedList.ofSize(9, ItemStack.EMPTY);
		for (int i = 0; i < selected.size(); i++) {
			stacks.set(i, selected.get(i).stack().copy());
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

		return transfer.test(selected, outputs);
	}

	public interface ForgeTransfer {
		boolean psychedelicraft$craft(CraftingRecipe recipe, boolean simulate);
	}

	public record Input(int slot, ItemStack stack, int amount) {}
}
