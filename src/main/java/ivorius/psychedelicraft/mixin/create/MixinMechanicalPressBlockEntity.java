package ivorius.psychedelicraft.mixin.create;

import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import ivorius.psychedelicraft.compat.create.BasinCrafting;
import ivorius.psychedelicraft.recipe.FluidAwareShapelessRecipe;
import ivorius.psychedelicraft.recipe.MashingRecipe;
import net.minecraft.recipe.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MechanicalPressBlockEntity.class, remap = false)
public abstract class MixinMechanicalPressBlockEntity {
	@Inject(method = "canCompress", at = @At("HEAD"), cancellable = true)
	private static void psychedelicraft$canCompress(Recipe<?> recipe, CallbackInfoReturnable<Boolean> cir) {
		if (recipe instanceof MashingRecipe) {
			cir.setReturnValue(false);
		} else if (recipe instanceof FluidAwareShapelessRecipe fluidAware) {
			cir.setReturnValue(BasinCrafting.canCompress(fluidAware));
		}
	}
}
