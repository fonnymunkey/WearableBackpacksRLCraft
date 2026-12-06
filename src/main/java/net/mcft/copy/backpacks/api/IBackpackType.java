package net.mcft.copy.backpacks.api;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Signalizes that an {@link net.minecraft.world.item.Item Item} can be equipped as a backpack. */
public interface IBackpackType {

	/** Called when an entity spawns with this backpack naturally. */
	void onSpawnedWith(LivingEntity entity, IBackpack capability, String lootTable);

	/** Called before the backpack is equipped by an entity.
	 *  <p>
	 *  Note that on the client side, there's no certainty whether
	 *  the backpack is actually going to be equipped successfully. */
	void onEquip(LivingEntity entity, BlockEntity blockEntity, IBackpack backpack);

	/** Called after the backpack is unequipped by an entity.
	 *  <p>
	 *  Also called when the entity dies and the backpack is placed down as a block automatically,
	 *  which can be tested using {@link LivingEntity#isAlive() entity.isAlive()}.
	 *  This behavior is controlled by the "Drop as Block on Death" config setting. */
	void onUnequip(LivingEntity entity, BlockEntity blockEntity, IBackpack backpack);

	/** Called when a player interacts with a placed-down backpack. */
	void onPlacedInteract(Player player, BlockEntity blockEntity, IBackpack backpack);

	/** Called when a player interacts with an equipped backpack.
	 *  <p>
	 *  Also called when a player opens their own backpack while it's equipped,
	 *  which is enabled with the "Enable Self Interaction" config setting. */
	void onEquippedInteract(Player player, LivingEntity target, IBackpack backpack);

	/** Called every game tick when the backpack is equipped, regardless of where. */
	void onEquippedTick(LivingEntity entity, IBackpack backpack);

	/** Called before the entity wearing this backpack dies and drops the backpack item.
	 *  <p>
	 *  If either the "Drop as Block on Death" config setting or "keepInventory"
	 *  gamerule are enabled, this method won't be called. */
	void onDeath(LivingEntity entity, IBackpack backpack);

	/** Called when the backpack breaks while being equipped. */
	void onEquippedBroken(LivingEntity entity, IBackpack backpack);

	/** Called when the backpack is removed from its slot by means it's not supposed to. */
	void onFaultyRemoval(LivingEntity entity, IBackpack backpack);

	/** Called when this backpack is broken when placed down. */
	void onBlockBreak(BlockEntity blockEntity, IBackpack backpack);

	/** Creates and returns a new backpack data object for this backpack. */
	IBackpackData createBackpackData(ItemStack stack);


	/** Returns the number of ticks the backpack's lid takes to fully open. */
	default int getLidMaxTicks() { return 5; }

	/** Returns the lid angle, from current ticks the backpack is open.
	 *  Used for rendering the backpack model with an animated lid. */
	default float getLidAngle(int lidTicks, int prevLidTicks, float partialTicks) {
		float progress = lidTicks + (lidTicks - prevLidTicks) * partialTicks;
		progress = Math.max(0, Math.min(getLidMaxTicks(), progress)) / getLidMaxTicks();
		return (1.0F - (float)Math.pow(1.0F - progress, 2)) * 45;
	}

}
