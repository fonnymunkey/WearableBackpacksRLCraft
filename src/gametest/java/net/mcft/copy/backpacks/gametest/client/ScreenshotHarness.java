package net.mcft.copy.backpacks.gametest.client;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import net.mcft.copy.backpacks.BackpacksContent;
import net.mcft.copy.backpacks.WearableBackpacks;
import net.mcft.copy.backpacks.api.BackpackHelper;
import net.mcft.copy.backpacks.block.entity.TileEntityBackpack;

/** Dev-only visual check (./gradlew runClientTest under a display, e.g. Xvfb).
 *  Only active with -Dwearablebackpacks.screenshotHarness=true. It creates a flat creative world,
 *  builds a scene (placed backpacks, open lid, mobs wearing backpacks, the player wearing one),
 *  saves screenshots to run/screenshots/wbtest_*.png, then quits the game. */
@Mod.EventBusSubscriber(modid = WearableBackpacks.MOD_ID, value = Dist.CLIENT)
public final class ScreenshotHarness {

	private static final Logger LOG = LogManager.getLogger("wearablebackpacks:screenshots");
	private static final boolean ENABLED = Boolean.getBoolean("wearablebackpacks.screenshotHarness");

	private static boolean worldRequested = false;
	private static int ticksInWorld = -1;
	/** Steps to run, each at a given tick after joining the world. */
	private static final List<Step> steps = new ArrayList<>();
	private record Step(int tick, Runnable action) {}

	private ScreenshotHarness() {}

	// ---- 1. create the world from the title screen ----

	@SubscribeEvent
	public static void onScreenInit(ScreenEvent.Init.Post event) {
		// A fresh run dir shows the accessibility welcome screen before the title screen; either works
		if (!ENABLED || worldRequested || !((event.getScreen() instanceof TitleScreen)
			|| (event.getScreen() instanceof AccessibilityOnboardingScreen))) return;
		worldRequested = true;
		GameRules rules = new GameRules();
		rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
		rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
		rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
		LevelSettings settings = new LevelSettings("wbtest-" + System.currentTimeMillis(), GameType.CREATIVE,
			false, Difficulty.EASY, true, rules, WorldDataConfiguration.DEFAULT);
		LOG.info("Creating flat test world {}", settings.levelName());
		// Superflat so the scene is on a clean, even floor
		Minecraft.getInstance().createWorldOpenFlows().createFreshLevel(settings.levelName(), settings,
			new WorldOptions(0, false, false),
			access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
	}

	// ---- 2. drive the scene, one step per tick ----

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (!ENABLED || (event.phase != TickEvent.Phase.END)) return;
		Minecraft mc = Minecraft.getInstance();
		if ((mc.player == null) || (mc.level == null) || (mc.getSingleplayerServer() == null)) return;
		if (ticksInWorld < 0) { ticksInWorld = 0; planSteps(); LOG.info("Joined test world, running {} steps", steps.size()); }
		ticksInWorld++;
		for (Step step : steps)
			if (step.tick() == ticksInWorld) {
				try { step.action().run(); }
				catch (Exception ex) { LOG.error("Screenshot step at tick {} failed", ticksInWorld, ex); }
			}
	}

	/** The scene: player at (0.5, y, 0.5) looking south (+Z) at the backpacks and mobs. */
	private static void planSteps() {
		Minecraft mc = Minecraft.getInstance();
		steps.clear();
		// Let chunks load, then build the scene on the server thread.
		at(60, () -> onServer(ScreenshotHarness::buildScene));

		// First person: placed backpacks (closed + open lid) and mobs facing towards / away from us.
		at(100, () -> { mc.options.hideGui = true; mc.options.setCameraType(CameraType.FIRST_PERSON); });
		at(110, () -> shot("01_scene_first_person"));
		// HUD on: held backpack item (tinted) in hand and in the hotbar.
		at(115, () -> mc.options.hideGui = false);
		at(125, () -> shot("02_hud_held_item"));
		// Third person: the player's own worn backpack from behind and the front.
		at(130, () -> { mc.options.hideGui = true; mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); });
		at(140, () -> shot("03_player_worn_back"));
		at(145, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		at(155, () -> shot("04_player_worn_front"));
		// Side view of the mob lineup (adult and baby scaling).
		at(160, () -> { mc.options.setCameraType(CameraType.FIRST_PERSON); onServer(s -> player(s).connection.teleport(-4.0, surface(s) + 0.5, 5.0, -90, 15)); });
		at(175, () -> shot("05_mobs_side"));
		// Close-up of the placed backpacks from above at an angle.
		at(180, () -> onServer(s -> player(s).connection.teleport(1.5, surface(s) + 1.2, 1.2, 0, 35)));
		at(195, () -> shot("06_placed_closeup"));
		// Side-on close-up of the open lid (pack at 2,y,3 faces south; we look west at it from the east).
		at(196, () -> onServer(s -> player(s).connection.teleport(4.0, surface(s), 3.5, 90, 35)));
		at(203, () -> shot("06b_open_lid_side"));
		// The backpack screen (9x4) opened from the placed block.
		at(205, () -> { mc.options.hideGui = false; onServer(ScreenshotHarness::openPlaced); });
		at(218, () -> shot("07_backpack_gui"));
		at(222, () -> { if (mc.player != null) mc.player.closeContainer(); });
		at(230, () -> { LOG.info("Screenshot harness done"); mc.stop(); });
	}

