package ivorius.psychedelicraft.mixin.create.fabric;

import com.simibubi.create.foundation.recipe.trie.AbstractIngredient;
import com.simibubi.create.foundation.recipe.trie.AbstractRecipe;
import com.simibubi.create.foundation.recipe.trie.RecipeTrie;
import ivorius.psychedelicraft.recipe.PouringRecipe;
import net.minecraft.recipe.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

@Mixin(value = RecipeTrie.Builder.class, remap = false)
public abstract class MixinBasinRecipeTrieBuilder {
	@Inject(method = "createRecipe", at = @At("HEAD"), cancellable = true)
	private void psychedelicraft$createRecipe(Recipe<?> recipe, CallbackInfoReturnable<AbstractRecipe<?>> cir) {
		if (recipe instanceof PouringRecipe) {
			// index a special recipe without a static ingredient list
			cir.setReturnValue(new AbstractRecipe<>(recipe, Set.of(AbstractIngredient.Universal.INSTANCE)));
		}
	}
}
