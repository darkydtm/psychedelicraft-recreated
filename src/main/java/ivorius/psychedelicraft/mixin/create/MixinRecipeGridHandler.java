package ivorius.psychedelicraft.mixin.create;

import java.util.Optional;
import java.util.function.Function;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.kinetics.crafter.RecipeGridHandler;
import com.simibubi.create.content.kinetics.crafter.RecipeGridHandler.GroupedItems;

import ivorius.psychedelicraft.compat.create.MechanicalCraftingRemainders;
import net.minecraft.inventory.RecipeInputInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = RecipeGridHandler.class, remap = false)
abstract class MixinRecipeGridHandler {
	@WrapOperation(method = "tryToApplyRecipe", at = @At(value = "INVOKE", target = "Ljava/util/Optional;map(Ljava/util/function/Function;)Ljava/util/Optional;", ordinal = 0))
	private static Optional<ItemStack> psychedelicraft$captureRemainders(Optional<CraftingRecipe> selected,
			Function<CraftingRecipe, ItemStack> assemble, Operation<Optional<ItemStack>> original,
			World world, GroupedItems items, @Local(index = 2) RecipeInputInventory inventory) {
		return original.call(selected, (Function<CraftingRecipe, ItemStack>) recipe ->
				MechanicalCraftingRemainders.craft(items, recipe, inventory, assemble));
	}
}