	private static void at(int tick, Runnable action) { steps.add(new Step(tick, action)); }

	// ---- scene setup (server thread) ----

	private static void buildScene(MinecraftServer server) {
		ServerPlayer player = player(server);
		ServerLevel level = player.serverLevel();
		int y = floorY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0);
		level.setDayTime(6000);
		player.getAbilities().flying = true;
		player.onUpdateAbilities();
		player.connection.teleport(0.5, y, 0.5, 0, 15);

		// Placed backpacks: one closed facing us, one with its lid open facing away.
		placeBackpack(level, new BlockPos(0, y, 3), Direction.NORTH, 0xA02020, false);
		placeBackpack(level, new BlockPos(2, y, 3), Direction.SOUTH, -1, true);

		// Mobs wearing backpacks: facing us, facing away, a baby, and a skeleton.
		spawnWearing(level, EntityType.ZOMBIE,   -2.5, y, 5.5, 180, 0x3060C0, false);
		spawnWearing(level, EntityType.ZOMBIE,   -1.0, y, 6.5,   0, 0x30A030, false);
		spawnWearing(level, EntityType.ZOMBIE,    3.5, y, 6.0,   0, 0xE0C020, true);
		spawnWearing(level, EntityType.SKELETON,  5.0, y, 5.0,  20, -1, false);

		// The player wears one and holds another.
		ItemStack worn = dyed(0x8040A0);
		BackpackHelper.setEquippedBackpack(player, worn, BackpackHelper.getBackpackType(worn).createBackpackData(worn));
		player.setItemInHand(InteractionHand.MAIN_HAND, dyed(0xC06020));
		LOG.info("Scene built at y={}", y);
	}

	private static void placeBackpack(ServerLevel level, BlockPos pos, Direction facing, int color, boolean open) {
		ItemStack stack = dyed(color);
		level.setBlockAndUpdate(pos, BackpacksContent.BACKPACK_BLOCK.get().defaultBlockState()
			.setValue(HorizontalDirectionalBlock.FACING, facing));
		if (level.getBlockEntity(pos) instanceof TileEntityBackpack be) {
			be.setStack(stack);
			be.setData(BackpackHelper.getBackpackType(stack).createBackpackData(stack));
			if (open) be.setPlayersUsing(1); // opens the lid on clients via a block event
			be.syncToClients();
		}
	}

	private static void spawnWearing(ServerLevel level, EntityType<? extends Mob> type, double x, int y, double z,
	                                 float yaw, int color, boolean baby) {
		Mob mob = type.create(level);
		if (mob == null) return;
		mob.moveTo(x, y, z, yaw, 0);
		mob.setYHeadRot(yaw);
		mob.setYBodyRot(yaw);
		mob.setNoAi(true);
		mob.setPersistenceRequired();
		mob.setBaby(baby);
		// A helmet stops undead burning in daylight, so the flames don't hide the backpack
		mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CHAINMAIL_HELMET));
		level.addFreshEntity(mob);
		ItemStack stack = dyed(color);
		BackpackHelper.setEquippedBackpack(mob, stack, BackpackHelper.getBackpackType(stack).createBackpackData(stack));
	}

	/** Opens the closed placed backpack's screen for the player, like right-clicking it. */
	private static void openPlaced(MinecraftServer server) {
		ServerPlayer player = player(server);
		BlockPos pos = new BlockPos(0, surface(server), 3);
		player.serverLevel().getBlockState(pos).use(player.serverLevel(), player, InteractionHand.MAIN_HAND,
			new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false));
	}

	// ---- helpers ----

	/** A backpack item, dyed unless color is -1 (default leather brown). */
	private static ItemStack dyed(int color) {
		ItemStack stack = new ItemStack(BackpacksContent.BACKPACK.get());
		if (color != -1) ((DyeableLeatherItem)stack.getItem()).setColor(stack, color);
		return stack;
	}

	private static ServerPlayer player(MinecraftServer server) { return server.getPlayerList().getPlayers().get(0); }

	/** First air block above the superflat floor, saved when the scene is built
	 *  (re-reading the heightmap later would count anything placed in the scene). */
	private static int floorY;
	private static int surface(MinecraftServer server) { return floorY; }

	private static void onServer(Consumer<MinecraftServer> action) {
		MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
		server.execute(() -> {
			try { action.accept(server); }
			catch (Exception ex) { LOG.error("Server-side scene step failed", ex); }
		});
	}

	/** Saves the last rendered frame to run/screenshots/wbtest_<name>.png. */
	private static void shot(String name) {
		Minecraft mc = Minecraft.getInstance();
		Screenshot.grab(new File(mc.gameDirectory.getAbsolutePath()), "wbtest_" + name + ".png",
			mc.getMainRenderTarget(), msg -> LOG.info("Screenshot {}: {}", name, msg.getString()));
	}

}
