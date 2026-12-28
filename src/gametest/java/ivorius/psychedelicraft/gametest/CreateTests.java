package ivorius.psychedelicraft.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.fluids.transfer.GenericItemEmptying;
import com.simibubi.create.content.fluids.transfer.GenericItemFilling;
import io.github.fabricators_of_create.porting_lib.fluids.FluidStack;
import ivorius.psychedelicraft.fluid.FluidVolumes;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import com.simibubi.create.content.kinetics.crafter.MechanicalCrafterBlockEntity;
import com.simibubi.create.content.kinetics.fan.processing.AllFanProcessingTypes;
import ivorius.psychedelicraft.fluid.container.MutableFluidContainer;
import ivorius.psychedelicraft.recipe.SmeltingFluidRecipe;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.util.Identifier;
import com.simibubi.create.content.processing.basin.BasinBlock;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import ivorius.psychedelicraft.fluid.PSFluids;
import ivorius.psychedelicraft.item.PSItems;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.item.DyeableItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.test.TestContext;
import net.minecraft.util.DyeColor;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.ArrayList;
import java.util.List;

final class CreateTests {
	static void fanProcessing(TestContext context) {
		var world = context.getWorld();
		ItemStack coffee = MutableFluidContainer.of(new ItemStack(PSItems.STONE_CUP))
				.withFluid(PSFluids.COFFEE).withLevel(200).withAttributes(CompatibilityTests.attributes()).asStack();
		var recipe = (SmeltingFluidRecipe) world.getRecipeManager().get(new Identifier("psychedelicraft", "hot_coffee")).orElseThrow();
		var inventory = new SimpleInventory(coffee.copy());
		context.assertTrue(recipe.matches(inventory, world), "Native coffee recipe did not match");
		ItemStack expected = recipe.craft(inventory, world.getRegistryManager());
		var blasting = new AllFanProcessingTypes.BlastingType();
		context.assertTrue(blasting.canProcess(coffee, world), "Fan did not discover coffee recipe");
		var results = blasting.process(coffee, world);
		context.assertTrue(results != null && results.size() == 1 && ItemStack.areEqual(results.get(0), expected), "Fan output differed from native smelting");
	}

	static void vesselTransfer(TestContext context) {
		checkVessel(context, new ItemStack(PSItems.STONE_CUP), FluidVolumes.CUP);
		checkVessel(context, new ItemStack(Items.GLASS_BOTTLE), FluidVolumes.GLASS_BOTTLE);
		checkVessel(context, new ItemStack(Items.BOWL), FluidVolumes.BOWL);
	}

	private static void checkVessel(TestContext context, ItemStack cup, int levels) {
		var world = context.getWorld();
		ItemStack empty = cup.copy();
		FluidVariant tea = FluidVariant.of(PSFluids.COCA_TEA.getPhysical().getStandingFluid(), CompatibilityTests.attributes());
		long amount = levels * 81L;
		FluidStack fluid = new FluidStack(tea, amount);
		context.assertTrue(GenericItemFilling.canItemBeFilled(world, cup), "Spout did not recognize the cup");
		context.assertTrue(GenericItemFilling.getRequiredAmountForItem(world, cup, fluid) == amount, "Incorrect spout fluid amount");
		ItemStack filled = GenericItemFilling.fillItem(world, amount, cup, fluid);
		context.assertTrue(cup.isEmpty() && fluid.isEmpty(), "Spout did not consume its inputs");
		CompatibilityTests.assertFluid(context, filled, PSFluids.COCA_TEA, levels, CompatibilityTests.attributes());
		var simulation = GenericItemEmptying.emptyItem(world, filled, true);
		context.assertTrue(simulation.getFirst().getAmount() == amount && simulation.getFirst().getType().equals(tea), "Drain returned wrong simulated fluid");
		context.assertFalse(filled.isEmpty(), "Drain simulation consumed cup");
		var drained = GenericItemEmptying.emptyItem(world, filled, false);
		context.assertTrue(drained.getFirst().getAmount() == amount && drained.getFirst().getType().equals(tea), "Drain lost fluid variant");
		context.assertTrue(filled.isEmpty() && ItemStack.areEqual(drained.getSecond(), empty), "Drain did not return empty cup");
	}

