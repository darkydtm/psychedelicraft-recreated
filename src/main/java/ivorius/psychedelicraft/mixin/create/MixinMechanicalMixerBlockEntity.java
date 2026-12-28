package ivorius.psychedelicraft.mixin.create;

import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import ivorius.psychedelicraft.compat.create.BasinCrafting;
import ivorius.psychedelicraft.recipe.MashingRecipe;
import net.minecraft.recipe.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MechanicalMixerBlockEntity.class, remap = false)
public abstract class MixinMechanicalMixerBlockEntity {
	@Inject(method = "matchStaticFilters", at = @At("HEAD"), cancellable = true)
	private void psychedelicraft$matchStaticFilters(Recipe<?> recipe, CallbackInfoReturnable<Boolean> cir) {
		if (recipe instanceof MashingRecipe) {
			cir.setReturnValue(false);
		} else if (BasinCrafting.allowsSingleInputMixing(recipe)) {
			cir.setReturnValue(true);
		}
	}
}
