package net.mcft.copy.backpacks.client;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import net.mcft.copy.backpacks.WearableBackpacks;
import net.mcft.copy.backpacks.api.BackpackHelper;
import net.mcft.copy.backpacks.api.IBackpack;
import net.mcft.copy.backpacks.config.ModConfig;
import net.mcft.copy.backpacks.item.ItemBackpack;
import net.mcft.copy.backpacks.misc.BackpackSize;

/** Client-only helpers: the backpack's tooltip and the "can't equip" chat hint. */
public final class ClientUtils {

	private ClientUtils() {  }

	private static final String TOOLTIP = "tooltip." + WearableBackpacks.MOD_ID + ".";

	/** Adds the equip / unequip / open hints (while SHIFT is held) and the "being used" line. */
	public static void addBackpackTooltip(ItemStack stack, List<Component> tooltip, TooltipFlag flag) {
		Player player = Minecraft.getInstance().player;
		IBackpack backpack = BackpackHelper.getBackpack(player);
		boolean isEquipped = ((backpack != null) && (backpack.getStack() == stack));

		// If someone's using the player's backpack right now, display it in the tooltip.
		if (isEquipped && (backpack.getPlayersUsing() > 0))
			addLines(tooltip, ChatFormatting.ITALIC, TOOLTIP + "used");

		// If the shift key is held down, display equip / unequip hints,
		// otherwise just display "Hold SHIFT for more info" message.
		if (!Screen.hasShiftDown()) {
			addLines(tooltip, ChatFormatting.GRAY, TOOLTIP + "moreInfo",
				ChatFormatting.GOLD + "SHIFT" + ChatFormatting.GRAY);
		} else {
			boolean equipAsCurio = ModConfig.equipAsCurio();
			// If the backpack can be opened while worn, show which key does it (if the key is bound).
			if (ModConfig.enableSelfInteraction() && (isEquipped || !equipAsCurio) && !KeyBindingHandler.OPEN_BACKPACK.isUnbound())
				addLines(tooltip, ChatFormatting.GRAY, TOOLTIP + "openHint",
					ChatFormatting.GOLD + KeyBindingHandler.OPEN_BACKPACK.getTranslatedKeyMessage().getString() + ChatFormatting.GRAY);
			// If the backpack is the player's currently equipped backpack, display unequip hint.
			if (isEquipped) addLines(tooltip, ChatFormatting.GRAY, TOOLTIP + "unequipHint");
			// If not equipped, display the equip hint. If not worn as a curio,
			// use extended tooltip, which also explains how to unequip the backpack.
			else addLines(tooltip, ChatFormatting.GRAY, TOOLTIP + "equipHint" + (!equipAsCurio ? ".extended" : ""));
		}

		// Only display the custom size if advanced tooltips are enabled.
		if (!flag.isAdvanced()) return;
		Tag customSize = ItemBackpack.getCustomSizeTag(stack);
		if (customSize != null)
			try { tooltip.add(Component.literal("Custom Size: " + BackpackSize.parse(customSize)).withStyle(ChatFormatting.DARK_GRAY)); }
			catch (Exception ex) {  } // Ignore NBT parse exceptions - they're already logged in createBackpackData.
	}

	/** Translates a key and adds each "\n" separated line to the tooltip. */
	private static void addLines(List<Component> tooltip, ChatFormatting style, String key, Object... args) {
		for (String line : I18n.get(key, args).split("\\\\n|\n"))
			tooltip.add(Component.literal(line).withStyle(style));
	}

	private static long _lastHelpMessage = 0;

	/** Shows (at most every 10 seconds) why the player can't equip the backpack they're breaking. */
	public static void showCantEquipMessage(Player player) {
		if (System.currentTimeMillis() < _lastHelpMessage + 10 * 1000) return;
		boolean hasBackpack = (BackpackHelper.getBackpack(player) != null);
		player.displayClientMessage(Component.translatable("chat." + WearableBackpacks.MOD_ID + ".cantEquip"
			+ (!hasBackpack ? ".curio" : "")), false);
		_lastHelpMessage = System.currentTimeMillis();
	}

}
