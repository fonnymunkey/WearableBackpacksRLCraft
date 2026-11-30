package net.mcft.copy.backpacks.block.entity;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;

import net.mcft.copy.backpacks.BackpacksContent;
import net.mcft.copy.backpacks.api.BackpackHelper;
import net.mcft.copy.backpacks.api.IBackpack;
import net.mcft.copy.backpacks.api.IBackpackData;
import net.mcft.copy.backpacks.api.IBackpackType;
import net.mcft.copy.backpacks.block.BlockBackpack;
import net.mcft.copy.backpacks.config.ModConfig;
import net.mcft.copy.backpacks.misc.BackpackDataItems;

/** A placed backpack: holds the backpack item, its contents, and the lid animation state. */
public class TileEntityBackpack extends BlockEntity implements IBackpack {

	/** If any player is within this distance of the backpack, the despawn timer is paused. */
	private static final int DESPAWN_DISTANCE = 20;
	private static final int DESPAWN_TIME = 5 * 60 * 20; // 5 minutes

	public static final String TAG_AGE    = "age";
	public static final String TAG_STACK  = "stack";
	public static final String TAG_DATA   = "data";
	public static final String TAG_DESPAWN_TIMER = "despawnTimer";

	private int _age = 0;
	private ItemStack _stack = ItemStack.EMPTY;
	private IBackpackData _data = null;
	private int _playersUsing = 0;
	private int _lidTicks = 0;
	private int _prevLidTicks = 0;
	private int _despawnTimer = -1;

	/** Item access for hoppers and pipes (only with "Enable Machine Interaction" on). */
	private LazyOptional<IItemHandler> _itemHandler = LazyOptional.empty();

	public TileEntityBackpack(BlockPos pos, BlockState state) {
		super(BackpacksContent.BACKPACK_BLOCK_ENTITY.get(), pos, state);
	}

	/** Returns the age of this backpack block entity in ticks. */
	public int getAge() { return _age; }

	/** Which way the backpack faces. */
	public Direction getFacing() {
		BlockState state = getBlockState();
		return state.hasProperty(BlockBackpack.FACING) ? state.getValue(BlockBackpack.FACING) : Direction.NORTH;
	}

	public static void clientTick(Level level, BlockPos pos, BlockState state, TileEntityBackpack backpack) {
		backpack._age++;
		BackpackHelper.updateLidTicks(backpack, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
	}

	public static void serverTick(Level level, BlockPos pos, BlockState state, TileEntityBackpack backpack) {
		backpack._age++;
		if (backpack._despawnTimer < 0) return;
		// If no player is within DESPAWN_DISTANCE blocks, increase the despawn timer
		// and if this timer is above the despawn time, remove the backpack.
		boolean playerNearby = level.hasNearbyAlivePlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, DESPAWN_DISTANCE);
		if (!playerNearby && (++backpack._despawnTimer > DESPAWN_TIME)) {
			backpack._stack = ItemStack.EMPTY;
			backpack._data = null;
			level.removeBlock(pos, false);
		} else if (!playerNearby && (backpack._despawnTimer % 20 == 0))
			backpack.setChanged(); // save the timer's progress about once a second, not every tick
	}

	/** Updates the player count on clients (sent by setPlayersUsing as a block event). */
	@Override
	public boolean triggerEvent(int id, int type) {
		if (id == 0) { _playersUsing = type; return true; }
		return super.triggerEvent(id, type);
	}

	/** Called when the backpack is placed upon death. */
	public void setPlacedOnDeath(boolean mayDespawn) {
		// Set the age to a negative value - this prevents
		// backpacks from exploding right after being dropped.
		_age = -BlockBackpack.EXPLOSION_RESIST_TICKS;
		// If the backpack may despawn (a mob's), start the despawn timer.
		_despawnTimer = (mayDespawn ? 0 : -1);
		setChanged();
	}

	// Saving / loading and syncing to clients

