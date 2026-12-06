package net.mcft.copy.backpacks.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkHooks;

import net.mcft.copy.backpacks.BackpacksContent;
import net.mcft.copy.backpacks.api.BackpackHelper;
import net.mcft.copy.backpacks.api.IBackpackData;
import net.mcft.copy.backpacks.api.IBackpackType;
import net.mcft.copy.backpacks.block.BlockBackpack;
import net.mcft.copy.backpacks.block.entity.TileEntityBackpack;
import net.mcft.copy.backpacks.config.ModConfig;
import net.mcft.copy.backpacks.misc.BackpackDataItems;
import net.mcft.copy.backpacks.misc.util.WorldUtils;

/** A backpack falling after its owner died in the air, like falling sand. It carries the backpack
 *  item and its contents, and turns into a placed backpack where it lands: on solid ground, or in
 *  the top block of water (waterlogged) or lava it falls into. Without ground below (the void),
 *  the "voidBehavior" config decides: BOTTOM lands it on the world's lowest layer, FALL lets it
 *  fall out of the world (the contents are lost), FLOAT never spawns one (see CommonEvents).
 *  <p>
 *  It can't be used while falling: it can't be clicked, hit, opened, pushed, burned or blown up,
 *  so its contents can only be reached once it has landed as a block. */
public class EntityFallingBackpack extends Entity {

	public static final String TAG_STACK = "stack";
	public static final String TAG_DATA  = "data";
	public static final String TAG_FACING = "facing";
	public static final String TAG_MAY_DESPAWN = "mayDespawn";
	public static final String TAG_TIME  = "time";

	/** After this long (1 minute) without landing (stuck somewhere odd), it lands where it is. */
	private static final int MAX_FALL_TICKS = 60 * 20;

	/** The backpack item, synced so clients can draw it in the right color. */
	private static final EntityDataAccessor<ItemStack> DATA_STACK =
		SynchedEntityData.defineId(EntityFallingBackpack.class, EntityDataSerializers.ITEM_STACK);

	/** The contents (server only). */
	private IBackpackData _data = null;
	private Direction _facing = Direction.NORTH;
	private boolean _mayDespawn = false;
	private int _time = 0;

	public EntityFallingBackpack(EntityType<? extends EntityFallingBackpack> type, Level level) {
		super(type, level);
	}

