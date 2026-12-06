package net.mcft.copy.backpacks;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.core.cauldron.CauldronInteraction;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

import net.mcft.copy.backpacks.client.ClientSetup;
import net.mcft.copy.backpacks.config.ModConfig;
import net.mcft.copy.backpacks.network.BackpacksChannel;

/** Wearable Backpacks: RLCraft Edition, ported to Forge 1.20.1.
 *  <p>
 *  Original mod by copygirl and asiekierka (with InsomniaKitten and other contributors),
 *  RLCraft Edition fork by fonnymunkey (with Nischhelm). MIT licensed, see LICENSE. */
@Mod(WearableBackpacks.MOD_ID)
public class WearableBackpacks {

	public static final String MOD_ID   = "wearablebackpacks";
	public static final String MOD_NAME = "Wearable Backpacks: RLCraft Edition";

	public static final Logger LOG = LogManager.getLogger(MOD_ID);

	public WearableBackpacks() {
		IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

		// Configs: gameplay (per world, synced), mob lists, and cosmetics.
		ModLoadingContext context = ModLoadingContext.get();
		context.registerConfig(net.minecraftforge.fml.config.ModConfig.Type.SERVER, ModConfig.SERVER_SPEC);
		context.registerConfig(net.minecraftforge.fml.config.ModConfig.Type.COMMON, ModConfig.COMMON_SPEC);
		context.registerConfig(net.minecraftforge.fml.config.ModConfig.Type.CLIENT, ModConfig.CLIENT_SPEC);
		modBus.addListener((ModConfigEvent.Loading event) -> ModConfig.onConfigChanged(event));
		modBus.addListener((ModConfigEvent.Reloading event) -> ModConfig.onConfigChanged(event));

		BackpacksContent.register(modBus);
		BackpacksChannel.register();
		modBus.addListener(this::onCommonSetup);

		MinecraftForge.EVENT_BUS.register(CommonEvents.class);

		DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientSetup.init(modBus));
	}

	private void onCommonSetup(FMLCommonSetupEvent event) {
		// Lets a water cauldron wash the dye out of backpacks, like leather armor
		// (replaces the 1.12.2 mod's DyeWashingHandler).
		event.enqueueWork(() -> CauldronInteraction.WATER.put(BackpacksContent.BACKPACK.get(), CauldronInteraction.DYED_ITEM));
	}

}
