package net.mcft.copy.backpacks.misc;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.registries.ForgeRegistries;

import net.mcft.copy.backpacks.WearableBackpacks;
import net.mcft.copy.backpacks.api.BackpackHelper;
import net.mcft.copy.backpacks.api.BackpackRegistry.BackpackEntry;
import net.mcft.copy.backpacks.api.IBackpack;
import net.mcft.copy.backpacks.api.IBackpackData;
import net.mcft.copy.backpacks.api.IBackpackType;
import net.mcft.copy.backpacks.compat.CuriosCompat;
import net.mcft.copy.backpacks.config.ModConfig;
import net.mcft.copy.backpacks.network.BackpacksChannel;
import net.mcft.copy.backpacks.network.MessageBackpackUpdate;

/** Concrete implementation of the IBackpack capability, used for entities.
 *  <p>
 *  The backpack's contents (data) always live here, on the wearer. The backpack
 *  item itself is either in the player's Curios back slot, or (for mobs, or with
 *  "Equip Backpack as Curio" off) in this capability's hidden stack. */
public class BackpackCapability implements IBackpack {

	public static final String TAG_STACK = "stack";
	public static final String TAG_TYPE  = "type";
	public static final String TAG_DATA  = "data";
	public static final String TAG_MAY_DESPAWN = "mayDespawn";

	public static final ResourceLocation IDENTIFIER =
		new ResourceLocation(WearableBackpacks.MOD_ID, "backpack");


	public final LivingEntity entity;

	/** The worn backpack when it's NOT in the Curios slot (mobs, or curio mode off). */
	public ItemStack stack    = ItemStack.EMPTY;
	public IBackpackData data = null;
	public int playersUsing   = 0;
	public int lidTicks       = 0;
	public int prevLidTicks   = 0;

	/** Set while the backpack is in the Curios slot. Used to notice it being taken out by other means. */
	public IBackpackType lastType = null;
	/** Set to a registry entry if the entity is meant to be spawned with a backpack. */
	public BackpackEntry spawnWith = null;
	/** Set to true if the backpack may despawn once placed down as a block. */
	public boolean mayDespawn = false;

	public BackpackCapability(LivingEntity entity) { this.entity = entity; }

	/** Returns the backpack in the player's Curios back slot (EMPTY if none or not a player). */
	private ItemStack getCurioStack() {
		if (!(entity instanceof Player player)) return ItemStack.EMPTY;
		ItemStack curio = CuriosCompat.getBackpackSlotStack(player);
		return (BackpackHelper.getBackpackType(curio) != null) ? curio : ItemStack.EMPTY;
	}

	/** Returns if the entity is wearing the backpack in the Curios slot. */
	public boolean isCurio() {
		return (lastType != null) || !getCurioStack().isEmpty();
	}

	// IBackpack implementation

	@Override
	public ItemStack getStack() {
		if (!stack.isEmpty()) return stack;
		return getCurioStack();
	}

	@Override
	public void setStack(ItemStack value) {
		// For players: if equipping and curio mode is on, or unequipping a backpack
		// that's in the Curios slot, use the Curios slot. Otherwise the hidden stack.
		boolean useCurio = (entity instanceof Player)
			&& (!value.isEmpty() ? ModConfig.equipAsCurio() : isCurio());

		if (useCurio && CuriosCompat.setBackpackSlotStack((Player)entity, value)) {
			stack = ItemStack.EMPTY;
			lastType = BackpackHelper.getBackpackType(value);
		} else {
			stack = value;
			lastType = null;
			// Send the new value to everyone who can see the entity.
			BackpacksChannel.sendToAllTracking(MessageBackpackUpdate.stack(entity, stack), entity);
		}
	}

	@Override
	public IBackpackData getData() { return data; }
	@Override
	public void setData(IBackpackData value) {
		data = value;
		// Contents that were in a placed backpack stop reporting to that (now gone) block entity:
		// worn contents are saved with the entity every time.
		if (value instanceof BackpackDataItems dataItems) dataItems.setChangeListener(null);
	}

