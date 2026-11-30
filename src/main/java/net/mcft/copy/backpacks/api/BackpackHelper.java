package net.mcft.copy.backpacks.api;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import net.mcft.copy.backpacks.BackpacksContent;
import net.mcft.copy.backpacks.block.BlockBackpack;
import net.mcft.copy.backpacks.compat.CuriosCompat;
import net.mcft.copy.backpacks.config.ModConfig;

/** Helper methods for getting, equipping, placing and opening backpacks. */
public final class BackpackHelper {

	private BackpackHelper() {  }

	/** The maximum distance from which an equipped backpack can be opened. */
	public static double INTERACT_MAX_DISTANCE = 1.8;
	/** The maximum angle from which an equipped backpack can be opened. */
	public static double INTERACT_MAX_ANGLE = 110;

	public static Logger LOG = LogManager.getLogger("wearablebackpacks:api");


	/** Returns the entity's backpack capability, or null if the
	 *  entity either can't or currently doesn't have one equipped. */
	public static IBackpack getBackpack(Entity entity) {
		IBackpack backpack = getBackpackCapability(entity);
		return ((backpack != null) && !backpack.getStack().isEmpty()) ? backpack : null;
	}

	/** Returns the entity's backpack capability whether or not a backpack is equipped,
	 *  or null if the entity can't wear backpacks at all. */
	public static IBackpack getBackpackCapability(Entity entity) {
		if (entity == null) return null;
		return entity.getCapability(IBackpack.CAPABILITY).orElse(null);
	}

	/** Returns the placed backpack (the block entity), or null if it isn't one. */
	public static IBackpack getBackpack(BlockEntity entity)
		{ return (entity instanceof IBackpack backpack) ? backpack : null; }

	/** Returns the backpack type of an item stack, or null if it isn't a backpack. */
	public static IBackpackType getBackpackType(ItemStack stack)
		{ return !stack.isEmpty() ? getBackpackType(stack.getItem()) : null; }
	/** Returns the backpack type of an item, or null if it doesn't implement IBackpackType. */
	public static IBackpackType getBackpackType(Item item)
		{ return (item instanceof IBackpackType type) ? type : null; }

	/** Returns if the entity can equip a backpack right now.
	 *  Requires the entity to be able to wear backpacks, not currently have a backpack equipped, and
	 *  if "Equip Backpack as Curio" is on and the entity is a player, an empty Curios back slot. */
	public static boolean canEquipBackpack(LivingEntity entity) {
		return (getBackpackCapability(entity) != null) // Has backpack capability
			&& (getBackpack(entity) == null)           // Does not have a backpack
			// If equipping as curio and a player, the back slot must exist and be empty.
			&& !(ModConfig.equipAsCurio() && (entity instanceof Player player) && !CuriosCompat.isBackpackSlotEmpty(player));
	}

	/** Sets the entity's equipped backpack and data. */
	public static void setEquippedBackpack(LivingEntity entity, ItemStack stack,
	                                       IBackpackData backpackData) {
		IBackpackType backpackType = getBackpackType(stack);
		if (!stack.isEmpty() && (backpackType == null))
			throw new IllegalArgumentException("Backpack item isn't an IBackpackType.");

		IBackpack backpack = getBackpackCapability(entity);
		backpack.setStack(stack);
		backpack.setData(backpackData);
	}

	/** Checks if a player can open an entity's equipped backpack.
	 *  Returns if the player stands close enough to and behind the carrier.
	 *  Always returns true if player and carrier are the same entity. */
	public static boolean canInteractWithEquippedBackpack(Player player, LivingEntity carrier) {
		IBackpack backpack = getBackpack(carrier);
		if ((backpack == null) || !player.isAlive() || !carrier.isAlive()) return false;
		if (player == carrier) return true;
		// Different dimensions: positions can't be compared (a player who went through a portal
		// would otherwise keep using a mob's backpack from the other dimension).
		if (player.level() != carrier.level()) return false;

		double distance = player.distanceTo(carrier);
		// Calculate angle between player and carrier.
		double angle = Math.toDegrees(Math.atan2(carrier.getZ() - player.getZ(), carrier.getX() - player.getX()));
		// Calculate difference between angle and the direction the carrier's body is facing.
		angle = ((angle - carrier.yBodyRot - 90) % 360 + 540) % 360 - 180;
		return ((distance <= INTERACT_MAX_DISTANCE) && (Math.abs(angle) < INTERACT_MAX_ANGLE / 2));
	}

	/** Equips a backpack from a block entity, returns if successful. */
	public static boolean equipBackpack(LivingEntity entity, BlockEntity blockEntity) {
		if ((blockEntity == null) || !canEquipBackpack(entity)) return false;
		IBackpack backpack = getBackpack(blockEntity);
		if (backpack == null) return false;
		ItemStack stack = backpack.getStack();
		IBackpackType type = getBackpackType(stack);
		if (type == null) return false;
		type.onEquip(entity, blockEntity, backpack);
		if (!entity.level().isClientSide) {
			BackpackHelper.setEquippedBackpack(entity, stack, backpack.getData());
			backpack.setStack(ItemStack.EMPTY);
			backpack.setData(null);
			blockEntity.setChanged();
		}
		return true;
	}

