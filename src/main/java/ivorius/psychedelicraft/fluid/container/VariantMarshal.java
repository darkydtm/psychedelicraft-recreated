package ivorius.psychedelicraft.fluid.container;

import java.util.Optional;
import java.util.function.Supplier;

import com.google.common.base.Suppliers;

import ivorius.psychedelicraft.fluid.FluidVolumes;
import ivorius.psychedelicraft.fluid.SimpleFluid;
import ivorius.psychedelicraft.fluid.physical.PlacedFluid;
import ivorius.psychedelicraft.item.FlaskItem;
import ivorius.psychedelicraft.item.PSItems;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.InsertionOnlyStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;

/**
 * Interop layer with Fabric's "experimental" transfer api.
 */
public final class VariantMarshal {
	private static final long DROPLETS_PER_LEVEL = FluidConstants.BUCKET / FluidVolumes.BUCKET;

    static void bootstrap() {
		FluidStorage.GENERAL_COMBINED_PROVIDER.register(context -> {
			if (context.getItemVariant().getItem() instanceof FluidContainer container) {
				boolean refillable = container instanceof FlaskItem || container == PSItems.WOODEN_MUG
						|| container == PSItems.STONE_CUP || container == PSItems.GLASS_CHALICE
						|| container == PSItems.SHOT_GLASS || container == PSItems.BOTTLE;
				ItemFluidStorage storage = new ItemFluidStorage(context, container, refillable);
				if (storage.supportsInsertion() || !storage.isResourceBlank()) {
					return storage;
				}
			}
			return null;
		});
		registerEmptyContainer(Items.BUCKET, PSItems.FILLED_BUCKET);
		registerEmptyContainer(Items.GLASS_BOTTLE, PSItems.FILLED_GLASS_BOTTLE);
		registerEmptyContainer(Items.BOWL, PSItems.FILLED_BOWL);
    }

	private static void registerEmptyContainer(Item empty, FluidContainer filled) {
		FluidStorage.combinedItemApiProvider(empty).register(context -> new InsertionOnlyStorage<>() {
			@Override
			public long insert(FluidVariant resource, long maxAmount, TransactionContext transaction) {
				StoragePreconditions.notBlankNotNegative(resource, maxAmount);
				int capacity = filled.getMaxCapacity();
				long amount = toDroplets(capacity);
				if (maxAmount < amount || !context.getItemVariant().isOf(empty)
						|| !(resource.getFluid() instanceof PlacedFluid placed) || placed.getType().isEmpty()
						|| (empty != Items.BUCKET && !placed.getType().isSuitableContainer(filled))) {
					return 0;
				}
				MutableFluidContainer contents = filled.toMutable(context.getItemVariant().toStack());
				setFluid(contents, resource, capacity);
				if (!resource.equals(packFluid(contents))) {
					return 0;
				}
				return context.exchange(ItemVariant.of(contents.asStack()), 1, transaction) == 1 ? amount : 0;
			}
		});
	}

	public static FluidVariant packFluid(MutableFluidContainer contents) {
		return contents.isEmpty() ? FluidVariant.blank()
				: FluidVariant.of(contents.getFluid().getPhysical().getStandingFluid(), contents.getVariantAttributes());
	}

	static long toDroplets(int levels) {
		return levels * DROPLETS_PER_LEVEL;
	}

	static int toLevels(long droplets, int limit) {
		return (int)Math.min(droplets / DROPLETS_PER_LEVEL, Math.max(0, limit));
	}

	static MutableFluidContainer setFluid(MutableFluidContainer contents, FluidVariant resource, int level) {
		return contents.withFluid(SimpleFluid.forVanilla(resource.getFluid())).withLevel(level).withVariantAttributes(resource.getNbt());
	}

    public static MutableFluidContainer unpackFluid(ItemVariant container, FluidVariant contents, long level) {
        return unpackFluid(container.toStack(), contents, level);
    }

    public static MutableFluidContainer unpackFluid(ItemStack container, FluidVariant contents, long level) {
		MutableFluidContainer result = MutableFluidContainer.of(container);
		return setFluid(result, contents, (int)Math.max(0, Math.min(level, result.getCapacity())));
    }

    public static Optional<ViewBasedFluidContainer> probeContents(ItemStack stack) {
        return Optional.of(stack).filter(s -> {
            var storage = FluidStorage.ITEM.find(s, ContainerItemContext.withConstant(s.copy()));
            return storage != null && storage.iterator().hasNext();
        }).map(ViewBasedFluidContainer::new);
    }

    public static class ViewBasedFluidContainer implements FluidContainer {
        private final Item item;
        private final Supplier<MutableFluidContainer> blankView;
        private final Supplier<Item> empty;

        ViewBasedFluidContainer(ItemStack stack) {
            this.item = stack.getItem();
            this.blankView = Suppliers.memoize(() -> toMutable(item.getDefaultStack()));
            empty = Suppliers.memoize(() -> toMutable(stack.copy()).drain(getMaxCapacity()).asStack().getItem());
        }

        @Override
        public MutableFluidContainer toMutable(ItemStack stack) {
            var context = ContainerItemContext.withConstant(stack.copy());
            var storage = FluidStorage.ITEM.find(stack, context);
            var view = storage.iterator().next();
            return new Mutable(this, context, storage, view);
        }

