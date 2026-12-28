package ivorius.psychedelicraft.gametest;

import ivorius.psychedelicraft.block.PSBlocks;
import ivorius.psychedelicraft.block.entity.FlaskBlockEntity;
import ivorius.psychedelicraft.fluid.PSFluids;
import ivorius.psychedelicraft.fluid.SimpleFluid;
import ivorius.psychedelicraft.fluid.container.MutableFluidContainer;
import ivorius.psychedelicraft.fluid.container.Resovoir;
import ivorius.psychedelicraft.item.PSItems;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.Fluids;
import net.minecraft.inventory.CraftingInventory;
import net.minecraft.item.DyeableItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class CompatibilityTests implements FabricGameTest {
	private static final int COLOR = 0x345678;

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void runtimeProfile(TestContext context) {
		String expected = System.getProperty("psychedelicraft.gametest.withCreate");
		context.assertTrue("true".equals(expected) || "false".equals(expected), "Set the expected Create runtime profile");
		context.assertTrue(FabricLoader.getInstance().isModLoaded("create") == Boolean.parseBoolean(expected), "Create runtime profile mismatch");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void nativeCrafting(TestContext context) {
		CraftingInventory glass = grid(3, 3,
				ItemStack.EMPTY, new ItemStack(Items.RED_STAINED_GLASS), ItemStack.EMPTY,
				new ItemStack(Items.RED_STAINED_GLASS), ItemStack.EMPTY, new ItemStack(Items.RED_STAINED_GLASS),
				new ItemStack(Items.RED_STAINED_GLASS), new ItemStack(Items.RED_STAINED_GLASS), new ItemStack(Items.RED_STAINED_GLASS));
		ItemStack colored = craft(context, "bottle", glass);
		context.assertTrue(colored.isOf(PSItems.BOTTLE) && colored.getCount() == 8, "Wrong bottle result");
		context.assertTrue(((DyeableItem) colored.getItem()).getColor(colored) == DyeColor.RED.getSignColor(), "Bottle lost its dye");

		ItemStack source = filledBottle();
		ItemStack original = source.copy();
		CraftingInventory change = grid(2, 1, source, new ItemStack(Items.WHITE_WOOL));
		ItemStack changed = craft(context, "bottle_to_molotov", change);
		assertChangedBottle(context, changed);
		context.assertTrue(ItemStack.areEqual(source, original), "Craft mutated its input");
		context.assertTrue(recipe(context, "bottle_to_molotov").getRemainder(change).stream().allMatch(ItemStack::isEmpty), "Change duplicated a receptical");

		CraftingInventory fill = grid(2, 2, new ItemStack(PSItems.BOTTLE), new ItemStack(Items.WATER_BUCKET),
				new ItemStack(PSItems.COCA_LEAVES), new ItemStack(PSItems.COCA_LEAVES));
		ItemStack brewed = craft(context, "fluids/holder_with_coca_tea", fill);
		assertFluid(context, brewed, PSFluids.COCA_TEA, 500, new NbtCompound());
		context.assertTrue(brewed.isOf(PSItems.BOTTLE), "Fill ignored the selected receptical");
		var fillRemainders = recipe(context, "fluids/holder_with_coca_tea").getRemainder(fill);
		context.assertTrue(fillRemainders.get(0).isEmpty() && fillRemainders.get(1).isOf(Items.BUCKET), "Wrong fill recipe remainder");

		ItemStack extract = extractBottle(20);
		CraftingInventory dose = grid(2, 1, extract, new ItemStack(Items.PAPER));
		CraftingRecipe doseRecipe = recipe(context, "lsa_square");
		var fluidAware = (ivorius.psychedelicraft.recipe.FluidAwareShapelessRecipe) doseRecipe;
		context.assertTrue(doseRecipe.matches(dose, context.getWorld()), "Dose mismatch: " + extract.getNbt() + "; ingredients: " + fluidAware.getFluidAwareIngredients().stream().map(ingredient -> ingredient + " bottle=" + ingredient.test(extract) + " fluid=" + ingredient.fluid().map(f -> f.test(extract)) + " receptical=" + ingredient.receptical().map(f -> f.test(extract)) + " paper=" + ingredient.test(new ItemStack(Items.PAPER))).toList());
		context.assertTrue(craft(context, "lsa_square", dose).isOf(PSItems.LSA_SQUARE), "Wrong fluid-aware output");
		context.assertTrue(ItemStack.areEqual(doseRecipe.getRemainder(dose).get(0), extractBottle(19)), "Wrong fluid-aware remainder");
		context.assertTrue(ItemStack.areEqual(extract, extractBottle(20)), "Remainder mutated its input");
		context.assertFalse(doseRecipe.matches(grid(2, 1, filledBottle(), new ItemStack(Items.PAPER)), context.getWorld()), "Matched incorrect fluid");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void reservoirTransactions(TestContext context) {
		int[] fills = {0};
		int[] drains = {0};
		Resovoir tank = new Resovoir(2000, new Resovoir.ChangeListener() {
			@Override
			public void onDrain(Resovoir reservoir) {
				drains[0]++;
			}

			@Override
			public void onFill(Resovoir reservoir, int amountFilled) {
				fills[0] += amountFilled;
			}
		});
		var storage = tank.getFluidStorage();
		FluidVariant fluid = FluidVariant.of(PSFluids.MORNING_GLORY_EXTRACT.getPhysical().getStandingFluid(), attributes());
		NbtCompound other = attributes();
		other.putInt("distillation", 1);
		FluidVariant wrong = FluidVariant.of(fluid.getFluid(), other);
		context.assertTrue(storage.getCapacity() == 2 * FluidConstants.BUCKET && storage.isResourceBlank(), "Incorrect initial storage view");
		try (Transaction outer = Transaction.openOuter()) {
			context.assertTrue(storage.insert(fluid, 80, outer) == 0, "Accepted a fractional native level");
			context.assertTrue(storage.insert(fluid, FluidConstants.BUCKET, outer) == FluidConstants.BUCKET, "Could not insert a bucket");
			context.assertTrue(storage.getAmount() == FluidConstants.BUCKET && tank.getLevel() == 1000, "Wrong bucket conversion");
			try (Transaction inner = outer.openNested()) {
				context.assertTrue(storage.extract(fluid, 81, inner) == 81, "Could not extract a level");
			}
			context.assertTrue(tank.getLevel() == 1000, "Nested abort did not restore contents");
			try (Transaction inner = outer.openNested()) {
				context.assertTrue(storage.insert(fluid, 81, inner) == 81, "Could not insert a level");
				inner.commit();
			}
			context.assertTrue(tank.getLevel() == 1001, "Nested commit did not retain contents");
			context.assertTrue(fills[0] == 0 && drains[0] == 0, "Callbacks ran before outer commit");
		}
		context.assertTrue(tank.isEmpty() && storage.isResourceBlank() && fills[0] == 0 && drains[0] == 0, "Outer abort leaked contents or callbacks");

		try (Transaction outer = Transaction.openOuter()) {
			context.assertTrue(storage.insert(fluid, FluidConstants.BUCKET + 80, outer) == FluidConstants.BUCKET, "Incorrect whole-level rounding");
			outer.commit();
		}
		context.assertTrue(fills[0] == 1000 && drains[0] == 0 && fluid.equals(storage.getResource()), "Commit lost fluid attributes or notification");
		NbtCompound saved = new NbtCompound();
		tank.toNbt(saved);
		try (Transaction outer = Transaction.openOuter()) {
			context.assertTrue(storage.insert(wrong, 81, outer) == 0 && storage.extract(wrong, 81, outer) == 0, "Accepted a different fluid variant tag");
			context.assertTrue(storage.extract(fluid, 80, outer) == 0, "Extracted a fractional native level");
			context.assertTrue(storage.extract(fluid, 8100, outer) == 8100, "Wrong extraction amount");
			context.assertTrue(tank.getLevel() == 900 && fluid.equals(storage.getResource()), "Wrong tentative extraction state");
		}
		NbtCompound afterAbort = new NbtCompound();
		tank.toNbt(afterAbort);
		context.assertTrue(saved.equals(afterAbort) && drains[0] == 0, "Extraction abort changed saved NBT or notified listeners");
		try (Transaction outer = Transaction.openOuter()) {
			context.assertTrue(storage.extract(fluid, 8100, outer) == 8100, "Could not extract from restored contents");
			outer.commit();
		}
		context.assertTrue(tank.getLevel() == 900 && storage.getAmount() == 72900 && drains[0] == 1, "Commit did not drain 100 native levels");
		context.assertTrue(attributes().equals(tank.getContents().getAttributes()), "Commit lost exact fluid attributes");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void flaskSidedLookup(TestContext context) {
		BlockPos pos = new BlockPos(2, 2, 2);
		context.setBlockState(pos, PSBlocks.FLASK);
		FlaskBlockEntity flask = (FlaskBlockEntity) context.getBlockEntity(pos);
		var storage = FluidStorage.SIDED.find(context.getWorld(), context.getAbsolutePos(pos), Direction.NORTH);
		context.assertTrue(storage != null, "Flask has no sided fluid storage");
		FluidVariant water = FluidVariant.of(Fluids.WATER);
		try (Transaction transaction = Transaction.openOuter()) {
			context.assertTrue(storage.insert(water, FluidConstants.BUCKET, transaction) == FluidConstants.BUCKET, "Flask refused water");
			transaction.commit();
		}
		context.assertTrue(flask.getPrimaryTank().getLevel() == 1000, "Flask did not receive one native bucket");
		var view = storage.iterator().next();
		context.assertTrue(view.getAmount() == FluidConstants.BUCKET && view.getCapacity() == 8 * FluidConstants.BUCKET, "Flask exposed wrong droplets or capacity");
		try (Transaction transaction = Transaction.openOuter()) {
			context.assertTrue(storage.extract(water, FluidConstants.BUCKET, transaction) == FluidConstants.BUCKET, "Flask refused extraction");
		}
		context.assertTrue(flask.getPrimaryTank().getLevel() == 1000, "Flask extraction aborted incorrectly");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void mechanicalCrafting(TestContext context) {
		if (FabricLoader.getInstance().isModLoaded("create")) {
			CreateTests.mechanicalCrafting(context);
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void basinCrafting(TestContext context) {
		if (FabricLoader.getInstance().isModLoaded("create")) {
			CreateTests.basinCrafting(context);
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void fanProcessing(TestContext context) {
		if (FabricLoader.getInstance().isModLoaded("create")) {
			CreateTests.fanProcessing(context);
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void vesselTransfer(TestContext context) {
		if (FabricLoader.getInstance().isModLoaded("create")) {
			CreateTests.vesselTransfer(context);
		}
		context.complete();
	}

	static CraftingRecipe recipe(TestContext context, String path) {
		return (CraftingRecipe) context.getWorld().getRecipeManager().get(new Identifier("psychedelicraft", path)).orElseThrow();
	}

	private static ItemStack craft(TestContext context, String path, CraftingInventory inventory) {
		CraftingRecipe recipe = recipe(context, path);
		context.assertTrue(recipe.matches(inventory, context.getWorld()), "Native recipe did not match: " + path);
		return recipe.craft(inventory, context.getWorld().getRegistryManager());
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

	static NbtCompound attributes() {
		NbtCompound attributes = new NbtCompound();
		attributes.putInt("distillation", 2);
		attributes.putString("label", "fixture");
		return attributes;
	}

	static ItemStack filledBottle() {
		ItemStack stack = MutableFluidContainer.of(new ItemStack(PSItems.BOTTLE))
				.withFluid(PSFluids.COCA_TEA).withLevel(300).withAttributes(attributes()).asStack();
		((DyeableItem) stack.getItem()).setColor(stack, COLOR);
		return stack;
	}

	static ItemStack extractBottle(int level) {
		ItemStack stack = MutableFluidContainer.of(new ItemStack(PSItems.BOTTLE))
				.withFluid(PSFluids.MORNING_GLORY_EXTRACT).withLevel(level).withAttributes(attributes()).asStack();
		((DyeableItem) stack.getItem()).setColor(stack, COLOR);
		return stack;
	}

	static void assertChangedBottle(TestContext context, ItemStack stack) {
		context.assertTrue(stack.isOf(PSItems.MOLOTOV_COCKTAIL), "Wrong converted receptical");
		assertFluid(context, stack, PSFluids.COCA_TEA, 300, attributes());
		context.assertTrue(((DyeableItem) stack.getItem()).getColor(stack) == COLOR, "Conversion lost the bottle color");
	}

	static void assertFluid(TestContext context, ItemStack stack, SimpleFluid fluid, int level, NbtCompound attributes) {
		MutableFluidContainer contents = MutableFluidContainer.of(stack);
		context.assertTrue(contents.getFluid() == fluid && contents.getLevel() == level, "Wrong fluid or level: " + stack);
		context.assertTrue(contents.getAttributes().equals(attributes), "Wrong fluid attributes: " + stack);
	}
}
