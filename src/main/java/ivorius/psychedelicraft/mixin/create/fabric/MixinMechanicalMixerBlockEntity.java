package ivorius.psychedelicraft.mixin.create.fabric;

import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import ivorius.psychedelicraft.compat.create.fabric.BasinCrafting;
import net.minecraft.recipe.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MechanicalMixerBlockEntity.class, remap = false)
public abstract class MixinMechanicalMixerBlockEntity {
	@Inject(method = "matchStaticFilters", at = @At("HEAD"), cancellable = true)
	private void psychedelicraft$matchStaticFilters(Recipe<?> recipe, CallbackInfoReturnable<Boolean> cir) {
		if (BasinCrafting.allowsSingleInputMixing(recipe)) {
			cir.setReturnValue(true);
		}
	}
}
