package ivorius.psychedelicraft.fluid.container;

import ivorius.psychedelicraft.fluid.FluidVolumes;
import ivorius.psychedelicraft.fluid.PSFluids;
import ivorius.psychedelicraft.item.FilledBucketItem;
import ivorius.psychedelicraft.item.component.FluidCapacity;
import ivorius.psychedelicraft.item.component.ItemFluids;
import ivorius.psychedelicraft.item.component.ItemFluidsMixture;
import ivorius.psychedelicraft.item.component.PSComponents;
import ivorius.psychedelicraft.util.compat.StackCompat;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.FullItemFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.InsertionOnlyStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/**
 * Interop layer with Fabric's "experimental" transfer api.
 */
public final class VariantMarshal {
    public static void bootstrap() {
        FluidStorage.GENERAL_COMBINED_PROVIDER.register(context -> {
            ItemStack stack = context.getItemVariant().toStack();
			if (StackCompat.get(stack, PSComponents.FLUID_CAPACITY) != null && ItemFluidsMixture.of(stack).isEmpty()) {
				return new ItemFluidsStorage(context);
			}
            if (stack.isOf(Items.MILK_BUCKET)) {
                return new FullItemFluidStorage(context, Items.BUCKET, FluidVariant.of(PSFluids.MILK.getPhysical().getStandingFluid()), FluidConstants.BUCKET);
            }
            return null;
        });
		registerEmptyContainer(Items.GLASS_BOTTLE, FluidVolumes.GLASS_BOTTLE);
		registerEmptyContainer(Items.BOWL, FluidVolumes.BOWL);
        FilledBucketItem.registerDispenserBehaviour(Items.MILK_BUCKET);
    }

	private static void registerEmptyContainer(Item empty, int capacity) {
		FluidStorage.GENERAL_COMBINED_PROVIDER.register(context -> {
			if (!context.getItemVariant().isOf(empty)) {
				return null;
			}
			return (InsertionOnlyStorage<FluidVariant>)(resource, maxAmount, transaction) -> {
				StoragePreconditions.notBlankNotNegative(resource, maxAmount);
				if (maxAmount < capacity || !context.getItemVariant().isOf(empty)
						|| (empty == Items.GLASS_BOTTLE && resource.isOf(Fluids.WATER))) {
					return 0;
				}
				ItemFluids contents = ItemFluids.of(resource, capacity);
				if (!resource.equals(contents.toTransferVariant())) {
					return 0;
				}
				ItemStack stack = context.getItemVariant().toStack();
				ItemStack filled = RecepticalHandler.get(stack).toFilled(stack, contents);
				if (!contents.equals(ItemFluids.of(filled))) {
					return 0;
				}
				return context.exchange(ItemVariant.of(filled), 1, transaction) == 1 ? capacity : 0;
			};
		});
	}

    public static final class FabricTransaction implements ItemFluids.Transaction {
        private ItemStack stack;
        private ItemFluids fluids;

        public FabricTransaction(ItemStack stack) {
            this.stack = stack;
        }

        @Override
        public int capacity() {
            return (int)FluidTransferUtils.getCapacity(stack);
        }

        @Override
        public ItemFluids fluids() {
            if (fluids == null) {
                fluids = FluidTransferUtils.getContents(stack).map(contents -> {
                    return ItemFluids.of(contents.getRight(), contents.getLeft().intValue());
                }).orElse(ItemFluids.EMPTY);
            }
            return fluids;
        }

        @Override
        public ItemFluids withdraw(int amount) {
            var result = FluidTransferUtils.extract(stack, amount);
            if (result.getRight().isEmpty() && fluids.amount() > 0) {
                // Fabric's transfer api doesn't support partial withdrawl!!!!
                // We have to simulate it now. F$*#$
                ItemFluids.Transaction t = new ItemFluids.DirectTransaction(stack, capacity(), fluids);
                ItemFluids removed = t.withdraw(amount);
                stack = t.toItemStack();
                fluids = t.fluids();
                return removed;
            }
            stack = result.getLeft();
            fluids = null;
            return result.getRight().map(fluid -> {
                return ItemFluids.of(fluid.getRight(), fluid.getLeft().intValue());
            }).orElse(ItemFluids.EMPTY);
        }

