package ivorius.psychedelicraft.releasetest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import ivorius.psychedelicraft.block.PSBlocks;
import ivorius.psychedelicraft.block.entity.FlaskBlockEntity;
import ivorius.psychedelicraft.fluid.FluidVolumes;
import ivorius.psychedelicraft.fluid.PSFluids;
import ivorius.psychedelicraft.fluid.SimpleFluid;
import ivorius.psychedelicraft.fluid.container.FluidTransferUtils;
import ivorius.psychedelicraft.fluid.container.RecepticalHandler;
import ivorius.psychedelicraft.fluid.container.Resovoir;
import ivorius.psychedelicraft.item.PSItems;
import ivorius.psychedelicraft.item.component.ItemFluids;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.Fluid;
import net.minecraft.fluid.Fluids;
import net.minecraft.inventory.CraftingInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.recipe.Recipe;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.SmeltingRecipe;
import net.minecraft.registry.Registries;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

public final class ReleaseTests implements ModInitializer {
	private static final String NAMESPACE = "psychedelicraft";
	private static final Identifier MECHANICAL_CRAFTER = new Identifier("create", "mechanical_crafter");

	@Override
	public void onInitialize() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			try {
				ServerWorld world = server.getOverworld();
				boolean baseline = flag("baseline");
				boolean withCreate = flag("create");
				boolean forge = flag("forge");
				FabricLoader loader = FabricLoader.getInstance();
				require(loader.isModLoaded("forge") == forge, "Forge runtime profile mismatch");
				require(Registries.BLOCK.containsId(MECHANICAL_CRAFTER) == withCreate, "Create runtime profile mismatch");
				if (forge && withCreate) {
					require(isForgeCreate(loader), "Unsupported Forge Create runtime or mapping namespace");
				}
				var nativeResults = nativeCrafting(world);
				if (!baseline) {
					fabricTransfer();
					flaskSidedLookup(world);
				}
				if (withCreate) {
					mechanicalCrafting(world, baseline);
					if (!baseline) {
						shapelessBasinCrafting(world);
						if (forge) {
							forgeBasinCrafting(world);
						} else {
							Class.forName("com.simibubi.create.content.contraptions.actors.harvester.HarvesterMovementBehaviour");
						}
						fanProcessing(world);
						pressDiscovery(world);
						vesselTransfer(world, forge);
					}
				}
				writeSnapshot(world, nativeResults);
				System.out.println("Psychedelicraft release checks passed");
			} catch (IOException | ReflectiveOperationException failure) {
				throw new IllegalStateException("Psychedelicraft release checks failed", failure);
			} finally {
				server.stop(false);
			}
		});
	}

	private static List<ItemStack> nativeCrafting(ServerWorld world) {
		var emptySyringe = grid(1, 2, new ItemStack(Items.IRON_INGOT), new ItemStack(Items.GLASS));
		ItemStack syringe = recipe(world, "syringe", emptySyringe).craft(emptySyringe, world.getRegistryManager());
		require(syringe.isOf(PSItems.SYRINGE) && ItemFluids.of(syringe).isEmpty(), "Empty syringe recipe changed");

		ItemFluids water = SimpleFluid.of(Fluids.WATER).getDefaultStack(FluidVolumes.GLASS_BOTTLE);
		ItemStack waterSource = ItemFluids.set(new ItemStack(PSItems.BOTTLE), water);
		var pourWater = grid(2, 2, waterSource, syringe);
		CraftingRecipe pour = recipe(world, "pour_drink", pourWater);
		ItemStack filledSyringe = pour.craft(pourWater, world.getRegistryManager());
		require(filledSyringe.isOf(PSItems.SYRINGE) && ItemFluids.of(filledSyringe).equals(water.ofAmount(810)), "Pouring did not fill the water syringe");
		var remainder = pour.getRemainder(pourWater);
		require(remainder.get(0).isOf(PSItems.BOTTLE) && ItemFluids.of(remainder.get(0)).equals(water.ofAmount(water.amount() - 810))
				&& remainder.get(1).isEmpty() && ItemFluids.of(waterSource).equals(water), "Water syringe did not preserve the source remainder");

		ItemFluids lava = SimpleFluid.of(Fluids.LAVA).getDefaultStack(FluidVolumes.GLASS_BOTTLE);
		var pourLava = grid(2, 2, ItemFluids.set(new ItemStack(PSItems.BOTTLE), lava), new ItemStack(Items.GLASS_BOTTLE));
		ItemStack lavaBottle = recipe(world, "pour_drink", pourLava).craft(pourLava, world.getRegistryManager());
		require(lavaBottle.isOf(PSItems.FILLED_GLASS_BOTTLE) && ItemFluids.of(lavaBottle).equals(lava), "Pouring did not produce the lava bottle variant");
		var obsidian = grid(2, 2, new ItemStack(Items.WATER_BUCKET), lavaBottle);
		ItemStack obsidianBottle = recipe(world, "obsidian_bottle", obsidian).craft(obsidian, world.getRegistryManager());
		require(obsidianBottle.isOf(PSItems.OBSIDIAN_BOTTLE), "Lava bottle did not make an obsidian bottle");
		return List.of(syringe, filledSyringe, remainder.get(0), lavaBottle, obsidianBottle);
	}

	private static void flaskSidedLookup(ServerWorld world) {
		BlockPos pos = world.getSpawnPos().up(16);
		var original = world.getBlockState(pos);
		world.setBlockState(pos, PSBlocks.FLASK.getDefaultState());
		try {
			FlaskBlockEntity flask = (FlaskBlockEntity) world.getBlockEntity(pos);
			var storage = FluidStorage.SIDED.find(world, pos, Direction.NORTH);
			require(flask != null && storage != null, "Flask has no sided fluid storage");
			FluidVariant water = FluidVariant.of(Fluids.WATER);
			try (Transaction transaction = Transaction.openOuter()) {
				require(storage.insert(water, FluidVolumes.BUCKET, transaction) == FluidVolumes.BUCKET, "Flask refused water");
				transaction.commit();
			}
			var view = storage.iterator().next();
			require(view.getAmount() == FluidVolumes.BUCKET && view.getCapacity() == FluidVolumes.FLASK, "Flask exposed the wrong amount or capacity");
			try (Transaction transaction = Transaction.openOuter()) {
				require(storage.extract(water, FluidVolumes.BUCKET, transaction) == FluidVolumes.BUCKET, "Flask refused extraction");
			}
			require(flask.getPrimaryTank().getContents().amount() == FluidVolumes.BUCKET, "Flask extraction was not rolled back");
		} finally {
			world.setBlockState(pos, original);
		}
	}

	private static void fabricTransfer() {
		FluidVariant water = FluidVariant.of(Fluids.WATER);
		List<Integer> changes = new ArrayList<>();
		Resovoir reservoir = new Resovoir(100, (tank, delta) -> changes.add(delta));
		try (Transaction outer = Transaction.openOuter()) {
			require(reservoir.insert(water, Long.MAX_VALUE, outer) == 100 && reservoir.getContents().amount() == 100,
					"Reservoir did not clamp or expose tentative fill");
			require(reservoir.insert(water, 1, outer) == 0 && changes.isEmpty(), "Full reservoir accepted fluid or notified early");
			outer.commit();
		}
		require(changes.equals(List.of(100)), "Reservoir did not notify exactly once on commit");
		try (Transaction outer = Transaction.openOuter()) {
			try (Transaction inner = outer.openNested()) {
				require(reservoir.extract(water, 20, inner) == 20, "Nested reservoir extraction failed");
				inner.commit();
			}
			require(reservoir.getContents().amount() == 80, "Nested commit lost tentative extraction");
			try (Transaction inner = outer.openNested()) {
				require(reservoir.extract(water, 10, inner) == 10, "Nested reservoir rollback fixture failed");
			}
			require(reservoir.getContents().amount() == 80, "Nested abort lost reservoir contents");
		}
		require(reservoir.getContents().amount() == 100 && changes.equals(List.of(100)), "Outer abort leaked fluid or a notification");

		ItemFluids taggedWater = SimpleFluid.of(Fluids.WATER).getDefaultStack(40).withAttribute("release_test", 1);
		FluidVariant tagged = taggedWater.toTransferVariant();
		Resovoir taggedTank = new Resovoir(100, (tank, delta) -> {});
		try (Transaction transaction = Transaction.openOuter()) {
			require(taggedTank.insert(tagged, 40, transaction) == 40, "Reservoir rejected an exact tagged variant");
			FluidVariant other = taggedWater.withAttribute("release_test", 2).toTransferVariant();
			require(taggedTank.insert(other, 1, transaction) == 0 && taggedTank.extract(other, 1, transaction) == 0,
					"Reservoir accepted a different fluid attribute");
			require(taggedTank.extract(tagged, 10, transaction) == 10 && taggedTank.getResource().equals(tagged),
					"Partial extraction changed the tagged variant identity");
			transaction.commit();
		}
		require(taggedTank.getContents().equals(taggedWater.ofAmount(30)), "Tagged transfer changed fluid attributes");

		var replacement = taggedWater.withAttribute("release_test", 2).ofAmount(30);
		List<Integer> replacements = new ArrayList<>();
		Resovoir swapped = new Resovoir(100, new Resovoir.ChangeListener() {
			@Override
			public void onLevelChange(Resovoir tank, int change) {
				throw new IllegalStateException("Variant replacement was reported as a level change");
			}

			@Override
			public void onReplace(Resovoir tank, int change) {
				replacements.add(change);
			}
		}, taggedTank.getContents());
		for (boolean commit : new boolean[] {false, true}) {
			try (Transaction transaction = Transaction.openOuter()) {
				require(swapped.extract(tagged, 30, transaction) == 30, "Could not drain before replacement");
				require(swapped.insert(replacement.toTransferVariant(), 30, transaction) == 30, "Could not insert replacement variant");
				require(replacements.isEmpty(), "Variant replacement was reported before commit");
				if (commit) {
					transaction.commit();
				}
			}
			require(swapped.getContents().equals(commit ? replacement : taggedTank.getContents())
					&& replacements.equals(commit ? List.of(0) : List.of()), "Replacement did not respect the transaction result");
		}

		var heldSyringe = ContainerItemContext.withInitial(new ItemStack(PSItems.SYRINGE));
		var storage = heldSyringe.find(FluidStorage.ITEM);
		require(storage != null, "Syringe has no public Fabric fluid storage");
		try (Transaction transaction = Transaction.openOuter()) {
			require(storage.insert(water, Long.MAX_VALUE, transaction) == 810, "Fabric transfer did not fill a syringe to its native capacity");
			transaction.commit();
		}
		require(ItemFluids.of(heldSyringe.getItemVariant().toStack()).isOf(Fluids.WATER), "Filled syringe lost its water");
		try (Transaction transaction = Transaction.openOuter()) {
			require(storage.extract(water, 80, transaction) == 80, "Syringe did not expose a plain water variant");
			transaction.commit();
		}
		require(ItemFluids.of(heldSyringe.getItemVariant().toStack()).amount() == 730, "Partial syringe extraction changed the wrong amount");

		FluidVariant lava = FluidVariant.of(Fluids.LAVA);
		var singleBottle = FluidTransferUtils.deposit(new ItemStack(Items.GLASS_BOTTLE), lava, FluidVolumes.GLASS_BOTTLE);
		require(singleBottle.getRight() == 0 && singleBottle.getLeft().isOf(PSItems.FILLED_GLASS_BOTTLE)
				&& ItemFluids.of(singleBottle.getLeft()).isOf(Fluids.LAVA), "Transfer did not fill a glass bottle with lava");
		var stackedBottles = FluidTransferUtils.deposit(new ItemStack(Items.GLASS_BOTTLE, 2), lava, FluidVolumes.GLASS_BOTTLE);
		require(stackedBottles.getRight() == FluidVolumes.GLASS_BOTTLE && stackedBottles.getLeft().isOf(Items.GLASS_BOTTLE)
				&& stackedBottles.getLeft().getCount() == 2, "Rejected bottle exchange consumed fluid or changed the stack");
	}

	private static void vesselTransfer(ServerWorld world, boolean forge) throws ReflectiveOperationException {
		checkVessel(world, forge, PSItems.STONE_CUP, PSItems.STONE_CUP, FluidVolumes.CUP);
		checkVessel(world, forge, Items.BOWL, PSItems.FILLED_BOWL, FluidVolumes.BOWL);
		checkVessel(world, forge, PSItems.SYRINGE, PSItems.SYRINGE, FluidVolumes.SYRINGE);
		checkVessel(world, forge, Items.GLASS_BOTTLE, PSItems.FILLED_GLASS_BOTTLE, FluidVolumes.GLASS_BOTTLE);
	}

	private static void checkVessel(ServerWorld world, boolean forge, Item emptyItem, Item filledItem, int capacity) throws ReflectiveOperationException {
		Class<?> filling = Class.forName("com.simibubi.create.content.fluids.transfer.GenericItemFilling");
		Class<?> emptying = Class.forName("com.simibubi.create.content.fluids.transfer.GenericItemEmptying");
		Class<?> fluidType = Class.forName(forge ? "net.minecraftforge.fluids.FluidStack"
				: "io.github.fabricators_of_create.porting_lib.fluids.FluidStack");
		ItemFluids tea = PSFluids.COCA_TEA.getDefaultStack(capacity).withAttribute("release_test", 42);
		FluidVariant variant = tea.toTransferVariant();
		int dropletsPerMillibucket = FluidVolumes.BUCKET / 1_000;
		int amount = forge ? capacity / dropletsPerMillibucket : capacity;
		Object fluid = forge
				? fluidType.getConstructor(Fluid.class, int.class, NbtCompound.class).newInstance(variant.getFluid(), amount, variant.getNbt())
				: fluidType.getConstructor(FluidVariant.class, long.class).newInstance(variant, (long) amount);
		ItemStack empty = new ItemStack(emptyItem);
		empty.getOrCreateNbt().putString("ReleaseTest", "vessel");
		ItemStack input = empty.copy();
		String vessel = Registries.ITEM.getId(emptyItem).toString();
		var requiredAmount = filling.getMethod("getRequiredAmountForItem", World.class, ItemStack.class, fluidType);
		var fill = filling.getMethod("fillItem", World.class, forge ? int.class : long.class, ItemStack.class, fluidType);
		var getAmount = fluidType.getMethod("getAmount");
		var canDrain = emptying.getMethod("canItemBeEmptied", World.class, ItemStack.class);
		var drain = emptying.getMethod("emptyItem", World.class, ItemStack.class, boolean.class);
		if (forge) {
			var setAmount = fluidType.getMethod("setAmount", int.class);
			if (capacity % dropletsPerMillibucket != 0) {
				setAmount.invoke(fluid, amount + 1);
				require((int) requiredAmount.invoke(null, world, input, fluid) < 0 && ItemStack.areEqual(input, empty)
						&& (int) getAmount.invoke(fluid) == amount + 1, "Spout rounded the fractional capacity of " + vessel);
				ItemStack filled = ItemFluids.set(new ItemStack(filledItem), tea);
				ItemStack before = filled.copy();
				Object rejected = drain.invoke(null, world, filled, true);
				Object recovered = rejected.getClass().getMethod("getFirst").invoke(rejected);
				require(!(boolean) canDrain.invoke(null, world, filled) && (boolean) fluidType.getMethod("isEmpty").invoke(recovered)
						&& ItemStack.areEqual(filled, before), "Drain rounded the fractional contents of " + vessel);
				return;
			}
			setAmount.invoke(fluid, amount - 1);
			require((int) requiredAmount.invoke(null, world, input, fluid) < 0 && ItemStack.areEqual(input, empty)
					&& (int) getAmount.invoke(fluid) == amount - 1, "Spout accepted insufficient fluid for " + vessel);
			setAmount.invoke(fluid, amount);
			require(((ItemStack) fill.invoke(null, world, amount - 1, input, fluid)).isEmpty() && ItemStack.areEqual(input, empty)
					&& (int) getAmount.invoke(fluid) == amount, "Spout consumed inputs at the wrong fill amount for " + vessel);
		}

		require((boolean) filling.getMethod("canItemBeFilled", World.class, ItemStack.class).invoke(null, world, input),
				"Spout did not recognize " + vessel);
		Object required = requiredAmount.invoke(null, world, input, fluid);
		require(((Number) required).longValue() == amount && ItemStack.areEqual(input, empty)
				&& ((Number) getAmount.invoke(fluid)).longValue() == amount, "Spout admission changed inputs or returned wrong amount for " + vessel);
		ItemStack filled = (ItemStack) fill.invoke(null, world, required, input, fluid);
		require(input.isEmpty() && (boolean) fluidType.getMethod("isEmpty").invoke(fluid), "Spout did not consume the vessel and fluid for " + vessel);
		require(filled.isOf(filledItem) && filled.getCount() == 1 && ItemFluids.of(filled).equals(tea)
				&& filled.getOrCreateNbt().getString("ReleaseTest").equals("vessel"), "Spout changed the item identity, NBT or fluid for " + vessel);

		ItemStack before = filled.copy();
		require((boolean) canDrain.invoke(null, world, filled), "Drain did not recognize " + vessel);
		for (boolean simulate : new boolean[] {true, false}) {
			Object drained = drain.invoke(null, world, filled, simulate);
			Object recovered = drained.getClass().getMethod("getFirst").invoke(drained);
			FluidVariant recoveredVariant = forge
					? FluidVariant.of((Fluid) fluidType.getMethod("getFluid").invoke(recovered), (NbtCompound) fluidType.getMethod("getTag").invoke(recovered))
					: (FluidVariant) fluidType.getMethod("getType").invoke(recovered);
			ItemStack returned = (ItemStack) drained.getClass().getMethod("getSecond").invoke(drained);
			require(((Number) getAmount.invoke(recovered)).longValue() == amount && recoveredVariant.equals(variant),
					"Drain changed the transferred amount or variant for " + vessel);
			require(ItemStack.areEqual(returned, empty), "Drain did not return the exact empty " + vessel);
			require(simulate ? ItemStack.areEqual(filled, before) : filled.isEmpty(), "Drain consumed the wrong input for " + vessel);
		}
	}

	private static void fanProcessing(ServerWorld world) throws ReflectiveOperationException {
		ItemFluids coffee = PSFluids.COFFEE.getDefaultStack(12_150).withAttribute("warmth", 1).withAttribute("release_test", 42);
		ItemStack cup = ItemFluids.set(new ItemStack(PSItems.STONE_CUP), coffee);
		cup.getOrCreateNbt().putString("ReleaseTest", "coffee");
		ItemStack hot = checkFan(world, cup);
		require(hot.isOf(PSItems.STONE_CUP) && ItemFluids.of(hot).equals(coffee.withAttribute("warmth", 2))
				&& hot.getOrCreateNbt().getString("ReleaseTest").equals("coffee"), "Fan changed the coffee vessel, amount or attributes");
		require(checkFan(world, new ItemStack(PSItems.COFFEA_CHERRIES)).isOf(PSItems.COFFEE_BEANS), "Fan did not roast coffee cherries");
	}

	private static ItemStack checkFan(ServerWorld world, ItemStack input) throws ReflectiveOperationException {
		var inventory = new SimpleInventory(input.copy());
		Class<?> type = Class.forName("com.simibubi.create.content.kinetics.fan.processing.AllFanProcessingTypes$BlastingType");
		Object fan = type.getConstructor().newInstance();
		require((boolean) type.getMethod("canProcess", ItemStack.class, World.class).invoke(fan, input, world), "Fan rejected " + input);
		List<?> result = (List<?>) type.getMethod("process", ItemStack.class, World.class).invoke(fan, input, world);
		SmeltingRecipe nativeRecipe = world.getRecipeManager().getFirstMatch(RecipeType.SMELTING, inventory, world).orElseThrow();
		require(nativeRecipe.getId().getNamespace().equals(NAMESPACE), "Unexpected fan smelting fixture");
		ItemStack expected = nativeRecipe.craft(inventory, world.getRegistryManager());
		require(result != null && result.size() == 1 && ItemStack.areEqual((ItemStack) result.get(0), expected),
				"Fan output differs from native smelting: " + nativeRecipe.getId());
		return (ItemStack) result.get(0);
	}

	private static void pressDiscovery(ServerWorld world) throws ReflectiveOperationException {
		BlockPos pos = world.getSpawnPos().up(20);
		world.setBlockState(pos, Registries.BLOCK.get(new Identifier("create", "basin")).getDefaultState());
		world.setBlockState(pos.up(2), Registries.BLOCK.get(new Identifier("create", "mechanical_press")).getDefaultState());
		BlockEntity basin = world.getBlockEntity(pos);
		BlockEntity press = world.getBlockEntity(pos.up(2));
		require(basin != null && press != null, "Mechanical press fixture did not load");
		CraftingInventory grid = grid(3, 3);
		for (int i = 0; i < grid.size(); i++) {
			grid.setStack(i, new ItemStack(PSItems.OBSIDIAN_BOTTLE));
		}
		CraftingRecipe compacting = world.getRecipeManager().getFirstMatch(RecipeType.CRAFTING, grid, world).orElseThrow();
		require(compacting.getId().getNamespace().equals(NAMESPACE) && compacting.craft(grid, world.getRegistryManager()).isOf(Items.OBSIDIAN),
				"Native obsidian compacting fixture did not match");
		Inventory input = (Inventory) basin.getClass().getMethod("getInputInventory").invoke(basin);
		input.setStack(0, new ItemStack(PSItems.OBSIDIAN_BOTTLE, 9));
		basin.createNbt();
		NbtCompound before = basin.createNbt();
		var matching = press.getClass().getSuperclass().getDeclaredMethod("getMatchingRecipes");
		matching.setAccessible(true);
		require(((List<?>) matching.invoke(press)).contains(compacting) && before.equals(basin.createNbt()),
				"Press did not discover native compacting without mutation");
	}

	private static void mechanicalCrafting(ServerWorld world, boolean baseline) throws ReflectiveOperationException {
		BlockPos pos = world.getSpawnPos().up(8);
		world.setBlockState(pos, Registries.BLOCK.get(MECHANICAL_CRAFTER).getDefaultState());
		var crafter = world.getBlockEntity(pos);
		require(crafter != null, "Create mechanical crafter did not load");
		ItemFluids water = SimpleFluid.of(Fluids.WATER).getDefaultStack(2_000);
		ItemStack source = ItemFluids.set(new ItemStack(PSItems.BOTTLE), water);
		ItemStack[] inputs = {source, new ItemStack(PSItems.SYRINGE), ItemStack.EMPTY, ItemStack.EMPTY};
		NbtCompound state = crafter.createNbt();
		NbtList grid = new NbtList();
		for (int i = 0; i < inputs.length; i++) {
			NbtCompound entry = new NbtCompound();
			entry.putInt("x", i % 2);
			entry.putInt("y", 1 - i / 2);
			entry.put("item", inputs[i].writeNbt(new NbtCompound()));
			grid.add(entry);
		}
		NbtCompound grouped = new NbtCompound();
		grouped.put("Grid", grid);
		state.put("GroupedItems", grouped);
		// resume the real crafter tick at the end of grid assembly
		state.putString("Phase", "ASSEMBLING");
		state.putInt("CountDown", -1);
		crafter.readNbt(state);
		crafter.getClass().getMethod("tick").invoke(crafter);
		NbtCompound result = crafter.createNbt();
		require("CRAFTING".equals(result.getString("Phase")), "Mechanical crafter did not craft the pouring recipe");
		var output = result.getCompound("GroupedItems").getList("Grid", NbtElement.COMPOUND_TYPE).stream()
				.map(tag -> ItemStack.fromNbt(((NbtCompound) tag).getCompound("item")))
				.filter(stack -> !stack.isEmpty()).toList();
		require(output.stream().anyMatch(stack -> stack.isOf(PSItems.SYRINGE) && ItemFluids.of(stack).equals(water.ofAmount(810))),
				"Mechanical crafter did not produce the filled syringe");
		if (baseline) {
			System.out.println("Original mechanical crafting output: " + output.stream()
					.map(stack -> stack.writeNbt(new NbtCompound())).toList());
		} else {
			require(output.size() == 2 && output.stream().anyMatch(stack -> stack.isOf(PSItems.BOTTLE)
					&& ItemFluids.of(stack).equals(water.ofAmount(1_190))), "Mechanical crafter did not preserve the exact pouring remainder");
		}
	}

	private static boolean isForgeCreate(FabricLoader loader) {
		return loader.getMappingResolver().getCurrentRuntimeNamespace().equals("srg")
				&& loader.getModContainer("create")
						.map(mod -> mod.getMetadata().getVersion().getFriendlyString().equals("6.0.8"))
						.orElse(false);
	}

	private static void shapelessBasinCrafting(ServerWorld world) throws ReflectiveOperationException {
		BlockPos pos = world.getSpawnPos().up(16);
		world.setBlockState(pos, Registries.BLOCK.get(new Identifier("create", "basin")).getDefaultState());
		var basin = world.getBlockEntity(pos);
		require(basin != null, "Create basin did not load");
		Class<?> type = basin.getClass();
		Class<?> recipes = Class.forName("com.simibubi.create.content.processing.basin.BasinRecipe");
		var match = recipes.getMethod("match", type, Recipe.class);
		var apply = recipes.getMethod("apply", type, Recipe.class);
		Inventory input = (Inventory) type.getMethod("getInputInventory").invoke(basin);
		Inventory output = (Inventory) type.getMethod("getOutputInventory").invoke(basin);
		ItemStack lava = ItemFluids.set(new ItemStack(PSItems.FILLED_GLASS_BOTTLE),
				SimpleFluid.of(Fluids.LAVA).getDefaultStack(FluidVolumes.GLASS_BOTTLE));
		ItemStack bucket = new ItemStack(Items.WATER_BUCKET);
		var grid = grid(2, 2, lava.copy(), bucket.copy());
		CraftingRecipe obsidian = recipe(world, "obsidian_bottle", grid);
		var expected = new ArrayList<ItemStack>();
		expected.add(obsidian.craft(grid, world.getRegistryManager()));
		obsidian.getRemainder(grid).stream().filter(stack -> !stack.isEmpty()).forEach(expected::add);

		ItemStack wrong = RecepticalHandler.applyFluid(lava.copy(),
				SimpleFluid.of(Fluids.WATER).getDefaultStack(FluidVolumes.GLASS_BOTTLE));
		require(wrong.isOf(PSItems.FILLED_GLASS_BOTTLE) && ItemFluids.of(wrong).isOf(Fluids.WATER),
				"Wrong-fluid fixture changed the vessel instead of its contents");
		input.setStack(0, wrong);
		input.setStack(1, bucket);
		// consume the initial one-shot tank animation serialization flag
		basin.createNbt();
		var before = basin.createNbt();
		require(!obsidian.matches(grid(2, 2, wrong.copy(), bucket.copy()), world), "Native wrong-fluid fixture matched");
		require(!(boolean) match.invoke(null, basin, obsidian), "Basin matched water instead of lava");
		require(before.equals(basin.createNbt()), "Wrong-fluid match changed basin state: " + before + " -> " + basin.createNbt());
		require(!(boolean) apply.invoke(null, basin, obsidian), "Basin applied water instead of lava");
		require(before.equals(basin.createNbt()), "Wrong-fluid apply changed basin state: " + before + " -> " + basin.createNbt());
		input.setStack(0, lava);
		before = basin.createNbt();
		require((boolean) match.invoke(null, basin, obsidian) && before.equals(basin.createNbt()),
				"Shapeless match failed or altered the basin");
		world.setBlockState(pos.up(2), Registries.BLOCK.get(new Identifier("create", "mechanical_mixer")).getDefaultState());
		var mixer = world.getBlockEntity(pos.up(2));
		require(mixer != null, "Shapeless mixer fixture did not load");
		var matching = mixer.getClass().getDeclaredMethod("getMatchingRecipes");
		matching.setAccessible(true);
		before = basin.createNbt();
		require(((List<?>) matching.invoke(mixer)).contains(obsidian) && before.equals(basin.createNbt()),
				"Mixer did not discover native obsidian bottle crafting without mutation");
		require((boolean) apply.invoke(null, basin, obsidian) && input.isEmpty(), "Shapeless basin craft failed");
		var actual = new ArrayList<ItemStack>();
		for (int slot = 0; slot < output.size(); slot++) {
			if (!output.getStack(slot).isEmpty()) {
				actual.add(output.getStack(slot));
			}
		}
		require(actual.size() == expected.size(), "Unexpected shapeless output count");
		for (int i = 0; i < expected.size(); i++) {
			require(ItemStack.areEqual(expected.get(i), actual.get(i)), "Shapeless result or remainder differs from native crafting");
		}
	}

	private static void forgeBasinCrafting(ServerWorld world) throws ReflectiveOperationException {
		BlockPos pos = world.getSpawnPos().up(12);
		world.setBlockState(pos, Registries.BLOCK.get(new Identifier("create", "basin")).getDefaultState());
		var basin = world.getBlockEntity(pos);
		require(basin != null, "Create basin did not load");
		Class<?> basinClass = basin.getClass();
		Class<?> basinRecipe = Class.forName("com.simibubi.create.content.processing.basin.BasinRecipe");
		var match = basinRecipe.getMethod("match", basinClass, Recipe.class);
		var apply = basinRecipe.getMethod("apply", basinClass, Recipe.class);
		var simulate = basinRecipe.getDeclaredMethod("apply", basinClass, Recipe.class, boolean.class);
		simulate.setAccessible(true);

		Object input = basinClass.getMethod("getInputInventory").invoke(basin);
		Object output = basinClass.getMethod("getOutputInventory").invoke(basin);
		var setInput = input.getClass().getMethod("setStackInSlot", int.class, ItemStack.class);
		var setOutput = output.getClass().getMethod("setStackInSlot", int.class, ItemStack.class);
		ItemFluids water = SimpleFluid.of(Fluids.WATER).getDefaultStack(2_000);
		ItemStack source = ItemFluids.set(new ItemStack(PSItems.BOTTLE), water);
		ItemStack syringe = new ItemStack(PSItems.SYRINGE);
		CraftingRecipe pour = recipe(world, "pour_drink", grid(2, 2, source.copy(), syringe.copy()));
		setInput.invoke(input, 0, source);
		setInput.invoke(input, 1, syringe);
		ItemStack filled = ItemFluids.set(new ItemStack(PSItems.SYRINGE), water.ofAmount(810));
		ItemStack remainder = ItemFluids.set(new ItemStack(PSItems.BOTTLE), water.ofAmount(1_190));

		var blockers = List.of(Items.COBBLESTONE, Items.DIRT, Items.SAND, Items.GRAVEL,
				Items.STONE, Items.CLAY_BALL, Items.GOLD_INGOT, Items.IRON_INGOT);
		require((int) output.getClass().getMethod("getSlots").invoke(output) == blockers.size() + 1,
				"Unexpected Forge basin output size");
		for (int i = 0; i < blockers.size(); i++) {
			setOutput.invoke(output, i, new ItemStack(blockers.get(i)));
		}
		var blocked = basinInventoryState(input, output);
		var acceptOutputs = basinClass.getMethod("acceptOutputs", List.class, List.class, boolean.class);
		require((boolean) acceptOutputs.invoke(basin, List.of(filled.copy()), List.of(), true)
				&& (boolean) acceptOutputs.invoke(basin, List.of(remainder.copy()), List.of(), true)
				&& blocked.equals(basinInventoryState(input, output)), "Basin fixture must fit either output alone without mutation");
		require(!(boolean) match.invoke(null, basin, pour) && blocked.equals(basinInventoryState(input, output)),
				"Basin matched pouring with space for only one output or changed inventories");
		require(!(boolean) simulate.invoke(null, basin, pour, true) && blocked.equals(basinInventoryState(input, output)),
				"Basin simulated pouring with space for only one output or changed inventories");
		require(!(boolean) apply.invoke(null, basin, pour) && blocked.equals(basinInventoryState(input, output)),
				"Basin applied pouring without combined output capacity or changed inventories");

		for (int i = 0; i < blockers.size(); i++) {
			setOutput.invoke(output, i, ItemStack.EMPTY);
		}
		var ready = basinInventoryState(input, output);
		require((boolean) match.invoke(null, basin, pour) && ready.equals(basinInventoryState(input, output)),
				"Basin did not match pouring without changing inventories");
		require((boolean) simulate.invoke(null, basin, pour, true) && ready.equals(basinInventoryState(input, output)),
				"Basin did not simulate pouring without changing inventories");

		BlockPos mixerPos = pos.up(2);
		world.setBlockState(mixerPos, Registries.BLOCK.get(new Identifier("create", "mechanical_mixer")).getDefaultState());
		var mixer = world.getBlockEntity(mixerPos);
		require(mixer != null, "Create mechanical mixer did not load");
		var matching = mixer.getClass().getDeclaredMethod("getMatchingRecipes");
		matching.setAccessible(true);
		var matches = (List<?>) matching.invoke(mixer);
		require(matches.stream().anyMatch(recipe -> recipe instanceof Recipe<?> candidate && candidate.getId().equals(pour.getId()))
				&& ready.equals(basinInventoryState(input, output)), "Mixer did not discover pouring without changing inventories");

		require((boolean) apply.invoke(null, basin, pour), "Basin did not apply pouring");
		require(inventoryContents(input).isEmpty(), "Basin did not consume both pouring inputs");
		var results = inventoryContents(output).stream().map(stack -> stack.writeNbt(new NbtCompound())).toList();
		require(results.size() == 2 && results.contains(filled.writeNbt(new NbtCompound()))
				&& results.contains(remainder.writeNbt(new NbtCompound())), "Basin did not preserve the exact pouring result and remainder");

		BlockPos sidePos = pos.east(4);
		BlockPos destination = sidePos.down().east();
		var state = basin.getCachedState();
		var facing = (DirectionProperty) state.getBlock().getClass().getField("FACING").get(null);
		world.setBlockState(destination, Blocks.AIR.getDefaultState());
		world.setBlockState(sidePos, state.with(facing, Direction.EAST));
		var side = world.getBlockEntity(sidePos);
		require(side != null && side.getCachedState().get(facing) == Direction.EAST, "Side output fixture did not load");
		Object sideInput = basinClass.getMethod("getInputInventory").invoke(side);
		Object sideOutput = basinClass.getMethod("getOutputInventory").invoke(side);
		setInput.invoke(sideInput, 0, source.copy());
		setInput.invoke(sideInput, 1, syringe.copy());
		var before = basinInventoryState(sideInput, sideOutput);
		require(!(boolean) match.invoke(null, side, pour) && !(boolean) apply.invoke(null, side, pour)
				&& before.equals(basinInventoryState(sideInput, sideOutput)) && overflow(side).isEmpty(),
				"Basin consumed inputs or queued items without a side destination");

		world.setBlockState(destination, Blocks.BARREL.getDefaultState());
		Inventory barrel = (Inventory) world.getBlockEntity(destination);
		for (int slot = 0; slot < barrel.size(); slot++) {
			barrel.setStack(slot, new ItemStack(Items.COBBLESTONE, 64));
		}
		require((boolean) match.invoke(null, side, pour) && (boolean) simulate.invoke(null, side, pour, true)
				&& before.equals(basinInventoryState(sideInput, sideOutput)) && overflow(side).isEmpty(),
				"Side admission mutated the inventories or buffer during simulation");
		require((boolean) apply.invoke(null, side, pour) && inventoryContents(sideInput).isEmpty()
				&& inventoryContents(sideOutput).isEmpty() && results.equals(overflow(side)),
				"Side output did not enqueue the complete result and remainder");
		var flush = basinClass.getDeclaredMethod("tryClearingSpoutputOverflow");
		flush.setAccessible(true);
		flush.invoke(side);
		require(results.equals(overflow(side)) && !(boolean) basinClass.getMethod("canContinueProcessing").invoke(side),
				"Blocked destination lost the queued batch or cleared backpressure");
		barrel.clear();
		flush.invoke(side);
		require(overflow(side).isEmpty() && barrel.getStack(0).writeNbt(new NbtCompound()).equals(results.get(0))
				&& barrel.getStack(1).writeNbt(new NbtCompound()).equals(results.get(1)),
				"Side destination did not receive the exact queued stacks");
	}

	private static List<NbtCompound> overflow(BlockEntity basin) {
		return basin.createNbt().getList("Overflow", NbtElement.COMPOUND_TYPE).stream()
				.map(tag -> (NbtCompound) tag).toList();
	}

	private static List<NbtCompound> basinInventoryState(Object input, Object output) throws ReflectiveOperationException {
		return List.of(((NbtCompound) input.getClass().getMethod("serializeNBT").invoke(input)).copy(),
				((NbtCompound) output.getClass().getMethod("serializeNBT").invoke(output)).copy());
	}

	private static List<ItemStack> inventoryContents(Object inventory) throws ReflectiveOperationException {
		var getStack = inventory.getClass().getMethod("getStackInSlot", int.class);
		int slots = (int) inventory.getClass().getMethod("getSlots").invoke(inventory);
		List<ItemStack> contents = new ArrayList<>();
		for (int i = 0; i < slots; i++) {
			ItemStack stack = (ItemStack) getStack.invoke(inventory, i);
			if (!stack.isEmpty()) {
				contents.add(stack);
			}
		}
		return contents;
	}

	private static CraftingRecipe recipe(ServerWorld world, String path, CraftingInventory inventory) {
		var recipe = world.getRecipeManager().getFirstMatch(RecipeType.CRAFTING, inventory, world).orElseThrow();
		require(recipe.getId().equals(new Identifier(NAMESPACE, path)), "Unexpected crafting match: " + recipe.getId() + " instead of " + path);
		return recipe;
	}

	private static CraftingInventory grid(int width, int height, ItemStack... stacks) {
		CraftingInventory grid = new CraftingInventory(new ScreenHandler(null, 0) {
			@Override
			public ItemStack quickMove(PlayerEntity player, int slot) {
				return ItemStack.EMPTY;
			}

			@Override
			public boolean canUse(PlayerEntity player) {
				return true;
			}
		}, width, height);
		for (int i = 0; i < stacks.length; i++) {
			grid.setStack(i, stacks[i]);
		}
		return grid;
	}

	private static void writeSnapshot(ServerWorld world, List<ItemStack> nativeResults) throws IOException {
		var itemDefinitions = Registries.ITEM.getIds().stream().filter(id -> id.getNamespace().equals(NAMESPACE))
				.map(id -> {
					var item = Registries.ITEM.get(id);
					return "item-definition " + id + " " + item.getClass().getName() + " "
							+ item.getDefaultStack().writeNbt(new NbtCompound());
				});
		List<String> snapshot = Stream.of(
				itemDefinitions,
				nativeResults.stream().map(stack -> "native-result " + stack.writeNbt(new NbtCompound())),
				ids("item", Registries.ITEM.getIds().stream()),
				ids("serializer", Registries.RECIPE_SERIALIZER.getIds().stream()),
				ids("type", Registries.RECIPE_TYPE.getIds().stream()),
				ids("recipe", world.getRecipeManager().keys()))
				.flatMap(entries -> entries).sorted().toList();
		require(snapshot.stream().anyMatch(entry -> entry.startsWith("recipe ")), "No release recipes registered");
		Files.write(Path.of("release-snapshot.txt"), snapshot);
	}

	private static Stream<String> ids(String kind, Stream<Identifier> ids) {
		return ids.filter(id -> id.getNamespace().equals(NAMESPACE)).map(id -> kind + " " + id);
	}

	private static boolean flag(String flag) {
		String value = System.getProperty("psychedelicraft.releaseTest." + flag);
		require("true".equals(value) || "false".equals(value), "Missing test profile flag: " + flag);
		return Boolean.parseBoolean(value);
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException(message);
		}
	}
}
