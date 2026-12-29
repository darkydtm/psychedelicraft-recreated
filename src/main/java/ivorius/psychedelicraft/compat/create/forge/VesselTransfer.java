package ivorius.psychedelicraft.compat.create.forge;

import ivorius.psychedelicraft.Psychedelicraft;
import ivorius.psychedelicraft.fluid.FluidVolumes;
import ivorius.psychedelicraft.fluid.container.FluidTransferUtils;
import ivorius.psychedelicraft.item.component.ItemFluids;
import ivorius.psychedelicraft.item.component.ItemFluidsMixture;
import ivorius.psychedelicraft.item.component.PSComponents;
import ivorius.psychedelicraft.util.compat.StackCompat;
import net.createmod.catnip.data.Pair;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.fluid.Fluid;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

public final class VesselTransfer {
	private static final int BUCKET_MILLIBUCKETS = 1000;
	private static final int DROPLETS_PER_MILLIBUCKET = FluidVolumes.BUCKET / BUCKET_MILLIBUCKETS;
	private static final ForgeFluid FORGE = ForgeFluid.resolve();

	private VesselTransfer() {
	}

	public static boolean handles(ItemStack stack) {
		return FORGE != null && !stack.isEmpty()
				&& (stack.isOf(Items.BOWL) || PSComponents.FLUID_CAPACITY.itemDefaults().containsKey(stack.getItem()));
	}

	public static boolean canFill(ItemStack stack) {
		return fillAmount(stack) > 0;
	}

	public static int requiredAmount(ItemStack stack, Object fluid) throws Throwable {
		int amount = fillAmount(stack);
		return planFill(stack, fluid, amount).isEmpty() ? -1 : amount;
	}

	public static ItemStack fill(ItemStack stack, Object fluid, int amount) throws Throwable {
		if (amount != fillAmount(stack)) {
			return ItemStack.EMPTY;
		}
		ItemStack filled = planFill(stack, fluid, amount);
		if (!filled.isEmpty()) {
			FORGE.shrinkAmount.invoke(fluid, amount);
			stack.decrement(1);
		}
		return filled;
	}

	public static boolean canEmpty(ItemStack stack) {
		ItemFluids contents = ItemFluids.direct(stack);
		return !planDrain(stack, contents.toTransferVariant(), drainAmount(contents)).isEmpty();
	}

	public static Pair<Object, ItemStack> empty(ItemStack stack, boolean simulate) throws Throwable {
		ItemFluids contents = ItemFluids.direct(stack);
		int amount = drainAmount(contents);
		FluidVariant variant = contents.toTransferVariant();
		ItemStack remainder = planDrain(stack, variant, amount);
		if (remainder.isEmpty()) {
			return Pair.of(FORGE.emptyStack.invoke(), ItemStack.EMPTY);
		}
		Object fluid = FORGE.newStack.invoke(variant.getFluid(), amount, variant.copyNbt());
		if (!simulate) {
			stack.decrement(1);
		}
		return Pair.of(fluid, remainder);
	}

	private static int fillAmount(ItemStack stack) {
		if (!ItemFluidsMixture.of(stack).isEmpty()) {
			return 0;
		}
		var capacity = StackCompat.get(stack, PSComponents.FLUID_CAPACITY);
		int limit = stack.isOf(Items.BOWL) ? FluidVolumes.BOWL : capacity == null ? 0 : capacity.capacity();
		int remaining = limit - ItemFluids.direct(stack).amount();
		return Math.min(BUCKET_MILLIBUCKETS, toMillibuckets(remaining));
	}

	private static ItemStack planFill(ItemStack stack, Object fluid, int amount) throws Throwable {
		if (amount <= 0 || (int)FORGE.getAmount.invoke(fluid) < amount) {
			return ItemStack.EMPTY;
		}
		FluidVariant variant = FluidVariant.of((Fluid)FORGE.getFluid.invoke(fluid), (NbtCompound)FORGE.getTag.invoke(fluid));
		return exchange(stack, variant, amount, true);
	}

	private static int drainAmount(ItemFluids contents) {
		return Math.min(BUCKET_MILLIBUCKETS, toMillibuckets(contents.amount()));
	}

	private static ItemStack planDrain(ItemStack stack, FluidVariant variant, int amount) {
		return amount == 0 ? ItemStack.EMPTY : exchange(stack, variant, amount, false);
	}

	private static int toMillibuckets(int droplets) {
		return droplets > 0 && droplets % DROPLETS_PER_MILLIBUCKET == 0 ? droplets / DROPLETS_PER_MILLIBUCKET : 0;
	}

	@SuppressWarnings("deprecation")
	private static ItemStack exchange(ItemStack stack, FluidVariant fluid, int millibuckets, boolean insert) {
		if (fluid.isBlank()) {
			return ItemStack.EMPTY;
		}
		ItemStack single = stack.copyWithCount(1);
		var context = FluidTransferUtils.standalone(single);
		var storage = FluidTransferUtils.getAsStorage(single, context).orElse(null);
		if (storage == null) {
			return ItemStack.EMPTY;
		}
		long droplets = (long)millibuckets * DROPLETS_PER_MILLIBUCKET;
		// inspect the detached replacement before the uncommitted exchange rolls back
		try (Transaction transaction = Transaction.openNested(Transaction.getCurrentUnsafe())) {
			long moved = insert ? storage.insert(fluid, droplets, transaction) : storage.extract(fluid, droplets, transaction);
			return moved == droplets && context.getStack().getCount() == 1 ? context.getStack().copy() : ItemStack.EMPTY;
		}
	}

	private record ForgeFluid(MethodHandle newStack, MethodHandle emptyStack, MethodHandle getFluid, MethodHandle getTag,
			MethodHandle getAmount, MethodHandle shrinkAmount) {
		private static ForgeFluid resolve() {
			try {
				Class<?> stack = Class.forName("net.minecraftforge.fluids.FluidStack", false, VesselTransfer.class.getClassLoader());
				var lookup = MethodHandles.publicLookup();
				return new ForgeFluid(
						lookup.findConstructor(stack, MethodType.methodType(void.class, Fluid.class, int.class, NbtCompound.class)),
						lookup.findStaticGetter(stack, "EMPTY", stack),
						lookup.findVirtual(stack, "getFluid", MethodType.methodType(Fluid.class)),
						lookup.findVirtual(stack, "getTag", MethodType.methodType(NbtCompound.class)),
						lookup.findVirtual(stack, "getAmount", MethodType.methodType(int.class)),
						lookup.findVirtual(stack, "shrink", MethodType.methodType(void.class, int.class)));
			} catch (ReflectiveOperationException | LinkageError e) {
				Psychedelicraft.LOGGER.warn("Could not bind Create vessel fluid methods", e);
				return null;
			}
		}
	}
}
