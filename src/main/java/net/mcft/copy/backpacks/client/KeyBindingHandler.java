package net.mcft.copy.backpacks.client;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;

import net.mcft.copy.backpacks.WearableBackpacks;
import net.mcft.copy.backpacks.api.BackpackHelper;
import net.mcft.copy.backpacks.config.ModConfig;
import net.mcft.copy.backpacks.network.BackpacksChannel;
import net.mcft.copy.backpacks.network.MessageOpenBackpack;

/** The "Open Backpack" key (B), used with the "Enable Self Interaction" setting. */
public final class KeyBindingHandler {

	private KeyBindingHandler() {  }

	public static final String CATEGORY = "key.categories." + WearableBackpacks.MOD_ID;

	public static final KeyMapping OPEN_BACKPACK = new KeyMapping(
		"key." + WearableBackpacks.MOD_ID + ".open", KeyConflictContext.IN_GAME,
		InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY);

	public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
		event.register(OPEN_BACKPACK);
	}

	/** Asks the server to open the player's own backpack when the key is pressed. */
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		while (OPEN_BACKPACK.consumeClick()) {
			Minecraft mc = Minecraft.getInstance();
			if ((mc.player != null) && ModConfig.enableSelfInteraction()
			    && (BackpackHelper.getBackpack(mc.player) != null))
				BackpacksChannel.sendToServer(new MessageOpenBackpack());
		}
	}

}
