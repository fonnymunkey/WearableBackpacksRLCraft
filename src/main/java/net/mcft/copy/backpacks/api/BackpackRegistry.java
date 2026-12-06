package net.mcft.copy.backpacks.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.ForgeRegistries;

/** Keeps track of which entities can wear backpacks, how the backpack is drawn
 *  on them, and which backpacks they may randomly spawn with.
 *  <p>
 *  1.20.1 port: entries are keyed by entity type ID and filled from the common
 *  config (see EntityListConfig), which replaces the 1.12.2 mod's two .cfg list files. */
public final class BackpackRegistry {

	private BackpackRegistry() {  }

	// Entity type ID -> entry. Linked so the config's order is kept.
	// Copy-on-write: readers (the server thread) use whatever map is published here without locking,
	// and every change publishes a new, never-again-modified map with never-modified entry lists.
	// So a reader can't see a half-filled registry or a list that's being added to (the config
	// reload runs on Forge's file-watcher thread).
	private static volatile Map<String, BackpackEntityEntry> _entities = Collections.emptyMap();
	/** While reload() runs: the map being built, which the register methods write to instead. */
	private static Map<String, BackpackEntityEntry> _building = null;

	/** Removes every registered entity. */
	public static synchronized void clear() {
		if (_building != null) _building.clear();
		else _entities = Collections.emptyMap();
	}

	/** Replaces all registrations at once: runs `registrations` (calls to registerEntity and
	 *  registerBackpack) against an empty registry built on the side, then publishes the result.
	 *  Readers keep seeing the old registry until it's complete. */
	public static synchronized void reload(Runnable registrations) {
		_building = new LinkedHashMap<>();
		try {
			registrations.run();
			_entities = Collections.unmodifiableMap(_building);
		} finally {
			_building = null;
		}
	}

	/** Applies a change to a copy of the current map and publishes it (or to the map being built). */
	private static void modify(java.util.function.Consumer<Map<String, BackpackEntityEntry>> change) {
		if (_building != null) { change.accept(_building); return; }
		Map<String, BackpackEntityEntry> copy = new LinkedHashMap<>(_entities);
		change.accept(copy);
		_entities = Collections.unmodifiableMap(copy);
	}

	/** Registers an entity as possible backpack carrier, meaning
	 *  it'll get constructed with an IBackpack capability. */
	public static synchronized void registerEntity(String entityID, RenderOptions renderOptions) {
		if (entityID == null) throw new NullPointerException("entityID must not be null");
		Map<String, BackpackEntityEntry> current = (_building != null) ? _building : _entities;
		if (current.containsKey(entityID))
			throw new IllegalArgumentException("entityID '" + entityID + "' has already been registered");
		modify(map -> map.put(entityID, new BackpackEntityEntry(entityID, renderOptions, List.of())));
	}

	/** Registers a backpack to randomly spawn on the specified entity.
	 *  Must be called after registerEntity.
	 *
	 * @param entityID   The entity to register to spawn with this backpack.
	 * @param entryID    String uniquely identifying this entry for this entity.
	 *                   For example "wearablebackpacks:default".
	 * @param backpack   Backpack item ID to spawn on the entity.
	 *                   For example "wearablebackpacks:backpack".
	 * @param chance     Chance in 1 out of X. For example 100 = 1% and 1000 = 0.1%.
	 * @param lootTable  Loot table for the backpack when spawned on this mob (if any).
	 * @param colorRange A range of colors to spawn the backpack with, or null if default. */
	public static synchronized void registerBackpack(String entityID,
	                                                 String entryID, String backpack, int chance,
	                                                 String lootTable, ColorRange colorRange) {
		if (entityID == null) throw new NullPointerException("entityID must not be null");
		if (entryID == null) throw new NullPointerException("entryID must not be null");
		BackpackEntityEntry entityEntry = ((_building != null) ? _building : _entities).get(entityID);
		if (entityEntry == null)
			throw new IllegalStateException("entityID '" + entityID + "' has not been registered yet");
		// The 1.12.2 lists allow several entries of the same kind for one mob,
		// so make the ID unique instead of refusing the second one.
		String id = entryID;
		int suffix = 1;
		while (true) {
			final String candidate = id;
			if (entityEntry._backpackEntries.stream().noneMatch(e -> e.id.equals(candidate))) break;
			id = entryID + "_" + (++suffix);
		}
		// Entry lists are never changed once published: replace the entity's entry with a new one.
		List<BackpackEntry> entries = new ArrayList<>(entityEntry._backpackEntries);
		entries.add(new BackpackEntry(id, backpack, chance, lootTable, colorRange));
		BackpackEntityEntry updated = new BackpackEntityEntry(entityID, entityEntry.renderOptions, List.copyOf(entries));
		modify(map -> map.put(entityID, updated));
	}

	/** Returns if the specified entity should be able to wear backpacks.
	 *  This affects whether the entity will be constructed with an IBackpack capability. */
	public static boolean canEntityWearBackpacks(Entity entity) {
		return (entity instanceof LivingEntity) && (getEntityEntry(entity) != null);
	}

	/** Returns the entry for this entity, the player entry for players, or null. */
	public static BackpackEntityEntry getEntityEntry(Entity entity) {
		if (entity instanceof Player) return BackpackEntityEntry.PLAYER;
		if (entity == null) return null;
		ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
		return (id != null) ? getEntityEntry(id.toString()) : null;
	}

