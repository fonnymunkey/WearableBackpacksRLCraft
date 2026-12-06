package net.mcft.copy.backpacks.gametest;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import net.mcft.copy.backpacks.BackpacksContent;
import net.mcft.copy.backpacks.WearableBackpacks;
import net.mcft.copy.backpacks.api.BackpackHelper;
import net.mcft.copy.backpacks.api.BackpackRegistry;
import net.mcft.copy.backpacks.api.IBackpack;
import net.mcft.copy.backpacks.block.entity.TileEntityBackpack;
import net.mcft.copy.backpacks.compat.CuriosCompat;
import net.mcft.copy.backpacks.container.ContainerBackpack;
import net.mcft.copy.backpacks.misc.BackpackCapability;
import net.mcft.copy.backpacks.misc.BackpackDataItems;

/** Dev-only GameTests for the backpack's gameplay (run with ./gradlew runGameTestServer).
 *  Every test uses the "platform" structure: a 9x9 stone floor (relative y=FLOOR) with air above.
 *  Mock server players stand in for real ones; they're removed at the end of each test. */
@GameTestHolder(WearableBackpacks.MOD_ID)
@PrefixGameTestTemplate(false)
public class BackpackGameTests {

	private static final String PLATFORM = "platform";
	private static int playerCount = 0;
	/** Relative Y of the stone floor (the framework puts the structure one block above the test origin). */
	private static final int FLOOR = 1;
	/** Relative Y of the air layer on top of the floor. */
	private static final int ABOVE = FLOOR + 1;

	// ---- helpers ----