	static void mechanicalCrafting(TestContext context) {
		ItemStack glass = new ItemStack(Items.RED_STAINED_GLASS);
		List<ItemStack> bottles = runCrafter(context, new BlockPos(2, 2, 2), 3,
				ItemStack.EMPTY, glass, ItemStack.EMPTY, glass, ItemStack.EMPTY, glass, glass, glass, glass);
		context.assertTrue(bottles.size() == 1, "Crafter returned extra items for bottle recipe");
		ItemStack colored = bottles.get(0);
		context.assertTrue(colored.isOf(PSItems.BOTTLE) && colored.getCount() == 8, "Crafter returned wrong bottle result");
		context.assertTrue(((DyeableItem) colored.getItem()).getColor(colored) == DyeColor.RED.getSignColor(), "Crafter lost bottle dye");

		List<ItemStack> changed = runCrafter(context, new BlockPos(5, 2, 2), 2,
				CompatibilityTests.filledBottle(), new ItemStack(Items.WHITE_WOOL));
		context.assertTrue(changed.size() == 1, "Crafter duplicated the converted receptical");
		CompatibilityTests.assertChangedBottle(context, changed.get(0));

		List<ItemStack> dose = runCrafter(context, new BlockPos(2, 2, 5), 2,
				CompatibilityTests.extractBottle(20), new ItemStack(Items.PAPER));
		context.assertTrue(dose.size() == 2, "Crafter lost the fluid-aware remainder");
		context.assertTrue(dose.stream().anyMatch(s -> s.isOf(PSItems.LSA_SQUARE) && s.getCount() == 1), "Crafter produced no dose");
		context.assertTrue(dose.stream().anyMatch(s -> ItemStack.areEqual(s, CompatibilityTests.extractBottle(19))), "Crafter returned incorrect fluid remainder");

		List<ItemStack> brewed = runCrafter(context, new BlockPos(5, 2, 5), 2,
				new ItemStack(PSItems.BOTTLE), new ItemStack(Items.WATER_BUCKET), new ItemStack(PSItems.COCA_LEAVES), new ItemStack(PSItems.COCA_LEAVES));
		context.assertTrue(brewed.size() == 2 && brewed.stream().anyMatch(s -> s.isOf(Items.BUCKET)), "Crafter lost fill recipe remainder");
		ItemStack bottle = brewed.stream().filter(s -> s.isOf(PSItems.BOTTLE)).findFirst().orElse(ItemStack.EMPTY);
		CompatibilityTests.assertFluid(context, bottle, PSFluids.COCA_TEA, 500, new NbtCompound());
	}

	private static List<ItemStack> runCrafter(TestContext context, BlockPos pos, int width, ItemStack... input) {
		context.setBlockState(pos, AllBlocks.MECHANICAL_CRAFTER.get());
		MechanicalCrafterBlockEntity crafter = (MechanicalCrafterBlockEntity) context.getBlockEntity(pos);
		NbtCompound data = crafter.createNbt();
		NbtCompound grouped = new NbtCompound();
		NbtList grid = new NbtList();
		for (int i = 0; i < input.length; i++) {
			NbtCompound entry = new NbtCompound();
			entry.putInt("x", i % width);
			// count grouped rows from the bottom, unlike the recipe grid
			entry.putInt("y", (input.length - 1 - i) / width);
			entry.put("item", input[i].writeNbt(new NbtCompound()));
			grid.add(entry);
		}
		grouped.put("Grid", grid);
		data.put("GroupedItems", grouped);
		// resume an already assembled craft at the production recipe application boundary
		data.putString("Phase", "ASSEMBLING");
		data.putInt("CountDown", -1);
		crafter.readNbt(data);
		crafter.tick();
		NbtCompound result = crafter.createNbt();
		context.assertTrue("CRAFTING".equals(result.getString("Phase")), "Mechanical crafter did not apply the recipe");
		List<ItemStack> output = new ArrayList<>();
		for (NbtElement element : result.getCompound("GroupedItems").getList("Grid", NbtElement.COMPOUND_TYPE)) {
			ItemStack stack = ItemStack.fromNbt(((NbtCompound) element).getCompound("item"));
			if (!stack.isEmpty()) {
				output.add(stack);
			}
		}
		return output;
	}