	public static BackpackEntityEntry getEntityEntry(String entityID)
		{ return _entities.get(entityID); }

	public static List<BackpackEntityEntry> getEntityEntries()
		{ return List.copyOf(_entities.values()); }

	/** Returns the random spawn entries for this entity (empty if none). */
	public static List<BackpackEntry> getBackpackEntries(Entity entity) {
		BackpackEntityEntry entityEntry = getEntityEntry(entity);
		return (entityEntry != null) ? entityEntry.getEntries() : Collections.emptyList();
	}


	public static final class BackpackEntityEntry {

		public static final BackpackEntityEntry PLAYER = new BackpackEntityEntry(
			"<player>", RenderOptions.DEFAULT, Collections.emptyList());

		public final String entityID;
		public final RenderOptions renderOptions;

		private final List<BackpackEntry> _backpackEntries;

		public BackpackEntityEntry(String entityID, RenderOptions renderOptions, List<BackpackEntry> entries) {
			if (entityID == null) throw new NullPointerException("entityID must not be null");
			if (renderOptions == null) throw new NullPointerException("renderOptions must not be null");
			if (entries == null) throw new NullPointerException("entries must not be null");
			this.entityID      = entityID;
			this.renderOptions = renderOptions;
			_backpackEntries   = entries;
		}

		public List<BackpackEntry> getEntries()
			{ return Collections.unmodifiableList(_backpackEntries); }

		@Override
		public boolean equals(Object obj) {
			if (!(obj instanceof BackpackEntityEntry other)) return false;
			return Objects.equals(other.entityID, entityID)
				&& other.renderOptions.equals(renderOptions)
				&& other._backpackEntries.equals(_backpackEntries);
		}

		@Override
		public int hashCode() { return Objects.hash(entityID, renderOptions, _backpackEntries); }

	}

	/** How a backpack sits on an entity's back. Values are in model pixels (1/16 block). */
	public static final class RenderOptions {

		public static final RenderOptions DEFAULT = new RenderOptions(0, 2.5, 0.0, 0.8);

		public final double y, z;
		public final double rotate, scale;

		public RenderOptions(double y, double z, double rotate, double scale)
			{ this.y = y; this.z = z; this.rotate = rotate; this.scale = scale; }

		@Override
		public boolean equals(Object obj) {
			if (!(obj instanceof RenderOptions other)) return false;
			return (other.y == y) && (other.z == z) &&
			       (other.rotate == rotate) && (other.scale == scale);
		}

		@Override
		public int hashCode() { return Objects.hash(y, z, rotate, scale); }

	}

	public static final class BackpackEntry {

		public final String id;
		public final String backpack;
		public final int chance;
		public final String lootTable;
		public final ColorRange colorRange;

		public BackpackEntry(String id, String backpack, int chance,
		                     String lootTable, ColorRange colorRange) {
			if (backpack == null) throw new NullPointerException("backpack must not be null");
			if (chance < 0) throw new IllegalArgumentException("chance must not be negative");
			this.id         = id;
			this.backpack   = backpack;
			this.chance     = chance;
			this.lootTable  = lootTable;
			this.colorRange = colorRange;
		}

		/** Returns the backpack item this entry spawns, or null if it's missing or not a backpack. */
		public Item getBackpackItem() {
			Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(backpack));
			return (item instanceof IBackpackType) ? item : null;
		}

		@Override
		public boolean equals(Object obj) {
			if (!(obj instanceof BackpackEntry other)) return false;
			return Objects.equals(other.id, id)
				&& Objects.equals(other.backpack, backpack)
				&& (other.chance == chance)
				&& Objects.equals(other.lootTable, lootTable)
				&& Objects.equals(other.colorRange, colorRange);
		}

		@Override
		public int hashCode() { return Objects.hash(id, backpack, chance, lootTable, colorRange); }

	}

	/** A range of RGB colors a spawned backpack can be dyed with. */
	public static final class ColorRange {

		public static final ColorRange DEFAULT = new ColorRange(0x202020, 0xD0D0D0);
		private static final Random rnd = new Random();

		public final int min, max;

		public ColorRange(int min, int max)
			{ this.min = min; this.max = max; }

		public boolean isValid() {
			return ((min >> 16 & 0xFF) <= (max >> 16 & 0xFF))
				&& ((min >> 8 & 0xFF) <= (max >> 8 & 0xFF))
				&& ((min & 0xFF) <= (max & 0xFF));
		}

		/** Picks a random color with each channel between min and max. */
		public int getRandom() {
			int r = channel(min >> 16 & 0xFF, max >> 16 & 0xFF);
			int g = channel(min >> 8 & 0xFF, max >> 8 & 0xFF);
			int b = channel(min & 0xFF, max & 0xFF);
			return r << 16 | g << 8 | b;
		}
		private static int channel(int min, int max)
			{ return (max - min + 1 > 0) ? min + rnd.nextInt(max - min + 1) : min; }

		@Override
		public boolean equals(Object obj) {
			if (!(obj instanceof ColorRange other)) return false;
			return (other.min == min) && (other.max == max);
		}

		@Override
		public int hashCode() { return Objects.hash(min, max); }

	}

}
