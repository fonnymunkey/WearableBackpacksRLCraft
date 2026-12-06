package net.mcft.copy.backpacks.container;

import java.util.function.Predicate;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.SlotItemHandler;

import net.mcft.copy.backpacks.BackpacksContent;
import net.mcft.copy.backpacks.api.IBackpack;
import net.mcft.copy.backpacks.misc.BackpackDataItems;
import net.mcft.copy.backpacks.misc.BackpackSize;

/** The backpack's inventory screen: the backpack's slots on top, the player's inventory below.
 *  The layout grows with the backpack's size (up to 17 x 6), like the 1.12.2 mod. */
public class ContainerBackpack extends AbstractContainerMenu {

	public final Player player;
	/** The opened backpack (server only; null on the client). */
	public final IBackpack backpack;

	public final BackpackSize size;
	public final ItemStackHandler items;

	/** Checks each tick whether the player can still use the backpack (server only). */
	private final Predicate<Player> _stillValid;
	/** The opened contents (server only; null on the client). */
	private final BackpackDataItems _data;

	/** Server side: opens the backpack's real inventory. */
	public ContainerBackpack(int windowId, Inventory inventory, IBackpack backpack, Predicate<Player> stillValid) {
		super(BackpacksContent.BACKPACK_MENU.get(), windowId);
		this.player   = inventory.player;
		this.backpack = backpack;
		BackpackDataItems data = (BackpackDataItems)backpack.getData();
		size  = data.getSize();
		items = data.getItems(player.level(), player);
		_data = data;
		_stillValid = stillValid;
		setupSlots(inventory);
		// Opens the lid for everyone watching.
		backpack.setPlayersUsing(backpack.getPlayersUsing() + 1);
	}

	/** Client side: an empty inventory of the right size; the server fills in the items. */
	public ContainerBackpack(int windowId, Inventory inventory, FriendlyByteBuf buffer) {
		super(BackpacksContent.BACKPACK_MENU.get(), windowId);
		this.player   = inventory.player;
		this.backpack = null;
		size  = new BackpackSize(buffer.readByte(), buffer.readByte());
		items = new ItemStackHandler(size.getColumns() * size.getRows());
		_data = null;
		_stillValid = p -> true;
		setupSlots(inventory);
	}

	/** Writes what the client needs to build the screen (the size). */
	public static void writeClientData(FriendlyByteBuf buffer, BackpackSize size) {
		buffer.writeByte(size.getColumns());
		buffer.writeByte(size.getRows());
	}

	/** The screen title: the backpack's custom name, or "Backpack". */
	public static Component getTitle(ItemStack stack) {
		return stack.hasCustomHoverName() ? stack.getHoverName()
			: Component.translatable("container.wearablebackpacks.backpack");
	}


	// Layout (in pixels), shared with GuiBackpack

	public int getBorderTop() { return 17; }
	public int getBorderSide() { return 7; }
	public int getBorderBottom() { return 7; }

	/** Returns the space between container and player inventory in pixels. */
	public int getBufferInventory() { return 13; }
	/** Returns the space between player inventory and hotbar in pixels. */
	public int getBufferHotbar() { return 4; }

	public int getMaxColumns() { return BackpackSize.MAX.getColumns(); }
	public int getMaxRows() { return BackpackSize.MAX.getRows(); }

	public int getWidth() { return Math.max(size.getColumns(), 9) * 18 + getBorderSide() * 2; }
	public int getHeight() { return getBorderTop() + (size.getRows() * 18) +
	                                getBufferInventory() + (4 * 18) +
	                                getBufferHotbar() + getBorderBottom(); }

	public int getContainerInvWidth() { return size.getColumns() * 18; }
	public int getContainerInvHeight() { return size.getRows() * 18; }
	public int getContainerInvXOffset() { return getBorderSide() +
		Math.max(0, (getPlayerInvWidth() - getContainerInvWidth()) / 2); }

	public int getPlayerInvWidth() { return 9 * 18; }
	public int getPlayerInvHeight() { return 4 * 18 + getBufferHotbar(); }
	public int getPlayerInvXOffset() { return getBorderSide() +
		Math.max(0, (getContainerInvWidth() - getPlayerInvWidth()) / 2); }


	protected void setupSlots(Inventory inventory) {
		// Backpack slots
		int xOffset = 1 + getContainerInvXOffset();
		int yOffset = 1 + getBorderTop();
		for (int y = 0; y < size.getRows(); y++, yOffset += 18)
			for (int x = 0; x < size.getColumns(); x++)
				addSlot(new BackpackSlot(items, x + y * size.getColumns(), xOffset + x * 18, yOffset));

		// Player inventory
		xOffset = 1 + getPlayerInvXOffset();
		yOffset = 1 + getBorderTop() + getContainerInvHeight() + getBufferInventory();
		for (int y = 0; y < 3; y++, yOffset += 18)
			for (int x = 0; x < 9; x++)
				addSlot(new Slot(inventory, x + y * 9 + 9, xOffset + x * 18, yOffset));

		// Hotbar
		yOffset += getBufferHotbar();
		for (int x = 0; x < 9; x++)
			addSlot(new Slot(inventory, x, xOffset + x * 18, yOffset));
	}

	/** A backpack slot that also reports changes made to its stack in place. Vanilla clicks often
	 *  grow or shrink the slot's stack directly and then call setChanged(), which SlotItemHandler
	 *  doesn't pass on to the handler, so a placed backpack wouldn't know it has to be saved. */
	private class BackpackSlot extends SlotItemHandler {
		BackpackSlot(ItemStackHandler handler, int index, int x, int y) { super(handler, index, x, y); }
		@Override
		public void setChanged() {
			super.setChanged();
			if (_data != null) _data.markChanged();
		}
	}

	// Menu overrides

	@Override
	public boolean stillValid(Player player) { return _stillValid.test(player); }

	@Override
	public void removed(Player player) {
		super.removed(player);
		// Closes the lid again once the last player stops using it.
		if (backpack != null) backpack.setPlayersUsing(backpack.getPlayersUsing() - 1);
	}

	/** Shift clicking moves items between the backpack and the player's inventory. */
	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		Slot slot = slots.get(index);
		ItemStack stack = slot.getItem();
		if (stack.isEmpty()) return ItemStack.EMPTY;
		ItemStack result = stack.copy();

		if (index < items.getSlots()) {
			if (!moveItemStackTo(stack, items.getSlots(), slots.size(), true))
				return ItemStack.EMPTY;
		} else if (!moveItemStackTo(stack, 0, items.getSlots(), false))
			return ItemStack.EMPTY;

		if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
		else slot.setChanged();

		return result;
	}

}
