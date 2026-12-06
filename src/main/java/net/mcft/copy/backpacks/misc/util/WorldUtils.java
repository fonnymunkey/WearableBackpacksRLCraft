package net.mcft.copy.backpacks.misc.util;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;

/** Helpers for dropping items into the world, matching how the 1.12.2 mod threw them. */
public final class WorldUtils {

	private WorldUtils() {  }

	/** Returns if the entity keeps its items on death (a player with keepInventory on). */
	public static boolean shouldKeepItem(Entity entity) {
		return (entity instanceof Player)
			&& entity.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY);
	}

	/** Spawns an ItemStack in the world. */
	public static ItemEntity spawnItem(Level level, double x, double y, double z, ItemStack stack) {
		if (stack.isEmpty()) return null;
		ItemEntity item = new ItemEntity(level, x, y, z, stack);
		level.addFreshEntity(item);
		return item;
	}

	/** Spawns an ItemStack in the world with random motion. */
	public static ItemEntity spawnItemWithMotion(Level level, double x, double y, double z, ItemStack stack) {
		ItemEntity item = spawnItem(level, x, y, z, stack);
		if (item == null) return null;
		RandomSource rnd = level.getRandom();
		item.setDeltaMovement(rnd.nextGaussian() * 0.05, rnd.nextGaussian() * 0.05 + 0.2, rnd.nextGaussian() * 0.05);
		return item;
	}

	/** Spawns an ItemStack dropping from a destroyed block. */
	public static ItemEntity dropStackFromBlock(Level level, BlockPos pos, ItemStack stack) {
		RandomSource rnd = level.getRandom();
		double x = pos.getX() + 0.1 + rnd.nextDouble() * 0.8;
		double y = pos.getY() + 0.1 + rnd.nextDouble() * 0.8;
		double z = pos.getZ() + 0.1 + rnd.nextDouble() * 0.8;
		return spawnItemWithMotion(level, x, y, z, stack);
	}

	/** Spawns multiple ItemStacks dropping from a destroyed block. */
	public static void dropStacksFromBlock(Level level, BlockPos pos, Iterable<ItemStack> stacks) {
		for (ItemStack stack : stacks) dropStackFromBlock(level, pos, stack);
	}

	/** Spawns an ItemStack as if it was dropped from an entity on death. */
	public static ItemEntity dropStackFromEntity(Entity entity, ItemStack stack, float speed) {
		if (stack.isEmpty()) return null;
		if (entity instanceof Player player) {
			// Same throw as items scattering from a dying player's inventory.
			ItemEntity item = player.drop(stack, true, false);
			if (item != null) item.setDeltaMovement(item.getDeltaMovement().multiply(speed / 4, 1, speed / 4));
			return item;
		}
		ItemEntity item = spawnItem(entity.level(), entity.getX(), entity.getEyeY() - 0.3, entity.getZ(), stack);
		if (item == null) return null;
		item.setPickUpDelay(40);
		RandomSource rnd = entity.level().getRandom();
		float strength = rnd.nextFloat() * 0.5F;
		float angle = rnd.nextFloat() * (float)Math.PI * 2.0F;
		item.setDeltaMovement(-Math.sin(angle) * strength, 0.2, Math.cos(angle) * strength);
		return item;
	}

	/** Spawns multiple ItemStacks as if they were dropped from an entity on death. */
	public static void dropStacksFromEntity(Entity entity, Iterable<ItemStack> stacks, float speed) {
		for (ItemStack stack : stacks) dropStackFromEntity(entity, stack, speed);
	}

}