	static void basinCrafting(TestContext context) {
		List<ItemStack> changed = runBasin(context, new BlockPos(2, 2, 2), "bottle_to_molotov",
				CompatibilityTests.filledBottle(), new ItemStack(Items.WHITE_WOOL));
		context.assertTrue(changed.size() == 1, "Basin duplicated converted receptical");
		CompatibilityTests.assertChangedBottle(context, changed.get(0));

		List<ItemStack> dose = runBasin(context, new BlockPos(5, 2, 2), "lsa_square",
				CompatibilityTests.extractBottle(20), new ItemStack(Items.PAPER));
		context.assertTrue(dose.size() == 2, "Basin lost fluid-aware remainder");
		context.assertTrue(dose.stream().anyMatch(s -> s.isOf(PSItems.LSA_SQUARE) && s.getCount() == 1), "Basin produced no dose");
		context.assertTrue(dose.stream().anyMatch(s -> ItemStack.areEqual(s, CompatibilityTests.extractBottle(19))), "Basin returned incorrect fluid remainder");

		List<ItemStack> brewed = runBasin(context, new BlockPos(2, 2, 5), "fluids/holder_with_coca_tea",
				new ItemStack(PSItems.BOTTLE), new ItemStack(Items.WATER_BUCKET), new ItemStack(PSItems.COCA_LEAVES, 2));
		context.assertTrue(brewed.size() == 2 && brewed.stream().anyMatch(s -> s.isOf(Items.BUCKET)), "Basin lost fill recipe remainder");
		ItemStack bottle = brewed.stream().filter(s -> s.isOf(PSItems.BOTTLE)).findFirst().orElse(ItemStack.EMPTY);
		CompatibilityTests.assertFluid(context, bottle, PSFluids.COCA_TEA, 500, new NbtCompound());

		BasinBlockEntity wrong = populateBasin(context, new BlockPos(5, 2, 5), CompatibilityTests.filledBottle(), new ItemStack(Items.PAPER));
		CraftingRecipe doseRecipe = CompatibilityTests.recipe(context, "lsa_square");
		Storage<ItemVariant> inventory = wrong.getItemStorage(null);
		List<ItemStack> before = contents(inventory);
		context.assertFalse(BasinRecipe.match(wrong, doseRecipe), "Basin matched the wrong fluid");
		context.assertFalse(BasinRecipe.apply(wrong, doseRecipe), "Basin crafted with the wrong fluid");
		assertUnchanged(context, before, inventory);
	}

	private static List<ItemStack> runBasin(TestContext context, BlockPos pos, String path, ItemStack... inputs) {
		BasinBlockEntity basin = populateBasin(context, pos, inputs);
		Storage<ItemVariant> inventory = basin.getItemStorage(null);
		CraftingRecipe recipe = CompatibilityTests.recipe(context, path);
		List<ItemStack> before = contents(inventory);
		BlockPos mixerPos = pos.up(2);
		context.setBlockState(mixerPos, AllBlocks.MECHANICAL_MIXER.get());
		var mixer = context.getBlockEntity(mixerPos);
		try {
			var lookup = mixer.getClass().getDeclaredMethod("getMatchingRecipes");
			lookup.setAccessible(true);
			context.assertTrue(((List<?>) lookup.invoke(mixer)).contains(recipe), "Mixer did not discover " + path);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Could not inspect mixer recipe discovery", e);
		}
		context.assertTrue(BasinRecipe.match(basin, recipe), "Basin did not match " + path);
		assertUnchanged(context, before, inventory);
		context.assertTrue(BasinRecipe.apply(basin, recipe), "Basin did not apply " + path);
		return contents(inventory);
	}

	private static BasinBlockEntity populateBasin(TestContext context, BlockPos pos, ItemStack... inputs) {
		context.setBlockState(pos, AllBlocks.BASIN.get().getDefaultState().with(BasinBlock.FACING, Direction.DOWN));
		BasinBlockEntity basin = (BasinBlockEntity) context.getBlockEntity(pos);
		Storage<ItemVariant> inventory = basin.getItemStorage(null);
		try (Transaction transaction = Transaction.openOuter()) {
			for (ItemStack stack : inputs) {
				context.assertTrue(inventory.insert(ItemVariant.of(stack), stack.getCount(), transaction) == stack.getCount(), "Could not populate the basin");
			}
			transaction.commit();
		}
		return basin;
	}

	private static void assertUnchanged(TestContext context, List<ItemStack> before, Storage<ItemVariant> inventory) {
		List<ItemStack> after = contents(inventory);
		context.assertTrue(before.size() == after.size(), "Basin simulation changed item count");
		for (int i = 0; i < before.size(); i++) {
			context.assertTrue(ItemStack.areEqual(before.get(i), after.get(i)), "Basin simulation mutated input");
		}
	}

	private static List<ItemStack> contents(Storage<ItemVariant> storage) {
		List<ItemStack> contents = new ArrayList<>();
		for (var view : storage) {
			if (!view.isResourceBlank() && view.getAmount() > 0) {
				contents.add(view.getResource().toStack((int) view.getAmount()));
			}
		}
		return contents;
	}
}
