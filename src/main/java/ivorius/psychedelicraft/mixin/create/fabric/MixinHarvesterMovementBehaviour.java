package ivorius.psychedelicraft.mixin.create.fabric;

import java.util.function.Consumer;

import com.simibubi.create.content.contraptions.actors.harvester.HarvesterMovementBehaviour;
import com.simibubi.create.foundation.utility.BlockHelper;
import com.simibubi.create.infrastructure.config.AllConfigs;

import ivorius.psychedelicraft.block.CannabisPlantBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import net.minecraft.world.WorldEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Desc;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = HarvesterMovementBehaviour.class, remap = false)
public abstract class MixinHarvesterMovementBehaviour {
	@Inject(method = "isValidCrop", at = @At("HEAD"), cancellable = true)
	private void psychedelicraft$ignoreReplantedCrops(World world, BlockPos pos, BlockState state, CallbackInfoReturnable<Boolean> cir) {
		if (state.getBlock() instanceof CannabisPlantBlock crop
				&& AllConfigs.server().kinetics.harvestPartiallyGrown.get()
				&& AllConfigs.server().kinetics.harvesterReplants.get()
				&& state.get(crop.getAgeProperty()) == 0) {
			cir.setReturnValue(false);
		}
	}

	@Redirect(method = "visitNewPosition", at = @At(value = "INVOKE", desc = @Desc(owner = BlockHelper.class, value = "destroyBlockAs", args = {World.class, BlockPos.class, PlayerEntity.class, ItemStack.class, float.class, Consumer.class})))
	private void psychedelicraft$harvestWithoutRemovingSupport(World world, BlockPos pos, PlayerEntity player, ItemStack tool, float effectChance, Consumer<ItemStack> drop) {
		BlockState state = world.getBlockState(pos);
		if (player == null && state.getBlock() instanceof CannabisPlantBlock
				&& AllConfigs.server().kinetics.harvesterReplants.get()
				&& world.getBlockState(pos.up()).isOf(state.getBlock())) {
			// collect the same drops without replacing the support with air before replanting.
			if (world.random.nextFloat() < effectChance) {
				world.syncWorldEvent(WorldEvents.BLOCK_BROKEN, pos, Block.getRawIdFromState(state));
			}
			if (world instanceof ServerWorld server && world.getGameRules().getBoolean(GameRules.DO_TILE_DROPS)) {
				for (ItemStack stack : Block.getDroppedStacks(state, server, pos, null, null, tool)) {
					if (!stack.isEmpty()) {
						drop.accept(stack);
					}
				}
				state.onStacksDropped(server, pos, ItemStack.EMPTY, true);
			}
			return;
		}
		BlockHelper.destroyBlockAs(world, pos, player, tool, effectChance, drop);
	}

	@Inject(method = "cutCrop", at = @At("RETURN"), cancellable = true)
	private void psychedelicraft$updateReplantedGrowth(World world, BlockPos pos, BlockState state, CallbackInfoReturnable<BlockState> cir) {
		BlockState replanted = cir.getReturnValue();
		if (state.getBlock() instanceof CannabisPlantBlock && replanted.isOf(state.getBlock())) {
			BlockPos above = pos.up();
			cir.setReturnValue(replanted.getStateForNeighborUpdate(Direction.UP, world.getBlockState(above), world, pos, above));
		}
	}
}
