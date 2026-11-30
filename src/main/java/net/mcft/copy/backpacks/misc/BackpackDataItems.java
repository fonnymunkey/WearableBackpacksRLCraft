package net.mcft.copy.backpacks.misc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.ItemStackHandler;

import net.mcft.copy.backpacks.WearableBackpacks;
import net.mcft.copy.backpacks.api.IBackpackData;

/** The contents of a regular backpack: its size, items, and (until it's
 *  first opened) the loot table it gets filled from. */
public class BackpackDataItems implements IBackpackData {

	public static final String TAG_SIZE  = "size";
	public static final String TAG_ITEMS = "items";
	public static final String TAG_LOOT_TABLE      = "LootTable";
	public static final String TAG_LOOT_TABLE_SEED = "LootTableSeed";

	private BackpackSize _size;
	private ItemStackHandler _items = null;
	private String _lootTable = null;
	private long _lootTableSeed = 0;
	/** Told about every change to the contents (a placed backpack marks its chunk to be saved). */
	private Runnable _changeListener = null;

	public BackpackDataItems(int columns, int rows) { this(new BackpackSize(columns, rows)); }
	public BackpackDataItems(BackpackSize size) { _size = size; }

	/** Returns the size (in columns and rows) of this backpack. */
	public BackpackSize getSize() { return _size; }

	/** Sets what to call when the contents change (null for nothing). A placed backpack's block
	 *  entity uses this to mark itself changed, so the chunk is saved with the new contents.
	 *  Worn backpacks don't need it: player and mob data is saved every time anyway. */
	public void setChangeListener(Runnable listener) { _changeListener = listener; }

	/** Reports a change to the contents (also used by the backpack screen's slots, see ContainerBackpack). */
	public void markChanged() { if (_changeListener != null) _changeListener.run(); }

	/** A handler of the given size that reports every change through markChanged().
	 *  ItemStackHandler calls onContentsChanged from setStackInSlot, insertItem and extractItem. */
	private ItemStackHandler createHandler(int slots) {
		return new ItemStackHandler(slots) {
			@Override
			protected void onContentsChanged(int slot) { markChanged(); }
		};
	}

	/** Returns the contained items of this backpack, generating it if necessary. */
	public ItemStackHandler getItems() { return getItems(null, null, null); }
	/** Returns the contained items of this backpack as accessed by
	 *  the specified level and player, generating it if necessary. */
	public ItemStackHandler getItems(Level level, Player player) { return getItems(level, player, null); }
	/** Same, with the position loot is rolled at if it's generated now. If origin is null,
	 *  the player's position is used (and (0,0,0) if there's no player either). */
	public ItemStackHandler getItems(Level level, Player player, Vec3 origin) {
		if (_items == null) {
			_items = createHandler(_size.getColumns() * _size.getRows());
			// Fill a mob's backpack from its loot table the first time it's looked into.
			if ((_lootTable != null) && (level instanceof ServerLevel serverLevel)) {
				generateLoot(_items, _lootTable, _lootTableSeed, serverLevel, player, origin);
				_lootTable = null;
			}
		}
		return _items;
	}

	/** Returns copies of the items as a list (empty slots included). They're copies, so changing them changes nothing. */
	public List<ItemStack> getItemList(Level level, Player player) {
		ItemStackHandler items = getItems(level, player);
		List<ItemStack> list = new ArrayList<>(items.getSlots());
		for (int i = 0; i < items.getSlots(); i++) list.add(items.getStackInSlot(i).copy());
		return list;
	}

	/** Takes every item out of the backpack (for dropping them) and returns them, empty slots included.
	 *  The slots are emptied, so a screen that's still open on this backpack can't reach the dropped
	 *  stacks anymore: each stack now belongs to the caller only.
	 *  @param origin Where loot is rolled if it hasn't been generated yet (where the items drop). */
	public List<ItemStack> takeAllItems(Level level, Vec3 origin) {
		ItemStackHandler items = getItems(level, null, origin);
		List<ItemStack> list = new ArrayList<>(items.getSlots());
		for (int i = 0; i < items.getSlots(); i++) {
			list.add(items.getStackInSlot(i));
			items.setStackInSlot(i, ItemStack.EMPTY);
		}
		return list;
	}

