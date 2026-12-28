package ivorius.psychedelicraft.mixin.create;

import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.simibubi.create.content.kinetics.crafter.MechanicalCrafterBlockEntity;
import com.simibubi.create.content.kinetics.crafter.RecipeGridHandler;
import com.simibubi.create.content.kinetics.crafter.RecipeGridHandler.GroupedItems;

import ivorius.psychedelicraft.compat.create.MechanicalCraftingRemainders;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Desc;

@Mixin(value = MechanicalCrafterBlockEntity.class, remap = false)
abstract class MixinMechanicalCrafterBlockEntity {
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", desc = @Desc(owner = RecipeGridHandler.class, value = "tryToApplyRecipe", args = {World.class, GroupedItems.class}, ret = ItemStack.class), remap = false))
	private ItemStack psychedelicraft$collectRemainders(World world, GroupedItems items, Operation<ItemStack> original,
			@Share("psychedelicraft$remainders") LocalRef<List<ItemStack>> remainders) {
		return MechanicalCraftingRemainders.collect(items, () -> original.call(world, items), remainders::set);
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Ljava/util/Collection;forEach(Ljava/util/function/Consumer;)V"))
	private void psychedelicraft$emitRemainders(Collection<ItemStack> stacks, Consumer<ItemStack> consumer,
			Operation<Void> original, @Local(index = 4) List<ItemStack> containers,
			@Share("psychedelicraft$remainders") LocalRef<List<ItemStack>> remainders) {
		if (remainders.get() == null) {
			original.call(stacks, consumer);
		} else {
			containers.addAll(remainders.get());
		}
	}
}
