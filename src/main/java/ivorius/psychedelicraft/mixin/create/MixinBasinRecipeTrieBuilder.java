package ivorius.psychedelicraft.mixin.create;

import com.simibubi.create.foundation.recipe.trie.AbstractIngredient;
import com.simibubi.create.foundation.recipe.trie.AbstractRecipe;
import com.simibubi.create.foundation.recipe.trie.RecipeTrie;
import ivorius.psychedelicraft.compat.create.BasinCrafting;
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
		if (BasinCrafting.handles(recipe)) {
			// defer dynamic fluid and receptacle predicates to the actual basin match
			cir.setReturnValue(new AbstractRecipe<>(recipe, Set.of(AbstractIngredient.Universal.INSTANCE)));
		}
	}
}