	@Override
	public int getPlayersUsing() { return playersUsing; }
	@Override
	public void setPlayersUsing(int value) {
		// If the backpack is being opened or closed (# of players
		// using changed from 0 to non-zero or the other way around),
		// send an update to anyone who can see this entity.
		if ((value > 0) != (playersUsing > 0))
			BackpacksChannel.sendToAllTracking(MessageBackpackUpdate.open(entity, (value > 0)), entity);
		playersUsing = value;
		mayDespawn = false;
		// A player may have put their own items in a mob's backpack: from now on the mob must not
		// despawn and take them with it. Mobs nobody opened still despawn as normal.
		if ((value > 0) && (entity instanceof Mob mob)) mob.setPersistenceRequired();
	}

	@Override
	public int getLidTicks() { return lidTicks; }
	@Override
	public int getPrevLidTicks() { return prevLidTicks; }
	@Override
	public void setLidTicks(int value) { prevLidTicks = lidTicks; lidTicks = value; }

	@Override
	public IBackpackType getBackpackType() {
		return (lastType != null) ? lastType : BackpackHelper.getBackpackType(getStack());
	}


	// Saving / loading

	public CompoundTag serialize() {
		CompoundTag compound = new CompoundTag();
		if (!stack.isEmpty()) compound.put(TAG_STACK, stack.save(new CompoundTag()));
		// If the backpack is in the Curios slot, save its item ID so the
		// contents can be loaded before Curios has loaded the slot. See deserialize.
		IBackpackType curioType = (lastType != null) ? lastType : BackpackHelper.getBackpackType(getCurioStack());
		if (stack.isEmpty() && (curioType instanceof net.minecraft.world.item.Item item))
			compound.putString(TAG_TYPE, ForgeRegistries.ITEMS.getKey(item).toString());
		if (data != null) compound.put(TAG_DATA, data.serializeNBT());
		if (mayDespawn) compound.putBoolean(TAG_MAY_DESPAWN, true);
		return compound;
	}

	public void deserialize(CompoundTag compound) {
		stack = compound.contains(TAG_STACK) ? ItemStack.of(compound.getCompound(TAG_STACK)) : ItemStack.EMPTY;
		lastType = null;
		data = null;

		IBackpackType type;
		if (stack.isEmpty()) {
			if (!compound.contains(TAG_TYPE, Tag.TAG_STRING)) return;
			// The backpack is in the Curios slot, which may not have loaded yet.
			ResourceLocation id = ResourceLocation.tryParse(compound.getString(TAG_TYPE));
			lastType = type = (id != null) ? BackpackHelper.getBackpackType(ForgeRegistries.ITEMS.getValue(id)) : null;
			if (type == null) return;
		} else type = BackpackHelper.getBackpackType(stack);

		if (type == null) {
			WearableBackpacks.LOG.error("Backpack type was null when loading backpack capability");
			return;
		}

		// The stack only decides a custom size, which the saved data overrides anyway.
		data = type.createBackpackData(stack);
		Tag dataTag = compound.get(TAG_DATA);
		if ((data != null) && (dataTag != null)) data.deserializeNBT(dataTag);

		mayDespawn = compound.getBoolean(TAG_MAY_DESPAWN);
	}


	/** Attaches the capability to an entity and saves it with the entity. */
	public static class Provider implements ICapabilitySerializable<CompoundTag> {

		final BackpackCapability backpack;
		private LazyOptional<IBackpack> optional;

		public Provider(LivingEntity entity) {
			backpack = new BackpackCapability(entity);
			optional = LazyOptional.of(() -> backpack);
		}

		/** Called when the entity is removed, so nothing keeps holding on to it. */
		public void invalidate() { optional.invalidate(); }

		@Override
		public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
			// Forge only asks us while the entity's capabilities are valid. If they were invalidated
			// and then revived (reviveCaps, used for player cloning and mob conversion), the old
			// LazyOptional is dead for good, so hand out a fresh one.
			if (!optional.isPresent()) optional = LazyOptional.of(() -> backpack);
			return IBackpack.CAPABILITY.orEmpty(capability, optional);
		}

		@Override
		public CompoundTag serializeNBT() { return backpack.serialize(); }

		@Override
		public void deserializeNBT(CompoundTag compound) { backpack.deserialize(compound); }

	}

}
