package ivorius.psychedelicraft.fluid.container;

import ivorius.psychedelicraft.item.component.ItemFluids;
import ivorius.psychedelicraft.util.NbtSerialisable;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.util.math.MathHelper;

/**
 * @author Sollace
 * @since 3 Jan 2023
 */
public class Resovoir implements NbtSerialisable, VariantMarshal.FabricResovoir {
    public static final Resovoir EMPTY = new Resovoir(0, (r, l) -> {}) {
        @Override
        public void fromNbt(NbtCompound compound) {

        }
    };
    private ItemFluids fluids;
    private final int capacity;

    private final ChangeListener changeCallback;
	private final FluidTransfer transfer = new FluidTransfer();

    public Resovoir(int capacity, ChangeListener changeCallback) {
        this(capacity, changeCallback, ItemFluids.EMPTY);
    }

    public Resovoir(int capacity, ChangeListener changeCallback, ItemFluids fluids) {
        this.capacity = capacity;
        this.changeCallback = changeCallback;
        this.fluids = fluids;
    }

    @Override
    public ItemFluids getContents() {
        return fluids;
    }

    public void setContents(ItemFluids fluids) {
        setContents(fluids, true);
    }

    public void setContents(ItemFluids fluids, boolean notify) {
        int amount = this.fluids.amount();
        this.fluids = fluids.ofAmount(Math.min(fluids.amount(), capacity));
        if (notify) {
            changeCallback.onLevelChange(this, this.fluids.amount() - amount);
        }
    }

    @Override
    public long getCapacity() {
        return capacity;
    }

    public ItemStack deposit(ItemStack stack) {
        ItemFluids.Transaction t = ItemFluids.Transaction.begin(stack);
        deposit(t, t.capacity());
        return t.toItemStack();
    }

    public int deposit(ItemFluids stack) {
        if (fluids.amount() >= capacity || stack.isEmpty() || !fluids.canCombine(stack)) {
            return 0;
        }

        int transferred = MathHelper.clamp(Math.max(0, capacity - fluids.amount()), 0, stack.amount());
        if (transferred > 0) {
            fluids = stack.ofAmount(fluids.amount() + transferred);
            changeCallback.onLevelChange(this, transferred);
        }

        return transferred;
    }

    public ItemFluids drain(int maxAmount) {
        ItemFluids extracted = fluids.ofAmount(Math.min(maxAmount, fluids.amount()));
        if (extracted.amount() > 0) {
            fluids = fluids.ofAmount(fluids.amount() - extracted.amount());
            changeCallback.onLevelChange(this, -extracted.amount());
        }

        return extracted;
    }

    public int deposit(ItemFluids.Transaction from, int maxAmount) {
        if (fluids.amount() >= capacity || from.fluids().isEmpty() || !fluids.canCombine(from.fluids())) {
            return 0;
        }

        ItemFluids transferred = from.withdraw(Math.min(Math.max(0, capacity - fluids.amount()), maxAmount));
        fluids = transferred.ofAmount(fluids.amount() + transferred.amount());
        if (transferred.amount() > 0) {
            changeCallback.onLevelChange(this, transferred.amount());
        }

        return transferred.amount();
    }

    public int withdraw(ItemFluids.Transaction output, int maxAmount) {
        if (fluids.isEmpty() || output.fluids().amount() >= output.capacity() || !fluids.canCombine(output.fluids())) {
            return 0;
        }
        int initialAmount = fluids.amount();
        fluids = output.deposit(fluids, maxAmount);
        int transferred = initialAmount - fluids.amount();
        if (transferred > 0) {
            changeCallback.onLevelChange(this, -transferred);
        }
        return transferred;
    }

	@Override
	public long insert(FluidVariant resource, long maxAmount, TransactionContext transaction) {
		StoragePreconditions.notBlankNotNegative(resource, maxAmount);
		int accepted = (int)Math.min(maxAmount, Math.max(0, capacity - fluids.amount()));
		if (accepted == 0 || (!fluids.isEmpty() && !resource.equals(getResource()))) {
			return 0;
		}
		ItemFluids incoming = ItemFluids.of(resource, accepted);
		if (!resource.equals(incoming.toTransferVariant())) {
			return 0;
		}
		transfer.updateContents(incoming.ofAmount(fluids.amount() + accepted), transaction);
		return accepted;
	}

	@Override
	public long extract(FluidVariant resource, long maxAmount, TransactionContext transaction) {
		StoragePreconditions.notBlankNotNegative(resource, maxAmount);
		int provided = (int)Math.min(maxAmount, fluids.amount());
		if (provided == 0 || !resource.equals(getResource())) {
			return 0;
		}
		transfer.updateContents(fluids.ofAmount(fluids.amount() - provided), transaction);
		return provided;
	}

	private record Snapshot(ItemFluids contents, ItemFluids beforeTransfer) { }

	private final class FluidTransfer extends SnapshotParticipant<Snapshot> {
		private ItemFluids beforeTransfer;

		private void updateContents(ItemFluids updated, TransactionContext transaction) {
			updateSnapshots(transaction);
			if (beforeTransfer == null) {
				beforeTransfer = fluids;
			}
			fluids = updated;
		}

		@Override
		protected Snapshot createSnapshot() {
			return new Snapshot(fluids, beforeTransfer);
		}

		@Override
		protected void readSnapshot(Snapshot snapshot) {
			fluids = snapshot.contents();
			beforeTransfer = snapshot.beforeTransfer();
		}

		@Override
		protected void onFinalCommit() {
			ItemFluids previous = beforeTransfer;
			beforeTransfer = null;
			if (!fluids.equals(previous)) {
				int change = fluids.amount() - previous.amount();
				if (!previous.isEmpty() && !fluids.isEmpty() && !previous.toTransferVariant().equals(getResource())) {
					changeCallback.onReplace(Resovoir.this, change);
				} else {
					changeCallback.onLevelChange(Resovoir.this, change);
				}
			}
		}
	}

    public void clear() {
        int amount = fluids.amount();
        fluids = ItemFluids.EMPTY;
        if (amount > 0) {
            changeCallback.onLevelChange(this, -amount);
        }
    }

    @Override
    public void toNbt(NbtCompound compound) {
        compound.put("fluid", fluids.encode());
    }

    @Override
    public void fromNbt(NbtCompound compound) {
        if (compound.contains("stack", NbtElement.COMPOUND_TYPE)) {
            fluids = ItemFluids.of(ItemStack.fromNbt(compound.getCompound("stack")));
        } else {
            fluids = ItemFluids.decode(compound.get("fluid"));
        }
    }

    public interface ChangeListener {
        void onLevelChange(Resovoir resovoir, int change);

		default void onReplace(Resovoir resovoir, int change) {
			onLevelChange(resovoir, change);
		}
    }

}