	/** Attempts to place down a backpack, unequipping it
	 *  if the specified entity is currently wearing it.
	 *
	 *  @param ignoreEntities If true, only checks that the block can be replaced
	 *                        (used when placing on death); otherwise entities in
	 *                        the way stop the placement, like with normal blocks. */
	public static boolean placeBackpack(Level level, BlockPos pos, ItemStack stack,
	                                    LivingEntity entity, boolean ignoreEntities) {

		Player player = ((entity instanceof Player p) ? p : null);
		if ((player != null) && !player.mayUseItemAt(pos, Direction.UP, stack)) return false;

		Block block = BackpacksContent.BACKPACK_BLOCK.get();
		BlockState state = block.defaultBlockState()
			.setValue(BlockBackpack.FACING, (entity != null) ? entity.getDirection() : Direction.NORTH)
			// Placed into a water source (only happens on death): keep the water as a waterlogged backpack.
			.setValue(BlockBackpack.WATERLOGGED, level.getFluidState(pos).getType() == Fluids.WATER);
		if (!level.getBlockState(pos).canBeReplaced()) return false;
		if (!ignoreEntities && !level.isUnobstructed(state, pos, CollisionContext.empty())) return false;

		if (level.isClientSide) return true;

		// Actually go ahead and try to set the block in the world.
		if (!level.setBlock(pos, state, Block.UPDATE_ALL) ||
		    (level.getBlockState(pos).getBlock() != block)) return false;
		block.setPlacedBy(level, pos, state, entity, stack);

		SoundType sound = state.getSoundType(level, pos, entity);
		level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS,
			(sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);

		// This is used to transfer the BlockEntityTag from Ctrl+pick-blocking to the world.
		boolean alreadyConfigured = BlockItem.updateCustomBlockEntityTag(level, player, pos, stack);

		BlockEntity blockEntity = level.getBlockEntity(pos);
		IBackpack placedBackpack = getBackpack(blockEntity);
		if (placedBackpack == null) return true;

		IBackpack carrierBackpack = getBackpack(entity);
		boolean isEquipped = ((carrierBackpack != null) && (carrierBackpack.getStack() == stack));

		ItemStack stackOrig = stack;
		// Create a copy of the stack with its count set to 1 and transfer it.
		stack = stack.copyWithCount(1);
		if (stack.hasTag() && stack.getTag().contains("BlockEntityTag"))
			stack.getTag().remove("BlockEntityTag");
		placedBackpack.setStack(stack);

		// If the carrier had the backpack equipped, transfer data and unequip. This comes first even
		// when the stack carries a BlockEntityTag: a worn backpack's contents live on the wearer, so
		// skipping this would leave them stranded there with the back slot emptied below.
		if (isEquipped) {
			IBackpackType type = carrierBackpack.getBackpackType();
			IBackpackData data = carrierBackpack.getData();
			if (data == null) {
				LOG.error("Backpack data was null when placing down equipped backpack");
				data = type.createBackpackData(stack);
			}
			placedBackpack.setData(data);
			BackpackHelper.setEquippedBackpack(entity, ItemStack.EMPTY, null);
			type.onUnequip(entity, blockEntity, placedBackpack);
		// A BlockEntityTag (Ctrl+pick-block) already filled in the contents. Otherwise, or if the tag
		// had no contents in it (hand-edited), create fresh ones: without them it can't be opened.
		} else if (!alreadyConfigured || (placedBackpack.getData() == null))
			placedBackpack.setData(placedBackpack.getBackpackType().createBackpackData(stack));

		// Save and send the new stack (it decides the color) to clients.
		blockEntity.setChanged();
		level.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL);

		stackOrig.shrink(1);
		return true;
	}

	/** Updates the lid ticks for some backpack properties.
	 *  Plays a sound when the backpack is being opened or closed. */
	@OnlyIn(Dist.CLIENT)
	public static void updateLidTicks(IBackpack properties, double x, double y, double z) {
		Level level = Minecraft.getInstance().level;
		if (level == null) return;
		boolean usedByPlayer = (properties.getPlayersUsing() > 0);
		int prevLidTicks = properties.getLidTicks();
		IBackpackType backpackType = getBackpackType(properties.getStack());
		int maxLidTicks = ((backpackType != null) ? backpackType.getLidMaxTicks() : 0);

		int lidTicks = Math.max(-1, Math.min(maxLidTicks, prevLidTicks + (usedByPlayer ? +1 : -1)));
		properties.setLidTicks(lidTicks);

		// Play sound when backpack is being opened.
		if ((lidTicks > 0) && (prevLidTicks <= 0))
			level.playLocalSound(x, y, z, SoundEvents.SNOW_BREAK, SoundSource.PLAYERS, 1.0F, 0.6F, false);
		// Play sound when backpack is being closed.
		if ((lidTicks < (maxLidTicks / 5)) && (prevLidTicks >= (maxLidTicks / 5)))
			level.playLocalSound(x, y, z, SoundEvents.SNOW_BREAK, SoundSource.PLAYERS, 0.8F, 0.4F, false);
	}

}