	/** A survival mock player standing on the floor at (x, z), looking towards yaw (0 = south / +Z).
	 *  Vanilla's makeMockServerPlayerInLevel() hands PlayerList a Connection with no netty channel, which
	 *  Forge's login code (and every packet the mod/Curios sends) crashes on in 1.20.1. Wrapping the
	 *  Connection in an EmbeddedChannel gives it an in-memory channel, so packets are just queued and dropped. */
	private static ServerPlayer player(GameTestHelper helper, int x, int z, float yaw) {
		ServerLevel level = helper.getLevel();
		ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "test-player-" + (++playerCount)));
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection); // channelActive() sets connection.channel
		level.getServer().getPlayerList().placeNewPlayer(connection, player);
		player.setGameMode(GameType.SURVIVAL);
		Vec3 pos = helper.absoluteVec(new Vec3(x + 0.5, ABOVE, z + 0.5));
		player.moveTo(pos.x, pos.y, pos.z, yaw, 0);
		player.setYHeadRot(yaw);
		player.setYBodyRot(yaw);
		return player;
	}

	/** Removes mock players so they don't linger after the test. */
	private static void cleanup(GameTestHelper helper, ServerPlayer... players) {
		for (ServerPlayer p : players) helper.getLevel().getServer().getPlayerList().remove(p);
	}

	/** A backpack item stack. */
	private static ItemStack backpack() { return new ItemStack(BackpacksContent.BACKPACK.get()); }

	/** A hit on the top face of the floor block at (x, z). */
	private static BlockHitResult floorHit(GameTestHelper helper, int x, int z) {
		BlockPos floor = helper.absolutePos(new BlockPos(x, FLOOR, z));
		return new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false);
	}

	/** Puts a backpack with 5 diamonds in slot 0 on the player's back (through the normal API). */
	private static void equipWithDiamonds(ServerPlayer player) {
		ItemStack stack = backpack();
		BackpackDataItems data = (BackpackDataItems)BackpackHelper.getBackpackType(stack).createBackpackData(stack);
		data.getItems().setStackInSlot(0, new ItemStack(Items.DIAMOND, 5));
		BackpackHelper.setEquippedBackpack(player, stack, data);
	}

	/** Returns the diamonds in slot 0 of a backpack's contents (0 if none). */
	private static int diamonds(IBackpack backpack) {
		if ((backpack == null) || !(backpack.getData() instanceof BackpackDataItems data)) return 0;
		ItemStack stack = data.getItems().getStackInSlot(0);
		return stack.is(Items.DIAMOND) ? stack.getCount() : 0;
	}

	/** Item entities inside this test's own 9x9 area (tests run side by side, so don't look further). */
	private static List<ItemEntity> items(GameTestHelper helper) {
		AABB area = new AABB(helper.absolutePos(BlockPos.ZERO), helper.absolutePos(new BlockPos(9, 6, 9)));
		return helper.getLevel().getEntitiesOfClass(ItemEntity.class, area);
	}

	/** Finds a placed backpack on the floor layer of the test area, or null. */
	private static TileEntityBackpack findPlaced(GameTestHelper helper) {
		for (int x = 0; x < 9; x++)
			for (int y = ABOVE; y < ABOVE + 3; y++)
				for (int z = 0; z < 9; z++)
					if (helper.getLevel().getBlockEntity(helper.absolutePos(new BlockPos(x, y, z))) instanceof TileEntityBackpack be)
						return be;
		return null;
	}

	// ---- tests ----

	/** Right clicking the top of a block with a backpack places it there, with fresh contents. */
	@GameTest(template = PLATFORM)
	public static void placeFromHand(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2, 4, 0);
		player.setItemInHand(InteractionHand.MAIN_HAND, backpack());
		player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, floorHit(helper, 4, 4));
		helper.assertBlockPresent(BackpacksContent.BACKPACK_BLOCK.get(), new BlockPos(4, ABOVE, 4));
		TileEntityBackpack be = (TileEntityBackpack)helper.getBlockEntity(new BlockPos(4, ABOVE, 4));
		helper.assertTrue(be.getStack().is(BackpacksContent.BACKPACK.get()), "placed backpack has no stack");
		helper.assertTrue(be.getData() instanceof BackpackDataItems d && d.getSize().getColumns() == 9 && d.getSize().getRows() == 4,
			"placed backpack should get a 9x4 inventory");
		cleanup(helper, player);
		helper.succeed();
	}

	/** Right clicking a placed backpack opens a 9x4 screen; closing it closes the lid. */
	@GameTest(template = PLATFORM)
	public static void openAndClose(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2, 4, 0);
		player.setItemInHand(InteractionHand.MAIN_HAND, backpack());
		player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, floorHit(helper, 4, 4));
		BlockPos pos = new BlockPos(4, ABOVE, 4);
		helper.useBlock(pos, player);
		helper.assertTrue(player.containerMenu instanceof ContainerBackpack menu
			&& menu.size.getColumns() == 9 && menu.size.getRows() == 4 && menu.slots.size() == 36 + 36,
			"expected a 9x4 backpack screen, got " + player.containerMenu);
		TileEntityBackpack be = (TileEntityBackpack)helper.getBlockEntity(pos);
		helper.assertTrue(be.getPlayersUsing() == 1, "lid should be open (1 user), was " + be.getPlayersUsing());
		player.closeContainer();
		helper.assertTrue(be.getPlayersUsing() == 0, "lid should close, users " + be.getPlayersUsing());
		cleanup(helper, player);
		helper.succeed();
	}

	/** Breaking a placed backpack while sneaking puts it in the Curios back slot, contents and all. */
	@GameTest(template = PLATFORM)
	public static void equipBySneakBreak(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2, 4, 0);
		equipWithDiamonds(player);
		// Place it down first (sneak + right click ground), then pick it back up.
		player.setShiftKeyDown(true);
		player.gameMode.useItemOn(player, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, floorHit(helper, 4, 4));
		BlockPos pos = new BlockPos(4, ABOVE, 4);
		helper.assertBlockPresent(BackpacksContent.BACKPACK_BLOCK.get(), pos);
		player.gameMode.destroyBlock(helper.absolutePos(pos));
		helper.assertBlockNotPresent(BackpacksContent.BACKPACK_BLOCK.get(), pos);
		helper.assertTrue(CuriosCompat.getBackpackSlotStack(player).is(BackpacksContent.BACKPACK.get()), "backpack should be in the back slot");
		helper.assertTrue(diamonds(BackpackHelper.getBackpack(player)) == 5, "contents should move to the wearer");
		helper.assertTrue(items(helper).isEmpty(), "nothing should drop when equipping, found " + items(helper));
		cleanup(helper, player);
		helper.succeed();
	}

	/** Sneak + right click on the ground with an empty hand takes the backpack off and places it. */
	@GameTest(template = PLATFORM)
	public static void unequipBySneakRightClick(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2, 4, 0);
		equipWithDiamonds(player);
		helper.assertTrue(CuriosCompat.getBackpackSlotStack(player).is(BackpacksContent.BACKPACK.get()), "setup: back slot");
		player.setShiftKeyDown(true);
		player.gameMode.useItemOn(player, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, floorHit(helper, 5, 4));
		BlockPos pos = new BlockPos(5, ABOVE, 4);
		helper.assertBlockPresent(BackpacksContent.BACKPACK_BLOCK.get(), pos);
		helper.assertTrue(diamonds((TileEntityBackpack)helper.getBlockEntity(pos)) == 5, "placed backpack should keep the contents");
		helper.assertTrue(CuriosCompat.getBackpackSlotStack(player).isEmpty(), "back slot should be empty");
		helper.assertTrue(BackpackHelper.getBackpackCapability(player).getData() == null, "wearer should no longer hold the contents");
		cleanup(helper, player);
		helper.succeed();
	}

	/** With something else in the back slot, sneak-breaking just breaks the backpack and drops everything. */
	@GameTest(template = PLATFORM)
	public static void backSlotTakenDropsInstead(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2, 4, 0);
		equipWithDiamonds(player);
		player.setShiftKeyDown(true);
		player.gameMode.useItemOn(player, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, floorHit(helper, 4, 4));
		// Straight into the slot (like another mod's back item would be): CuriosCompat only puts backpacks there.
		top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player).resolve().orElseThrow()
			.getStacksHandler(CuriosCompat.SLOT).orElseThrow().getStacks().setStackInSlot(0, new ItemStack(Items.ELYTRA));
		player.gameMode.destroyBlock(helper.absolutePos(new BlockPos(4, ABOVE, 4)));
		helper.assertTrue(CuriosCompat.getBackpackSlotStack(player).is(Items.ELYTRA), "elytra should stay in the back slot");
		List<ItemEntity> drops = items(helper);
		helper.assertTrue(drops.stream().anyMatch(i -> i.getItem().is(BackpacksContent.BACKPACK.get())), "backpack item should drop");
		helper.assertTrue(drops.stream().anyMatch(i -> i.getItem().is(Items.DIAMOND) && i.getItem().getCount() == 5), "contents should drop");
		cleanup(helper, player);
		helper.succeed();
	}

	/** Dying places the backpack as a block nearby with its contents, and clears the back slot. */
	@GameTest(template = PLATFORM)
	public static void deathPlacesBackpack(GameTestHelper helper) {
		ServerPlayer player = player(helper, 4, 4, 0);
		equipWithDiamonds(player);
		player.kill();
		TileEntityBackpack placed = findPlaced(helper);
		helper.assertTrue(placed != null, "backpack should be placed near the body");
		helper.assertTrue(diamonds(placed) == 5, "placed backpack should keep the contents");
		helper.assertTrue(CuriosCompat.getBackpackSlotStack(player).isEmpty(), "back slot should be cleared so Curios doesn't drop it too");
		helper.assertTrue(items(helper).stream().noneMatch(i -> i.getItem().is(BackpacksContent.BACKPACK.get())), "no backpack item should drop");
		cleanup(helper, player);
		helper.succeed();
	}

	/** With keepInventory on, the backpack stays on the player through death. */
	@GameTest(template = PLATFORM)
	public static void keepInventoryKeepsBackpack(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		GameRules.BooleanValue keep = level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
		keep.set(true, level.getServer());
		try {
			ServerPlayer player = player(helper, 4, 4, 0);
			equipWithDiamonds(player);
			player.kill();
			helper.assertTrue(findPlaced(helper) == null, "nothing should be placed with keepInventory");
			helper.assertTrue(diamonds(BackpackHelper.getBackpackCapability(player)) == 5, "contents should stay with the player");
			cleanup(helper, player);
		} finally {
			keep.set(false, level.getServer());
		}
		helper.succeed();
	}

	/** Another player behind you can open your backpack; in front of you they can't. */
	@GameTest(template = PLATFORM)
	public static void openFromBehind(GameTestHelper helper) {
		ServerPlayer carrier = player(helper, 4, 4, 0); // facing south (+Z)
		equipWithDiamonds(carrier);
		ServerPlayer front = player(helper, 4, 5, 180);  // south of the carrier, facing it
		front.interactOn(carrier, InteractionHand.MAIN_HAND);
		helper.assertTrue(!(front.containerMenu instanceof ContainerBackpack), "shouldn't open from the front");
		ServerPlayer behind = player(helper, 4, 3, 0);   // north of the carrier, facing its back
		behind.interactOn(carrier, InteractionHand.MAIN_HAND);
		helper.assertTrue(behind.containerMenu instanceof ContainerBackpack, "should open from behind, got " + behind.containerMenu);
		helper.assertTrue(BackpackHelper.getBackpack(carrier).getPlayersUsing() == 1, "carrier's lid should open");
		behind.closeContainer();
		cleanup(helper, carrier, front, behind);
		helper.succeed();
	}

	/** Wearing a backpack gives Encumbered (the default worn effect) within a few ticks. */
	@GameTest(template = PLATFORM)
	public static void wornGivesEncumbered(GameTestHelper helper) {
		ServerPlayer player = player(helper, 4, 4, 0);
		equipWithDiamonds(player);
		for (int i = 0; i < 12; i++) player.doTick();
		helper.assertTrue(player.hasEffect(BackpacksContent.ENCUMBERED.get()), "wearer should be Encumbered");
		cleanup(helper, player);
		helper.succeed();
	}

	/** If the backpack vanishes from the back slot by other means, its contents drop instead of being lost. */
	@GameTest(template = PLATFORM)
	public static void faultyRemovalDropsContents(GameTestHelper helper) {
		ServerPlayer player = player(helper, 4, 4, 0);
		equipWithDiamonds(player);
		CuriosCompat.setBackpackSlotStack(player, ItemStack.EMPTY);
		player.doTick();
		helper.assertTrue(items(helper).stream().anyMatch(i -> i.getItem().is(Items.DIAMOND) && i.getItem().getCount() == 5), "contents should drop");
		helper.assertTrue(BackpackHelper.getBackpackCapability(player).getData() == null, "contents should be cleared from the wearer");
		cleanup(helper, player);
		helper.succeed();
	}

	/** A backpack placed on death survives an explosion right away, but not 15 ticks later. */
	@GameTest(template = PLATFORM, timeoutTicks = 60)
	public static void deathBackpackResistsExplosion(GameTestHelper helper) {
		ServerPlayer player = player(helper, 4, 4, 0);
		equipWithDiamonds(player);
		player.kill();
		TileEntityBackpack placed = findPlaced(helper);
		helper.assertTrue(placed != null, "setup: backpack placed");
		BlockPos pos = placed.getBlockPos();
		Vec3 c = Vec3.atCenterOf(pos);
		helper.getLevel().explode(null, c.x, c.y, c.z, 1.5F, Level.ExplosionInteraction.BLOCK);
		helper.assertTrue(helper.getLevel().getBlockEntity(pos) instanceof TileEntityBackpack, "should survive the first explosion");
		helper.runAfterDelay(15, () -> {
			helper.getLevel().explode(null, c.x, c.y, c.z, 1.5F, Level.ExplosionInteraction.BLOCK);
			helper.assertTrue(!(helper.getLevel().getBlockEntity(pos) instanceof TileEntityBackpack), "should be destroyed later");
			helper.assertTrue(items(helper).stream().anyMatch(i -> i.getItem().is(BackpacksContent.BACKPACK.get())), "backpack should drop when blown up");
			cleanup(helper, player);
			helper.succeed();
		});
	}

	/** The leather/gold/wool recipe works, dye recipes color it, and a water cauldron washes the dye off. */
	@GameTest(template = PLATFORM)
	public static void craftDyeAndWash(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2, 4, 0);
		ServerLevel level = helper.getLevel();
		// Recipe: leather / gold / leather, leather / wool / leather, leather x3.
		TransientCraftingContainer grid = new TransientCraftingContainer(player.inventoryMenu, 3, 3);
		ItemStack[] layout = { new ItemStack(Items.LEATHER), new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.LEATHER),
		                       new ItemStack(Items.LEATHER), new ItemStack(Items.WHITE_WOOL), new ItemStack(Items.LEATHER),
		                       new ItemStack(Items.LEATHER), new ItemStack(Items.LEATHER), new ItemStack(Items.LEATHER) };
		for (int i = 0; i < 9; i++) grid.setItem(i, layout[i]);
		ItemStack crafted = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level)
			.map(r -> r.assemble(grid, level.registryAccess())).orElse(ItemStack.EMPTY);
		helper.assertTrue(crafted.is(BackpacksContent.BACKPACK.get()), "recipe should craft a backpack, got " + crafted);

		// Dye it red (vanilla armor dye recipe).
		TransientCraftingContainer dyeGrid = new TransientCraftingContainer(player.inventoryMenu, 3, 3);
		dyeGrid.setItem(0, crafted);
		dyeGrid.setItem(1, new ItemStack(Items.RED_DYE));
		ItemStack dyed = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, dyeGrid, level)
			.map(r -> r.assemble(dyeGrid, level.registryAccess())).orElse(ItemStack.EMPTY);
		helper.assertTrue(dyed.getItem() instanceof DyeableLeatherItem d && d.hasCustomColor(dyed), "dyeing should color it");

		// Wash it in a full water cauldron.
		BlockPos cauldron = new BlockPos(4, ABOVE, 4);
		helper.setBlock(cauldron, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
		player.setItemInHand(InteractionHand.MAIN_HAND, dyed);
		helper.useBlock(cauldron, player);
		ItemStack washed = player.getMainHandItem();
		helper.assertTrue(washed.is(BackpacksContent.BACKPACK.get()) && !((DyeableLeatherItem)washed.getItem()).hasCustomColor(washed),
			"cauldron should wash the dye off");
		cleanup(helper, player);
		helper.succeed();
	}

	/** A zombie set to spawn with a backpack wears one with the loot table on its first tick,
	 *  and on death places it with the 5 minute despawn timer running. */
	@GameTest(template = PLATFORM, timeoutTicks = 40)
	public static void mobSpawnsWithBackpack(GameTestHelper helper) {
		Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(4, ABOVE, 4));
		zombie.setNoAi(true);
		BackpackCapability cap = (BackpackCapability)BackpackHelper.getBackpackCapability(zombie);
		helper.assertTrue(cap != null, "zombies should be able to wear backpacks (entity list)");
		cap.spawnWith = BackpackRegistry.getBackpackEntries(zombie).get(0);
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(BackpackHelper.getBackpack(zombie) != null, "zombie should be wearing a backpack");
			helper.assertTrue(cap.mayDespawn, "a spawned-with backpack should be allowed to despawn");
			zombie.kill();
			TileEntityBackpack placed = findPlaced(helper);
			helper.assertTrue(placed != null, "zombie's backpack should be placed on death");
			// Opening it fills it from the loot table.
			BackpackDataItems data = (BackpackDataItems)placed.getData();
			long filled = data.getItemList(helper.getLevel(), null).stream().filter(s -> !s.isEmpty()).count();
			helper.assertTrue(filled > 0, "backpack should fill from wearablebackpacks:backpack/default");
			helper.succeed();
		});
	}

}
