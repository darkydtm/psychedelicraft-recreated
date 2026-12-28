package ivorius.psychedelicraft.mixin.create.forge;

import com.simibubi.create.content.fluids.transfer.GenericItemFilling;
import ivorius.psychedelicraft.compat.create.forge.VesselTransfer;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GenericItemFilling.class, remap = false)
abstract class MixinGenericItemFilling {
	@Inject(method = "canItemBeFilled", at = @At("HEAD"), cancellable = true)
	private static void psychedelicraft$canFill(World world, ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
		if (VesselTransfer.handles(stack)) {
			cir.setReturnValue(VesselTransfer.canFill(stack));
		}
	}

	@Inject(method = "getRequiredAmountForItem", at = @At("HEAD"), cancellable = true)
	private static void psychedelicraft$requiredAmount(World world, ItemStack stack, @Coerce Object fluid,
			CallbackInfoReturnable<Integer> cir) throws Throwable {
		if (VesselTransfer.handles(stack)) {
			cir.setReturnValue(VesselTransfer.requiredAmount(stack, fluid));
		}
	}

	@Inject(method = "fillItem", at = @At("HEAD"), cancellable = true)
	private static void psychedelicraft$fill(World world, int amount, ItemStack stack, @Coerce Object fluid,
			CallbackInfoReturnable<ItemStack> cir) throws Throwable {
		if (VesselTransfer.handles(stack)) {
			cir.setReturnValue(VesselTransfer.fill(stack, fluid, amount));
		}
	}
}