        @Override
        public SimpleFluid getFluid(ItemStack stack) {
            return toMutable(stack).getFluid();
        }

        @Override
        public int getLevel(ItemStack stack) {
            return toMutable(stack).getLevel();
        }

        @Override
        public int getMaxCapacity() {
            return blankView.get().getCapacity();
        }

        @Override
        public Item asEmpty() {
            return empty.get();
        }

        @Override
        public Item asItem() {
            return item;
        }

        private static class Mutable extends MutableFluidContainer {
            private ContainerItemContext context;
            private Storage<FluidVariant> storage;
            private StorageView<FluidVariant> view;

            Mutable(ViewBasedFluidContainer container, ContainerItemContext context, Storage<FluidVariant> storage, StorageView<FluidVariant> view) {
                super(container,
                        SimpleFluid.forVanilla(view.getResource().getFluid()),
                        (int)view.getAmount(),
                        FluidContainer.EMPTY_NBT,
                        FluidContainer.EMPTY_NBT
                );
                this.context = context;
                this.storage = storage;
                this.view = view;
            }

            @Override
            public MutableFluidContainer copy() {
                ItemStack stack = asStack();
                return probeContents(stack).map(i -> i.toMutable(stack)).orElseGet(() -> super.copy());
            }

            @Override
            public int getCapacity() {
                return (int)view.getCapacity();
            }

            @Override
            public ItemStack asStack() {
                commitChanges();
                // convert whatever it is into a stack
                return context.getItemVariant().toStack((int)context.getAmount());
            }

            @Override
            public MutableFluidContainer withAttributes(NbtCompound attributes) {
                // Attribute transfers not supported
                return this;
            }

            private void commitChanges() {
                long oldLevel = view.getAmount();
                FluidVariant oldFluid = view.getResource();

                long newLevel = getLevel();
                FluidVariant newFluid = FluidVariant.of(getFluid().getPhysical().getStandingFluid());

                if (oldLevel != newLevel || !oldFluid.equals(newFluid)) {
                    try (var transaction = Transaction.openOuter()) {
                        // drain everything out
                        view.extract(oldFluid, oldLevel, transaction);
                        // insert new contents
                        if (!isEmpty()) {
                            storage.insert(newFluid, newLevel, transaction);
                        }
                        view = storage.iterator().next();
                        // transaction
                        transaction.commit();
                    }
                }
            }
        }
    }

	private record ItemFluidStorage(ContainerItemContext context, FluidContainer container, boolean refillable) implements SingleSlotStorage<FluidVariant> {
		private boolean hasContainer() {
			return context.getItemVariant().isOf(container.asItem());
		}

		private MutableFluidContainer getContents() {
			return container.toMutable(context.getItemVariant().toStack());
		}

		@Override
		public boolean supportsInsertion() {
			return refillable;
		}

		@Override
		public long insert(FluidVariant resource, long maxAmount, TransactionContext transaction) {
			StoragePreconditions.notBlankNotNegative(resource, maxAmount);
			if (!refillable || !hasContainer()) {
				return 0;
			}
			MutableFluidContainer contents = getContents();
			int amount = toLevels(maxAmount, contents.getCapacity() - contents.getLevel());
			if (amount == 0 || (!contents.isEmpty() && !resource.equals(packFluid(contents)))
					|| (!(container instanceof FlaskItem) && !contents.canReceive(SimpleFluid.forVanilla(resource.getFluid())))) {
				return 0;
			}
			setFluid(contents, resource, contents.getLevel() + amount);
			return resource.equals(packFluid(contents)) ? exchange(contents, amount, transaction) : 0;
		}

		@Override
		public long extract(FluidVariant resource, long maxAmount, TransactionContext transaction) {
			StoragePreconditions.notBlankNotNegative(resource, maxAmount);
			if (!hasContainer()) {
				return 0;
			}
			MutableFluidContainer contents = getContents();
			int amount = toLevels(maxAmount, contents.getLevel());
			return amount > 0 && (refillable || amount == contents.getLevel()) && resource.equals(packFluid(contents))
					? exchange(contents.decrement(amount), amount, transaction) : 0;
		}

		private long exchange(MutableFluidContainer contents, int amount, TransactionContext transaction) {
			ItemStack updated = contents.asStack();
			if (contents.isEmpty()) {
				NbtCompound tag = context.getItemVariant().copyNbt();
				if (tag != null) {
					tag.remove("fluid");
					updated.setNbt(tag.isEmpty() ? null : tag);
				}
			}
			return context.exchange(ItemVariant.of(updated), 1, transaction) == 1 ? toDroplets(amount) : 0;
		}

		@Override
		public boolean isResourceBlank() {
			return getResource().isBlank();
		}

		@Override
		public FluidVariant getResource() {
			return hasContainer() ? packFluid(getContents()) : FluidVariant.blank();
		}

		@Override
		public long getAmount() {
			return hasContainer() ? toDroplets(getContents().getLevel()) : 0;
		}

		@Override
		public long getCapacity() {
			return refillable ? toDroplets(container.getMaxCapacity()) : getAmount();
		}
	}
}
