package ivorius.psychedelicraft.compat.create;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import com.simibubi.create.content.kinetics.crafter.RecipeGridHandler.GroupedItems;

import ivorius.psychedelicraft.recipe.BottleRecipe;
import ivorius.psychedelicraft.recipe.ChangeRecepticalRecipe;
import ivorius.psychedelicraft.recipe.FluidAwareShapelessRecipe;
import ivorius.psychedelicraft.recipe.MixingRecipe;
import ivorius.psychedelicraft.recipe.PouringRecipe;
import net.minecraft.inventory.RecipeInputInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.recipe.Recipe;

public final class MechanicalCraftingRemainders {
	private static final ThreadLocal<Capture> ACTIVE = new ThreadLocal<>();

	private MechanicalCraftingRemainders() {
	}

	public static boolean handles(Recipe<?> recipe) {
		return recipe instanceof BottleRecipe || recipe instanceof ChangeRecepticalRecipe
				|| recipe instanceof FluidAwareShapelessRecipe || recipe instanceof MixingRecipe || recipe instanceof PouringRecipe;
	}

	public static ItemStack collect(GroupedItems items, Supplier<ItemStack> craft, Consumer<List<ItemStack>> receiver) {
		Capture previous = ACTIVE.get();
		ACTIVE.set(new Capture(items, receiver));
		try {
			return craft.get();
		} finally {
			if (previous == null) {
				ACTIVE.remove();
			} else {
				ACTIVE.set(previous);
			}
		}
	}

	public static ItemStack craft(GroupedItems items, CraftingRecipe recipe, RecipeInputInventory inventory,
			Function<CraftingRecipe, ItemStack> assemble) {
		Capture capture = ACTIVE.get();
		if (capture == null || capture.items() != items || !handles(recipe)) {
			return assemble.apply(recipe);
		}
		List<ItemStack> remainders = recipe.getRemainder(inventory).stream()
				.filter(stack -> !stack.isEmpty())
				.map(ItemStack::copy)
				.toList();
		ItemStack result = assemble.apply(recipe);
		if (result == null || result.isEmpty()) {
			return null;
		}
		capture.receiver().accept(remainders);
		return result;
	}

	private record Capture(GroupedItems items, Consumer<List<ItemStack>> receiver) {
	}
}