	/** Reads the backpack. Clients only get the stack (for its color and name), never the contents. */
	public void readNBT(CompoundTag compound, boolean isClient) {
		if (!isClient) _age = compound.getInt(TAG_AGE);
		_stack = compound.contains(TAG_STACK) ? ItemStack.of(compound.getCompound(TAG_STACK)) : ItemStack.EMPTY;
		if (_stack.isEmpty() || isClient) { _data = null; return; }

		IBackpackType type = BackpackHelper.getBackpackType(_stack);
		_data = (type != null) ? type.createBackpackData(_stack) : null;
		Tag dataTag = compound.get(TAG_DATA);
		if ((_data != null) && (dataTag != null)) _data.deserializeNBT(dataTag);
		listenForChanges(_data);
		// The item handler (hoppers, pipes) belongs to the old contents: hand out a new one next time,
		// like setData does. Otherwise /data merge or another mod calling load() leaves machines
		// putting items into contents that are no longer saved.
		_itemHandler.invalidate();
		_itemHandler = LazyOptional.empty();

		_despawnTimer = compound.contains(TAG_DESPAWN_TIMER) ? compound.getInt(TAG_DESPAWN_TIMER) : -1;
	}

	public void writeNBT(CompoundTag compound, boolean isClient) {
		if (!isClient) compound.putInt(TAG_AGE, _age);
		if (!_stack.isEmpty()) compound.put(TAG_STACK, _stack.save(new CompoundTag()));
		if ((_data != null) && !isClient) compound.put(TAG_DATA, _data.serializeNBT());
		if ((_despawnTimer >= 0) && !isClient) compound.putInt(TAG_DESPAWN_TIMER, _despawnTimer);
	}

	@Override
	public void load(CompoundTag compound) {
		super.load(compound);
		readNBT(compound, false);
	}

	@Override
	protected void saveAdditional(CompoundTag compound) {
		super.saveAdditional(compound);
		writeNBT(compound, false);
	}

	@Override
	public CompoundTag getUpdateTag() {
		CompoundTag compound = new CompoundTag();
		writeNBT(compound, true);
		return compound;
	}

	@Override
	public void handleUpdateTag(CompoundTag tag) { readNBT(tag, true); }

	@Nullable
	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public void onDataPacket(net.minecraft.network.Connection net, ClientboundBlockEntityDataPacket packet) {
		if (packet.getTag() != null) readNBT(packet.getTag(), true);
	}

	// IBackpack implementation

	@Override
	public ItemStack getStack() { return _stack; }
	@Override
	public void setStack(ItemStack value) { _stack = value; setChanged(); }

	@Override
	public IBackpackData getData() { return _data; }
	@Override
	public void setData(IBackpackData value) {
		_data = value;
		listenForChanges(value);
		// The item handler belongs to the old data; hand out a new one next time.
		_itemHandler.invalidate();
		_itemHandler = LazyOptional.empty();
		setChanged();
	}

	/** Makes every change to the contents mark this block entity as changed. Minecraft only saves
	 *  a chunk again once something in it is marked changed, so without this, items moved in a
	 *  placed backpack (screen, shift-click, hoppers) could be lost or duplicated by a crash. */
	private void listenForChanges(IBackpackData data) {
		if (data instanceof BackpackDataItems dataItems) dataItems.setChangeListener(this::setChanged);
	}

	@Override
	public int getPlayersUsing() { return _playersUsing; }
	@Override
	public void setPlayersUsing(int value) {
		if ((level != null) && ((value > 0) != (_playersUsing > 0)))
			level.blockEvent(worldPosition, getBlockState().getBlock(), 0, (value > 0) ? 1 : 0);
		_playersUsing = value;
		if (_despawnTimer >= 0) { _despawnTimer = -1; setChanged(); } // opened: it no longer despawns, save that
	}

	@Override
	public int getLidTicks() { return _lidTicks; }
	@Override
	public int getPrevLidTicks() { return _prevLidTicks; }
	@Override
	public void setLidTicks(int value)
		{ _prevLidTicks = _lidTicks; _lidTicks = value; }

	// Capabilities

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction side) {
		if ((capability == ForgeCapabilities.ITEM_HANDLER) && ModConfig.enableMachineInteraction()
		    && (_data instanceof BackpackDataItems dataItems) && (level != null)) {
			if (!_itemHandler.isPresent()) {
				// Loot rolled by a hopper's first pull happens at the backpack, not at (0,0,0).
				IItemHandler handler = dataItems.getItems(level, null, Vec3.atCenterOf(worldPosition));
				_itemHandler = LazyOptional.of(() -> handler);
			}
			return _itemHandler.cast();
		}
		return super.getCapability(capability, side);
	}

	@Override
	public void invalidateCaps() {
		super.invalidateCaps();
		_itemHandler.invalidate();
	}

	/** Re-sends the stack to clients, for example after it was placed or dyed. */
	public void syncToClients() {
		if ((level != null) && !level.isClientSide)
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
	}

}