        @Override
        public ItemFluids deposit(ItemFluids fluids, int maxAmount) {
            maxAmount = Math.min(maxAmount, fluids.amount());
            var result = FluidTransferUtils.deposit(stack, fluids.toVariant(), maxAmount);
            if (fluids().amount() < capacity() && result.getRight() == maxAmount) {
                // Fabric's transfer api doesn't support partial deposits!!!!
                // We have to simulate it now. F$*#$
                ItemFluids.Transaction t = new ItemFluids.DirectTransaction(stack, capacity(), this.fluids);
                ItemFluids remainder = t.deposit(fluids, maxAmount);
                stack = t.toItemStack();
                fluids = t.fluids();
                return remainder;
            }
            stack = result.getLeft();
            this.fluids = null;
            maxAmount -= result.getRight().intValue();
            return fluids.ofAmount(fluids.amount() - maxAmount);
        }

        @Override
        public ItemStack toItemStack() {
            return stack;
        }
    }

    interface FabricResovoir extends SingleSlotStorage<FluidVariant> {

        ItemFluids getContents();

        @Override
        default boolean isResourceBlank() {
            return getContents().isEmpty();
        }

        @Override
		default FluidVariant getResource() {
			return getContents().toTransferVariant();
		}

        @Override
        default long getAmount() {
            return getContents().amount();
        }
    }

    public static final class ItemFluidsStorage implements FabricResovoir {
		private final ContainerItemContext context;
		private final Item item;

		public ItemFluidsStorage(ContainerItemContext context) {
			this.context = context;
			this.item = context.getItemVariant().getItem();
		}

		@Override
		public ItemFluids getContents() {
			return ItemFluids.direct(getCurrentStack());
		}

		private ItemStack getCurrentStack() {
			if (!context.getItemVariant().isOf(item)) {
				return ItemStack.EMPTY;
			}
			ItemStack stack = context.getItemVariant().toStack();
			return ItemFluidsMixture.of(stack).isEmpty() ? stack : ItemStack.EMPTY;
		}

		@Override
		public long insert(FluidVariant resource, long maxAmount, TransactionContext transaction) {
			StoragePreconditions.notBlankNotNegative(resource, maxAmount);
			ItemFluids contents = getContents();
			int amount = (int)Math.min(maxAmount, Math.max(0, getCapacity() - contents.amount()));
			if (amount == 0 || (!contents.isEmpty() && !resource.equals(contents.toTransferVariant()))) {
				return 0;
			}
			ItemFluids incoming = ItemFluids.of(resource, amount);
			if (!resource.equals(incoming.toTransferVariant())) {
				return 0;
			}
			return exchange(incoming.ofAmount(contents.amount() + amount), amount, transaction);
		}

		@Override
		public long extract(FluidVariant resource, long maxAmount, TransactionContext transaction) {
			StoragePreconditions.notBlankNotNegative(resource, maxAmount);
			ItemFluids contents = getContents();
			int amount = (int)Math.min(maxAmount, contents.amount());
			if (amount == 0 || !resource.equals(contents.toTransferVariant())) {
				return 0;
			}
			return exchange(contents.ofAmount(contents.amount() - amount), amount, transaction);
		}

		private long exchange(ItemFluids contents, int amount, TransactionContext transaction) {
			ItemStack updated = ItemFluids.set(getCurrentStack(), contents);
			if (!contents.equals(ItemFluids.of(updated))) {
				return 0;
			}
			return context.exchange(ItemVariant.of(updated), 1, transaction) == 1 ? amount : 0;
		}

		@Override
		public long getCapacity() {
			FluidCapacity capacity = StackCompat.get(getCurrentStack(), PSComponents.FLUID_CAPACITY);
			return capacity == null ? 0 : capacity.capacity();
		}
    }
}