	/** Sets the backpack's loot table and seed. */
	public void setLootTable(String lootTable, long lootTableSeed) {
		if (_items != null) throw new UnsupportedOperationException();
		_lootTable = lootTable;
		_lootTableSeed = lootTableSeed;
	}


	/** Fills 60-80% of the slots (at most) with loot, placed in random slots. */
	public static void generateLoot(ItemStackHandler items, String tableStr, long seed,
	                                ServerLevel level, Player player) {
		generateLoot(items, tableStr, seed, level, player, null);
	}

	/** Same, rolled at origin (null: the player's position, or (0,0,0) without a player).
	 *  Loot conditions that check the location (biome, height, structure...) look at this position,
	 *  so a backpack broken or dropped with no player around passes where it actually is. */
	public static void generateLoot(ItemStackHandler items, String tableStr, long seed,
	                                ServerLevel level, Player player, Vec3 origin) {
		Random rnd = new Random(seed);
		double maxFullness = (0.6 + rnd.nextDouble() * 0.2);
		int maxOccupiedSlots = (int)Math.ceil(items.getSlots() * maxFullness);

		if (origin == null) origin = (player != null) ? player.position() : Vec3.ZERO;
		// The ID comes from the config and is saved on every mob that spawned with it, so an invalid
		// one ("Bad Table!") must not throw on the server thread: the backpack just stays empty.
		ResourceLocation tableId = ResourceLocation.tryParse(tableStr);
		if (tableId == null) {
			WearableBackpacks.LOG.warn("Invalid backpack loot table '{}', leaving the backpack empty", tableStr);
			return;
		}
		LootTable table = level.getServer().getLootData().getLootTable(tableId);
		// Same parameters as opening a loot chest (the default table includes the dungeon chest table).
		LootParams params = new LootParams.Builder(level)
			.withParameter(LootContextParams.ORIGIN, origin)
			.withOptionalParameter(LootContextParams.THIS_ENTITY, player)
			.withLuck((player != null) ? player.getLuck() : 0)
			.create(LootContextParamSets.CHEST);
		List<ItemStack> loot = new ArrayList<>(table.getRandomItems(params, seed));
		Collections.shuffle(loot, rnd);

		List<Integer> randomizedSlots = new ArrayList<>(items.getSlots());
		for (int i = 0; i < items.getSlots(); i++) randomizedSlots.add(i);
		Collections.shuffle(randomizedSlots, rnd);
		for (int i = 0; (i < maxOccupiedSlots) && (i < loot.size()); i++)
			items.setStackInSlot(randomizedSlots.get(i), loot.get(i));
	}


	@Override
	public Tag serializeNBT() {
		CompoundTag compound = new CompoundTag();
		compound.put(TAG_SIZE, _size.serializeNBT());
		if (_items != null) compound.put(TAG_ITEMS, _items.serializeNBT());
		if (_lootTable != null) {
			compound.putString(TAG_LOOT_TABLE, _lootTable);
			compound.putLong(TAG_LOOT_TABLE_SEED, _lootTableSeed);
		}
		return compound;
	}

	@Override
	public void deserializeNBT(Tag nbt) {
		if (!(nbt instanceof CompoundTag compound)) return;
		if (compound.contains(TAG_SIZE)) {
			// A broken size tag (edited NBT) keeps the size this data was created with
			// (the item's custom size or the config's), instead of failing to load at all.
			BackpackSize size = BackpackSize.tryParse(compound.get(TAG_SIZE));
			if (size != null) _size = size;
			else WearableBackpacks.LOG.warn("Ignoring invalid backpack size tag {}, using {}", compound.get(TAG_SIZE), _size);
			_items = null;
			if (compound.contains(TAG_ITEMS)) {
				// The handler's own saved "Size" would decide how many slots it allocates, so an edited
				// one (2147483647, or negative) crashes. Drop it and load into a handler of our size:
				// ItemStackHandler then keeps that size and skips items whose slot doesn't fit.
				CompoundTag itemsTag = compound.getCompound(TAG_ITEMS).copy();
				itemsTag.remove("Size");
				_items = createHandler(_size.getColumns() * _size.getRows());
				_items.deserializeNBT(itemsTag);
			} else if (compound.contains(TAG_LOOT_TABLE)) {
				_lootTable     = compound.getString(TAG_LOOT_TABLE);
				_lootTableSeed = compound.getLong(TAG_LOOT_TABLE_SEED);
			}
		}
	}

}
