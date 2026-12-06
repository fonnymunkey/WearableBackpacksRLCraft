package net.mcft.copy.backpacks.compat;

import net.mcft.copy.backpacks.WearableBackpacks;

import java.util.Optional;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

/** Every Curios call the mod makes goes through here.
 *  <p>
 *  1.20.1 port: worn backpacks go in the first Curios "back" slot. (1.12.2 used
 *  the Baubles body slot; a separate back slot means
 *  a backpack no longer competes with body items.) Players get that slot from this mod's
 *  data/wearablebackpacks/curios/entities/backpack.json, and the backpack is
 *  allowed in it through the curios:back item tag. */
public final class CuriosCompat {

	private CuriosCompat() {  }

	/** The Curios slot type backpacks are worn in. */
	public static final String SLOT = "back";

	/** Returns the player's back slot stacks, if the player has that slot. */
	private static Optional<IDynamicStackHandler> getSlotStacks(Player player) {
		return CuriosApi.getCuriosInventory(player).resolve()
			.flatMap(handler -> handler.getStacksHandler(SLOT))
			.map(ICurioStacksHandler::getStacks)
			.filter(stacks -> stacks.getSlots() > 0);
	}

	/** Returns if the player has a back slot. */
	public static boolean hasBackpackSlot(Player player) {
		return getSlotStacks(player).isPresent();
	}

	/** Returns the item in the player's back slot (EMPTY if none or no slot). */
	public static ItemStack getBackpackSlotStack(Player player) {
		return getSlotStacks(player).map(stacks -> stacks.getStackInSlot(0)).orElse(ItemStack.EMPTY);
	}

	/** Returns if the player has a back slot and nothing is in it. */
	public static boolean isBackpackSlotEmpty(Player player) {
		return getSlotStacks(player).map(stacks -> stacks.getStackInSlot(0).isEmpty()).orElse(false);
	}

	/** Puts a stack in the player's back slot. Returns false if the player has no back slot, or if
	 *  Curios doesn't allow the stack in it (then the caller wears it in the hidden slot instead).
	 *  Curios notices the change on its next tick and syncs it to everyone. */
	public static boolean setBackpackSlotStack(Player player, ItemStack stack) {
		Optional<IDynamicStackHandler> stacks = getSlotStacks(player);
		if (stacks.isEmpty()) return false;
		// Writing into the slot skips Curios' own check, so an item its tags or rules don't allow there
		// (a modpack that takes the backpack out of #curios:back) would sit in the slot anyway. The next
		// time the player joins, Curios loads the slot, rejects the item and moves it out, and the
		// contents spill on the ground. So only use the slot if Curios itself says the backpack fits.
		if (!stack.isEmpty() && !isValidInSlot(player, stack)) {
			if (!warnedInvalid) {
				warnedInvalid = true;
				WearableBackpacks.LOG.warn("Curios doesn't allow {} in the \"{}\" slot (is it in the #curios:{} item tag?), "
					+ "so backpacks are worn in the mod's own hidden slot instead.", stack.getItem(), SLOT, SLOT);
			}
			return false;
		}
		stacks.get().setStackInSlot(0, stack);
		return true;
	}

	private static boolean warnedInvalid = false;

	/** Curios' own test for whether the stack may go in the player's first back slot (tags and slot rules). */
	private static boolean isValidInSlot(Player player, ItemStack stack) {
		return CuriosApi.isStackValid(new SlotContext(SLOT, player, 0, false, true), stack);
	}

	/** Returns false if the player turned off rendering for their back slot in the Curios screen. */
	public static boolean isBackpackSlotVisible(Player player) {
		return CuriosApi.getCuriosInventory(player).resolve()
			.flatMap(handler -> handler.getStacksHandler(SLOT))
			.map(handler -> handler.getRenders().isEmpty() || handler.getRenders().get(0))
			.orElse(true);
	}

	/** Returns if the player currently has a Curios screen open. */
	public static boolean isCuriosMenuOpen(Player player) {
		return (player.containerMenu != null)
			&& player.containerMenu.getClass().getName().startsWith("top.theillusivec4.curios.");
	}
	
}
