package ivorius.psychedelicraft.mixin.create.forge;

import com.simibubi.create.content.fluids.transfer.GenericItemEmptying;
import ivorius.psychedelicraft.compat.create.forge.VesselTransfer;
import net.createmod.catnip.data.Pair;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GenericItemEmptying.class, remap = false)
abstract class MixinGenericItemEmptying {
	@Inject(method = "canItemBeEmptied", at = @At(value = "FIELD", remap = false,
			target = "Lnet/minecraftforge/common/capabilities/ForgeCapabilities;FLUID_HANDLER_ITEM:Lnet/minecraftforge/common/capabilities/Capability;"), cancellable = true)
	private static void psychedelicraft$canEmpty(World world, ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
		if (VesselTransfer.handles(stack)) {
			cir.setReturnValue(VesselTransfer.canEmpty(stack));
		}
	}

	@Inject(method = "emptyItem", at = @At(value = "FIELD", remap = false,
			target = "Lnet/minecraftforge/common/capabilities/ForgeCapabilities;FLUID_HANDLER_ITEM:Lnet/minecraftforge/common/capabilities/Capability;"), cancellable = true)
	private static void psychedelicraft$empty(World world, ItemStack stack, boolean simulate,
			CallbackInfoReturnable<Pair<Object, ItemStack>> cir) throws Throwable {
		if (VesselTransfer.handles(stack)) {
			cir.setReturnValue(VesselTransfer.empty(stack, simulate));
		}
	}
}
