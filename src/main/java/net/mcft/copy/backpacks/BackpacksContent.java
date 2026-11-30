package net.mcft.copy.backpacks;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import net.mcft.copy.backpacks.entity.EntityFallingBackpack;
import net.mcft.copy.backpacks.block.BlockBackpack;
import net.mcft.copy.backpacks.block.entity.TileEntityBackpack;
import net.mcft.copy.backpacks.container.ContainerBackpack;
import net.mcft.copy.backpacks.effect.EncumberedEffect;
import net.mcft.copy.backpacks.item.ItemBackpack;

/** Everything the mod registers: the backpack item and block, its block entity,
 *  its screen, and the Encumbered effect. */
public final class BackpacksContent {

	private BackpacksContent() {  }

	private static final DeferredRegister<Block> BLOCKS =
		DeferredRegister.create(ForgeRegistries.BLOCKS, WearableBackpacks.MOD_ID);
	private static final DeferredRegister<Item> ITEMS =
		DeferredRegister.create(ForgeRegistries.ITEMS, WearableBackpacks.MOD_ID);
	private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
		DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, WearableBackpacks.MOD_ID);
	private static final DeferredRegister<MenuType<?>> MENUS =
		DeferredRegister.create(ForgeRegistries.MENU_TYPES, WearableBackpacks.MOD_ID);
	private static final DeferredRegister<MobEffect> EFFECTS =
		DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, WearableBackpacks.MOD_ID);
	private static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
		DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, WearableBackpacks.MOD_ID);

	public static final RegistryObject<BlockBackpack> BACKPACK_BLOCK =
		BLOCKS.register("backpack", BlockBackpack::new);
	public static final RegistryObject<ItemBackpack> BACKPACK =
		ITEMS.register("backpack", ItemBackpack::new);
	@SuppressWarnings("DataFlowIssue") // The data fixer type is allowed to be null.
	public static final RegistryObject<BlockEntityType<TileEntityBackpack>> BACKPACK_BLOCK_ENTITY =
		BLOCK_ENTITIES.register("backpack", () ->
			BlockEntityType.Builder.of(TileEntityBackpack::new, BACKPACK_BLOCK.get()).build(null));
	public static final RegistryObject<MenuType<ContainerBackpack>> BACKPACK_MENU =
		MENUS.register("backpack", () -> IForgeMenuType.create(ContainerBackpack::new));
	public static final RegistryObject<EncumberedEffect> ENCUMBERED =
		EFFECTS.register("encumbered", EncumberedEffect::new);
	/** A backpack falling after its owner died in the air (see EntityFallingBackpack).
	 *  Updated every tick so the landing spot shown on clients matches the server. */
	public static final RegistryObject<EntityType<EntityFallingBackpack>> FALLING_BACKPACK =
		ENTITY_TYPES.register("falling_backpack", () ->
			EntityType.Builder.<EntityFallingBackpack>of(EntityFallingBackpack::new, MobCategory.MISC)
				.sized(0.5F, 0.75F).clientTrackingRange(10).updateInterval(1).fireImmune()
				.build(WearableBackpacks.MOD_ID + ":falling_backpack"));

	/** Hooks the registers up to the mod event bus. */
	public static void register(IEventBus modBus) {
		BLOCKS.register(modBus);
		ITEMS.register(modBus);
		BLOCK_ENTITIES.register(modBus);
		MENUS.register(modBus);
		EFFECTS.register(modBus);
		ENTITY_TYPES.register(modBus);
		modBus.addListener(BackpacksContent::onBuildCreativeTabs);
	}

	/** Puts the backpack in the Tools & Utilities tab (1.12.2: the Tools tab). */
	private static void onBuildCreativeTabs(BuildCreativeModeTabContentsEvent event) {
		if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) event.accept(BACKPACK);
	}

}
