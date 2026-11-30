package net.mcft.copy.backpacks.config;

import net.minecraft.resources.ResourceLocation;
import java.util.Arrays;

import net.mcft.copy.backpacks.WearableBackpacks;
import net.mcft.copy.backpacks.api.BackpackRegistry;
import net.mcft.copy.backpacks.api.BackpackRegistry.ColorRange;
import net.mcft.copy.backpacks.api.BackpackRegistry.RenderOptions;

/** Reads the common config's two entity lists into the BackpackRegistry.
 *  Same line formats as the 1.12.2 mod's wearablebackpacksentities.cfg and
 *  wearablebackpacksentitybackpacks.cfg files, so those lines can be copied over
 *  (after updating entity IDs, e.g. zombie_pigman is now zombified_piglin). */
public final class EntityListConfig {

	private EntityListConfig() {  }

	private static final String BACKPACK = WearableBackpacks.MOD_ID + ":backpack";
	private static final String ID_DEFAULT = WearableBackpacks.MOD_ID + ":default";
	private static final String ID_COLORED = WearableBackpacks.MOD_ID + ":colored";

	/** Refills the registry from the config. Bad lines are logged and skipped.
	 *  Runs inside BackpackRegistry.reload, which builds the new lists on the side and swaps them in
	 *  at once: Forge calls this from its config-watcher thread while the server thread is reading. */
	public static synchronized void reload() {
		BackpackRegistry.reload(EntityListConfig::registerAll);
	}

	private static void registerAll() {

		// "entityId,y,z,rotation,scale"
		for (String line : ModConfig.ENTITIES.get()) {
			String[] parts = split(line);
			if (parts.length == 0) continue;
			try {
				BackpackRegistry.registerEntity(parts[0], new RenderOptions(
					Double.parseDouble(parts[1]), Double.parseDouble(parts[2]),
					Double.parseDouble(parts[3]), Double.parseDouble(parts[4])));
			} catch (Exception ex) {
				WearableBackpacks.LOG.error("Failed to parse entity list entry '{}': {}", line, ex.toString());
			}
		}

		// "entityId,colored,chance,lootTable"
		for (String line : ModConfig.ENTITY_BACKPACKS.get()) {
			String[] parts = split(line);
			if (parts.length == 0) continue;
			try {
				boolean colored = Boolean.parseBoolean(parts[1]);
				int chance = Integer.parseInt(parts[2]);
				String lootTable = parts[3];
				if (ResourceLocation.tryParse(lootTable) == null)
					throw new IllegalArgumentException("invalid loot table ID '" + lootTable + "'");
				BackpackRegistry.registerBackpack(parts[0], colored ? ID_COLORED : ID_DEFAULT, BACKPACK,
					chance, lootTable, colored ? ColorRange.DEFAULT : null);
			} catch (Exception ex) {
				WearableBackpacks.LOG.error("Failed to parse entity backpack list entry '{}': {}", line, ex.toString());
			}
		}
	}

	/** Splits a comma separated line and trims each part. Comments (//) and blank lines give an empty array. */
	private static String[] split(String line) {
		String trimmed = line.trim();
		if (trimmed.isEmpty() || trimmed.startsWith("//")) return new String[0];
		return Arrays.stream(trimmed.split(",")).map(String::trim).toArray(String[]::new);
	}

}
