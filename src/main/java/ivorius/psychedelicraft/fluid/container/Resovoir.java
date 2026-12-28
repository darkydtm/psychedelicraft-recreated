package ivorius.psychedelicraft.fluid.container;

import java.util.function.IntConsumer;

import org.jetbrains.annotations.Nullable;

import ivorius.psychedelicraft.fluid.SimpleFluid;
import ivorius.psychedelicraft.util.NbtSerialisable;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;

/**
 * @author Sollace
 * @since 3 Jan 2023
 */
public class Resovoir implements NbtSerialisable, Inventory, FluidStore {
    private FluidContainer container;
    private MutableFluidContainer stack;
	private final FluidStorage storage = new FluidStorage();

    private final ChangeListener changeCallback;

    public Resovoir(int capacity, ChangeListener changeCallback) {
        this.container = FluidContainer.withCapacity(Items.STONE, capacity);
        this.stack = container.toMutable(Items.STONE.getDefaultStack());
        this.changeCallback = changeCallback;
    }

    public SimpleFluid getFluidType() {
        return stack.getFluid();
    }

    public void transferTo(Resovoir tank) {
        tank.stack = stack;
        stack = container.toMutable(Items.STONE.getDefaultStack());
    }

    @Override
    public MutableFluidContainer getContents() {
        return stack;
    }

	@Override
	public boolean isEmpty() {
		return stack.isEmpty();
	}

	public long getCapacity() {
		return stack.getCapacity();
	}

	public SingleSlotStorage<FluidVariant> getFluidStorage() {
		return storage;
	}

    @Override
    public int getMaxCountPerStack() {
        return 1;
    }

    @Override
    public MutableFluidContainer deposit(int levels, MutableFluidContainer input, @Nullable IntConsumer changeCallback) {
        return input.transfer((int)Math.min(getCapacity() - getLevel(), levels), stack, levelsChange -> {
            this.changeCallback.onFill(this, levelsChange);
            if (changeCallback != null) {
                changeCallback.accept(levelsChange);
            }
        });
    }

    @Override
    public MutableFluidContainer drain(int levels, MutableFluidContainer output, @Nullable IntConsumer changeCallback) {
        stack.transfer(levels, output, levelsChange -> {
            this.changeCallback.onDrain(this);
            if (changeCallback != null) {
                changeCallback.accept(levelsChange);
            }
        });
        return output;
    }

    @Override
    public void clear() {
        stack = container.toMutable(Items.STONE.getDefaultStack());
        changeCallback.onDrain(this);
    }

    @Override
    public int size() {
        return 1;
    }

    @Override
    public ItemStack getStack(int slot) {
        return getStack();
    }

    @Override
    public ItemStack removeStack(int slot, int count) {
        return ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeStack(int slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public void setStack(int slot, ItemStack stack) {
        boolean wasEmpty = isEmpty();
        int oldLevel = getLevel();
        this.stack = container.toMutable(stack);
        if (isEmpty() != wasEmpty) {
            if (wasEmpty) {
                changeCallback.onFill(this, getLevel());
            } else {
                changeCallback.onDrain(this);
            }
        } else if (oldLevel != getLevel()) {
            if (oldLevel < getLevel()) {
                changeCallback.onFill(this, getLevel() - oldLevel);
            } else {
                changeCallback.onDrain(this);
            }
        } else {
            changeCallback.onIdle(this);
        }
    }

    @Override
    public void markDirty() {
    }

    @Override
    public boolean canPlayerUse(PlayerEntity var1) {
        return true;
    }

    @Override
    public boolean isValid(int slot, ItemStack stack) {
        return !FluidContainer.of(stack).getFluid(stack).isEmpty();
    }

    @Override
    public void toNbt(NbtCompound compound) {
        compound.put("stack", stack.asStack().writeNbt(new NbtCompound()));
    }

    @Override
    public void fromNbt(NbtCompound compound) {
        stack = container.toMutable(ItemStack.fromNbt(compound.getCompound("stack")));
    }

	private record FluidSnapshot(MutableFluidContainer contents, @Nullable MutableFluidContainer before) { }

	private final class FluidStorage extends SnapshotParticipant<FluidSnapshot> implements SingleSlotStorage<FluidVariant> {
		@Nullable
		private MutableFluidContainer before;

		@Override
		public long insert(FluidVariant resource, long maxAmount, TransactionContext transaction) {
			StoragePreconditions.notBlankNotNegative(resource, maxAmount);
			int amount = VariantMarshal.toLevels(maxAmount, stack.getCapacity() - getLevel());
			if (amount == 0 || (!isEmpty() && !resource.equals(getResource()))) {
				return 0;
			}

			MutableFluidContainer updated = stack.copy();
			VariantMarshal.setFluid(updated, resource, getLevel() + amount);
			if (!resource.equals(VariantMarshal.packFluid(updated))) {
				return 0;
			}
			updateContents(updated, transaction);
			return VariantMarshal.toDroplets(amount);
		}

		@Override
		public long extract(FluidVariant resource, long maxAmount, TransactionContext transaction) {
			StoragePreconditions.notBlankNotNegative(resource, maxAmount);
			int amount = VariantMarshal.toLevels(maxAmount, getLevel());
			if (amount == 0 || !resource.equals(getResource())) {
				return 0;
			}

			updateContents(stack.copy().decrement(amount), transaction);
			return VariantMarshal.toDroplets(amount);
		}

		@Override
		public boolean isResourceBlank() {
			return isEmpty();
		}

		@Override
		public FluidVariant getResource() {
			return VariantMarshal.packFluid(stack);
		}

		@Override
		public long getAmount() {
			return VariantMarshal.toDroplets(getLevel());
		}

		@Override
		public long getCapacity() {
			return VariantMarshal.toDroplets(stack.getCapacity());
		}

		private void updateContents(MutableFluidContainer updated, TransactionContext transaction) {
			// replace the contents instead of mutating the values held by snapshots
			updateSnapshots(transaction);
			if (before == null) {
				before = stack;
			}
			stack = updated;
		}

		@Override
		protected FluidSnapshot createSnapshot() {
			return new FluidSnapshot(stack, before);
		}

		@Override
		protected void readSnapshot(FluidSnapshot snapshot) {
			stack = snapshot.contents();
			before = snapshot.before();
		}

		@Override
		protected void onFinalCommit() {
			MutableFluidContainer original = before;
			before = null;
			int difference = getLevel() - original.getLevel();
			if (!original.isEmpty() && !isEmpty() && !VariantMarshal.packFluid(original).equals(getResource())) {
				changeCallback.onReplace(Resovoir.this);
			} else if (difference < 0) {
				changeCallback.onDrain(Resovoir.this);
			} else if (difference > 0) {
				changeCallback.onFill(Resovoir.this, difference);
			}
		}
	}

    public interface ChangeListener {
        void onDrain(Resovoir resovoir);

        void onFill(Resovoir resovoir, int amountFilled);

		default void onReplace(Resovoir resovoir) {
			onFill(resovoir, resovoir.getLevel());
		}

        default void onIdle(Resovoir resovoir) {

        }
    }
}
