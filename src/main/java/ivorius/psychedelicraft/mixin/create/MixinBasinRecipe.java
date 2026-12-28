package ivorius.psychedelicraft.mixin.create;

import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import ivorius.psychedelicraft.compat.create.CreateMixinPlugin;
import ivorius.psychedelicraft.compat.create.MechanicalCraftingRemainders;
import ivorius.psychedelicraft.compat.create.fabric.BasinCrafting;
import ivorius.psychedelicraft.recipe.BottleRecipe;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.recipe.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Desc;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BasinRecipe.class, remap = false)
abstract class MixinBasinRecipe {
	@Inject(method = "match", at = @At("HEAD"), cancellable = true)
	private static void psychedelicraft$match(BasinBlockEntity basin, Recipe<?> recipe, CallbackInfoReturnable<Boolean> cir) {
		psychedelicraft$applyCustom(basin, recipe, true, cir);
	}

	@Inject(target = @Desc(value = "apply", args = {BasinBlockEntity.class, Recipe.class, boolean.class}, ret = boolean.class),
			at = @At("HEAD"), cancellable = true)
	private static void psychedelicraft$apply(BasinBlockEntity basin, Recipe<?> recipe, boolean simulate, CallbackInfoReturnable<Boolean> cir) {
		psychedelicraft$applyCustom(basin, recipe, simulate, cir);
	}

	@Unique
	private static void psychedelicraft$applyCustom(BasinBlockEntity basin, Recipe<?> recipe, boolean simulate, CallbackInfoReturnable<Boolean> cir) {
		if (recipe instanceof CraftingRecipe crafting && MechanicalCraftingRemainders.handles(recipe)) {
			// bypass preview outputs and non-transactional insertion on forge
			cir.setReturnValue(!(recipe instanceof BottleRecipe) && CreateMixinPlugin.isFabricCreate()
					&& BasinCrafting.apply(basin, crafting, simulate));
		}
	}
}