	/** A falling backpack at the bottom center of pos, holding the given backpack and contents. */
	public static EntityFallingBackpack create(Level level, BlockPos pos, ItemStack stack, IBackpackData data,
	                                           Direction facing, boolean mayDespawn) {
		EntityFallingBackpack entity = new EntityFallingBackpack(BackpacksContent.FALLING_BACKPACK.get(), level);
		entity.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, facing.toYRot(), 0);
		ItemStack copy = stack.copyWithCount(1);
		// A Ctrl+pick-block tag would overwrite the contents when it lands.
		if (copy.hasTag()) copy.getTag().remove("BlockEntityTag");
		entity.setStack(copy);
		entity._data = data;
		entity._facing = facing;
		entity._mayDespawn = mayDespawn;
		return entity;
	}

	public ItemStack getStack() { return entityData.get(DATA_STACK); }
	private void setStack(ItemStack stack) { entityData.set(DATA_STACK, stack); }
	public IBackpackData getData() { return _data; }
	public Direction getFacing() { return _facing; }

	@Override
	protected void defineSynchedData() { entityData.define(DATA_STACK, ItemStack.EMPTY); }


	// Falling and landing

	@Override
	public void tick() {
		super.tick();
		// Same falling physics as falling sand; clients run it too so the fall looks smooth.
		BlockPos before = blockPosition();
		if (!isNoGravity()) setDeltaMovement(getDeltaMovement().add(0, -0.04, 0));
		move(MoverType.SELF, getDeltaMovement());
		setDeltaMovement(getDeltaMovement().scale(0.98));
		if (level().isClientSide || isRemoved()) return;

		// Reached a fluid (it can move several blocks a tick, so check every block it passed):
		// stop in the first fluid block, the surface.
		BlockPos now = blockPosition();
		for (int y = before.getY(); y >= now.getY(); y--) {
			BlockPos pos = new BlockPos(now.getX(), y, now.getZ());
			if (!level().getFluidState(pos).isEmpty()) { land(pos); return; }
		}
		if (onGround()) { land(now); return; }
		// Below the world's lowest layer: BOTTOM (and FLOAT, if its ground vanished mid-fall) lands
		// it on that layer, FALL lets it keep falling until vanilla removes it below the world.
		if ((getY() < level().getMinBuildHeight()) && (ModConfig.voidBehavior() != ModConfig.VoidBehavior.FALL)) {
			land(new BlockPos(now.getX(), level().getMinBuildHeight(), now.getZ()));
			return;
		}
		if (++_time > MAX_FALL_TICKS) land(now);
	}

	/** Turns into a placed backpack at (or just above) pos, with its contents. If it can't be placed
	 *  there (no room, or another mod stops it), the contents and backpack drop as items instead,
	 *  so they're never lost. */
	private void land(BlockPos pos) {
		Level level = level();
		// It stopped inside something solid (the top of a slab, a fence...): sit on top of it.
		// (Landing on the very edge of a block, it stays next to that edge rather than dropping further.)
		if (!level.getBlockState(pos).canBeReplaced()) pos = pos.above();
		for (int i = 0; i < 4; i++, pos = pos.above()) {
			if (!level.getBlockState(pos).canBeReplaced()) continue;
			// No carrier entity: the backpack gets fresh contents first, replaced by ours below.
			if (!BackpackHelper.placeBackpack(level, pos, getStack().copy(), null, true)) continue;
			BlockState state = level.getBlockState(pos);
			if (state.hasProperty(BlockBackpack.FACING))
				level.setBlock(pos, state.setValue(BlockBackpack.FACING, _facing), Block.UPDATE_CLIENTS);
			if (level.getBlockEntity(pos) instanceof TileEntityBackpack placed) {
				if (_data != null) placed.setData(_data);
				placed.setPlacedOnDeath(_mayDespawn);
				placed.syncToClients();
			}
			_data = null;
			discard();
			return;
		}
		dropAsItems();
	}

	/** Drops the contents and the backpack where it is and removes itself. */
	private void dropAsItems() {
		if (_data instanceof BackpackDataItems dataItems)
			WorldUtils.dropStacksFromBlock(level(), blockPosition(), dataItems.takeAllItems(level(), position()));
		WorldUtils.dropStackFromBlock(level(), blockPosition(), getStack());
		_data = null;
		discard();
	}


	// Can't be used, hurt or moved by anything while falling

	@Override
	public boolean isPickable() { return false; }      // can't be clicked or hit
	@Override
	public boolean isAttackable() { return false; }
	@Override
	public boolean skipAttackInteraction(Entity attacker) { return true; }
	@Override
	public boolean hurt(DamageSource source, float amount) { return false; }
	@Override
	public boolean ignoreExplosion() { return true; }
	@Override
	public boolean isPushable() { return false; }
	@Override
	public boolean isPushedByFluid() { return false; }
	@Override
	public boolean displayFireAnimation() { return false; }
	/** /kill (and anything else that kills it): it lands where it is instead of taking the contents with it.
	 *  Falling out of the world with voidBehavior FALL still removes it (that's onBelowWorld). */
	@Override
	public void kill() {
		if (!level().isClientSide && !isRemoved()) land(blockPosition());
		else super.kill();
	}

	/** Would duplicate or lose its contents through a portal. */
	@Override
	public boolean canChangeDimensions() { return false; }


	// Saving (a chunk can unload mid-fall; it keeps falling when it loads again)

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		tag.put(TAG_STACK, getStack().save(new CompoundTag()));
		if (_data != null) tag.put(TAG_DATA, _data.serializeNBT());
		tag.putString(TAG_FACING, _facing.getName());
		if (_mayDespawn) tag.putBoolean(TAG_MAY_DESPAWN, true);
		tag.putInt(TAG_TIME, _time);
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		setStack(ItemStack.of(tag.getCompound(TAG_STACK)));
		IBackpackType type = BackpackHelper.getBackpackType(getStack());
		_data = (type != null) ? type.createBackpackData(getStack()) : null;
		if ((_data != null) && tag.contains(TAG_DATA)) _data.deserializeNBT(tag.get(TAG_DATA));
		Direction facing = Direction.byName(tag.getString(TAG_FACING));
		_facing = ((facing != null) && (facing.getAxis() != Direction.Axis.Y)) ? facing : Direction.NORTH;
		_mayDespawn = tag.getBoolean(TAG_MAY_DESPAWN);
		_time = tag.getInt(TAG_TIME);
		if (getStack().isEmpty()) discard(); // broken save: nothing to place
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

}
