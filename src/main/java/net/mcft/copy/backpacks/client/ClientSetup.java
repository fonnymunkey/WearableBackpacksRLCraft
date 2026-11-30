package net.mcft.copy.backpacks.client;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;

import net.mcft.copy.backpacks.BackpacksContent;
import net.mcft.copy.backpacks.api.BackpackHelper;

/** Client-only setup (the 1.12.2 mod's ProxyClient). */
public final class ClientSetup {

	private ClientSetup() {  }

	/** Called from the mod constructor on the client. */
	public static void init(IEventBus modBus) {
		modBus.addListener(ClientSetup::onClientSetup);
		modBus.addListener(ClientSetup::onRegisterRenderers);
		modBus.addListener(ClientSetup::onAddLayers);
		modBus.addListener(ClientSetup::onRegisterItemColors);
		modBus.addListener(ClientSetup::onRegisterAdditionalModels);
		modBus.addListener(ClientSetup::onModelsBaked);
		modBus.addListener(KeyBindingHandler::onRegisterKeyMappings);

		MinecraftForge.EVENT_BUS.addListener(KeyBindingHandler::onClientTick);
		MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, ClientSetup::onRenderPlayerPre);
		MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ClientSetup::onRenderPlayerPost);
	}

	private static void onClientSetup(FMLClientSetupEvent event) {
		event.enqueueWork(() -> MenuScreens.register(BackpacksContent.BACKPACK_MENU.get(), GuiBackpack::new));
	}

	private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
		event.registerBlockEntityRenderer(BackpacksContent.BACKPACK_BLOCK_ENTITY.get(), RendererBackpack.BlockEntity::new);
		event.registerEntityRenderer(BackpacksContent.FALLING_BACKPACK.get(), RendererBackpack.Falling::new);
	}

	/** Adds the backpack layer to player renderers and to every living entity's renderer
	 *  (the layer only draws on entities that are actually wearing a backpack, so any mob
	 *  added to the config's entity list shows its backpack). */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static void onAddLayers(EntityRenderersEvent.AddLayers event) {
		for (String skin : event.getSkins()) {
			if (event.getSkin(skin) instanceof PlayerRenderer renderer)
				renderer.addLayer(new RendererBackpack.Layer<>(renderer));
		}
		// Some mods share one renderer between entity types; only add the layer once to each.
		Set<EntityRenderer<?>> done = Collections.newSetFromMap(new IdentityHashMap<>());
		for (EntityType<?> type : ForgeRegistries.ENTITY_TYPES.getValues()) {
			EntityRenderer<?> renderer;
			try { renderer = event.getRenderer((EntityType)type); }
			catch (Exception ex) { continue; } // Some types have no renderer, or not a living one.
			if ((renderer instanceof LivingEntityRenderer living) && done.add(renderer))
				living.addLayer(new RendererBackpack.Layer<>(living));
		}
	}

	/** Colors the dyeable parts of the backpack item (leather brown by default). */
	private static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
		event.register((stack, tintIndex) ->
			(tintIndex == 0) ? ((DyeableLeatherItem)stack.getItem()).getColor(stack) : -1,
			BackpacksContent.BACKPACK.get());
	}

	/** The three backpack parts are drawn separately, so they're loaded as extra models. */
	private static void onRegisterAdditionalModels(ModelEvent.RegisterAdditional event) {
		event.register(RendererBackpack.MODEL_BACKPACK);
		event.register(RendererBackpack.MODEL_BACKPACK_TOP);
		event.register(RendererBackpack.MODEL_BACKPACK_STRAPS);
	}

	private static void onModelsBaked(ModelEvent.BakingCompleted event) {
		RendererBackpack.onModelsBaked(event.getModels());
	}


	// Lots of code just to disable capes when backpacks are equipped!

	/** The player whose cape we hid for the current draw, or null. Tracking the player (not just a flag)
	 *  matters: if another mod cancels the draw after our Pre handler, Post never fires for that player,
	 *  and a plain flag would make us "restore" the cape on whichever player is drawn next. */
	private static Player _hiddenCape = null;

	/** Hides the cape of players wearing a backpack by briefly marking it as not shown. */
	private static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
		// A cape still hidden from an earlier draw that got cancelled: show it again first.
		restoreCape();
		Player player = event.getEntity();
		if ((BackpackHelper.getBackpack(player) == null) ||
		    !player.isModelPartShown(PlayerModelPart.CAPE)) return;
		setWearing(player, PlayerModelPart.CAPE, false);
		_hiddenCape = player;
	}

	/** Shows the cape again after the player is drawn. */
	private static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
		if (event.getEntity() == _hiddenCape) restoreCape();
	}

	/** Shows the hidden cape again, if there is one. */
	private static void restoreCape() {
		if (_hiddenCape == null) return;
		setWearing(_hiddenCape, PlayerModelPart.CAPE, true);
		_hiddenCape = null;
	}

	/** Sets whether the player is showing the specified model part (only on this client). */
	private static void setWearing(Player player, PlayerModelPart part, boolean value) {
		byte current = player.getEntityData().get(Player.DATA_PLAYER_MODE_CUSTOMISATION);
		if (value) current |= (byte)part.getMask();
		else current &= (byte)~part.getMask();
		player.getEntityData().set(Player.DATA_PLAYER_MODE_CUSTOMISATION, current);
	}

}
