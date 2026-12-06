package net.mcft.copy.backpacks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingConversionEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.PacketDistributor;

import net.mcft.copy.backpacks.api.BackpackHelper;
import net.mcft.copy.backpacks.api.BackpackRegistry;
import net.mcft.copy.backpacks.api.BackpackRegistry.BackpackEntry;
import net.mcft.copy.backpacks.api.IBackpack;
import net.mcft.copy.backpacks.api.IBackpackData;
import net.mcft.copy.backpacks.api.IBackpackType;
import net.mcft.copy.backpacks.block.entity.TileEntityBackpack;
import net.mcft.copy.backpacks.config.ModConfig;
import net.mcft.copy.backpacks.effect.EncumberedEffect;
import net.mcft.copy.backpacks.entity.EntityFallingBackpack;
import net.mcft.copy.backpacks.item.ItemBackpack;
import net.mcft.copy.backpacks.misc.BackpackCapability;
import net.mcft.copy.backpacks.misc.util.WorldUtils;
import net.mcft.copy.backpacks.network.BackpacksChannel;
import net.mcft.copy.backpacks.network.MessageBackpackUpdate;

/** Gameplay event handlers (the 1.12.2 mod's ProxyCommon). Registered on the Forge event bus. */
public final class CommonEvents {

	private CommonEvents() {  }

	// Attaching / sending capability

	@SubscribeEvent
	public static void onAttachCapabilitiesEntity(AttachCapabilitiesEvent<Entity> event) {
		if (!BackpackRegistry.canEntityWearBackpacks(event.getObject())) return;
		// Give entities that can wear backpacks the backpack capability.
		BackpackCapability.Provider provider = new BackpackCapability.Provider((LivingEntity)event.getObject());
		event.addCapability(BackpackCapability.IDENTIFIER, provider);
		event.addListener(provider::invalidate);
	}

	@SubscribeEvent
	public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event)
		{ sendBackpackStack(event.getEntity(), event.getEntity()); }
	@SubscribeEvent
	public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event)
		{ sendBackpackStack(event.getEntity(), event.getEntity()); }
	@SubscribeEvent
	public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event)
		{ sendBackpackStack(event.getEntity(), event.getEntity()); }
	@SubscribeEvent
	public static void onPlayerStartTracking(PlayerEvent.StartTracking event) {
		sendBackpackStack(event.getTarget(), event.getEntity());
		sendBackpackOpen(event.getTarget(), event.getEntity());
	}

	/** Tells a player what backpack the carrier wears in its hidden slot (Curios syncs its own slot). */
	private static void sendBackpackStack(Entity carrier, Player player) {
		if (!(player instanceof ServerPlayer serverPlayer)) return;
		if (!(BackpackHelper.getBackpackCapability(carrier) instanceof BackpackCapability backpack)) return;
		if (backpack.stack.isEmpty()) return;
		BackpacksChannel.CHANNEL.send(PacketDistributor.PLAYER.with(() -> serverPlayer),
			MessageBackpackUpdate.stack(carrier, backpack.stack));
	}

	/** Tells a player who just started seeing the carrier that its worn backpack is open. The open
	 *  message is otherwise only sent when the state changes, so a player who walks up while someone
	 *  is already looking inside would see the lid closed. Sent for Curios backpacks too. */
	private static void sendBackpackOpen(Entity carrier, Player player) {
		if (!(player instanceof ServerPlayer serverPlayer)) return;
		IBackpack backpack = BackpackHelper.getBackpack(carrier);
		if ((backpack == null) || (backpack.getPlayersUsing() <= 0)) return;
		BackpacksChannel.CHANNEL.send(PacketDistributor.PLAYER.with(() -> serverPlayer),
			MessageBackpackUpdate.open(carrier, true));
	}

	// Mobs spawning with backpacks

	@SubscribeEvent
	public static void onFinalizeSpawn(MobSpawnEvent.FinalizeSpawn event) {
		// 1.12.2 used CheckSpawn, which fired for natural and spawner spawns only.
		MobSpawnType type = event.getSpawnType();
		boolean fromSpawner = (type == MobSpawnType.SPAWNER);
		boolean natural = (type == MobSpawnType.NATURAL) || (type == MobSpawnType.CHUNK_GENERATION);
		if (!(fromSpawner ? ModConfig.spawnFromSpawners() : (natural && ModConfig.spawnNaturally()))) return;

		LivingEntity entity = event.getEntity();
		for (BackpackEntry entry : BackpackRegistry.getBackpackEntries(entity)) {
			if ((entry.chance == 0) || (entity.getRandom().nextDouble() > (1.0 / entry.chance))) continue;
			if (!(BackpackHelper.getBackpackCapability(entity) instanceof BackpackCapability backpack)) return;
			// Set the backpack capability of the entity to spawn with the specified backpack.
			// This waits until the first tick, after its armor has been generated.
			backpack.spawnWith = entry;
			break;
		}
	}

	/** Called on the first tick of a mob that spawned with a backpack. */
	private static void onSpawnedWith(LivingEntity entity, BackpackCapability backpack, BackpackEntry entry) {
		backpack.spawnWith = null;
		if (entry.getBackpackItem() == null) return;
		ItemStack stack = new ItemStack(entry.getBackpackItem());

		if ((entry.colorRange != null) && (stack.getItem() instanceof ItemBackpack item))
			item.setColor(stack, entry.colorRange.getRandom()); // Set a random color!

		IBackpackType type = BackpackHelper.getBackpackType(stack);
		IBackpackData data = type.createBackpackData(stack);
		BackpackHelper.setEquippedBackpack(entity, stack, data);
		type.onSpawnedWith(entity, backpack, entry.lootTable);
		backpack.mayDespawn = true;
	}

	// Backpack interactions / events

	/** Sneak + right click the ground with an empty hand: place down the equipped backpack. */
	@SubscribeEvent
	public static void onPlayerInteractBlock(PlayerInteractEvent.RightClickBlock event) {
		Player player = event.getEntity();
		if (!player.isShiftKeyDown() || (event.getHand() != InteractionHand.MAIN_HAND) ||
		    !player.getMainHandItem().isEmpty()) return;

		IBackpack backpack = BackpackHelper.getBackpack(player);
		if (backpack == null) return;

		Level level = event.getLevel();
		BlockPos pos = ItemBackpack.placementPos(level, event.getPos(), event.getFace());
		// Also takes care of moving the contents and unequipping.
		if ((pos != null) && BackpackHelper.placeBackpack(level, pos, backpack.getStack(), player, false)) {
			player.swing(InteractionHand.MAIN_HAND);
			// Stops the block being used and the off hand being tried next.
			event.setCanceled(true);
			event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
		}
	}

	/** Undoes a cancelled backpack placement (Lycanites cancels it in boss arenas, which voided the backpack). */
	@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
	public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
		if (!event.isCanceled() || !ModConfig.ignoreCancellation() || event.getLevel().isClientSide()) return;
		if (event.getLevel().getBlockEntity(event.getPos()) instanceof TileEntityBackpack)
			event.setCanceled(false);
	}

	/** Undoes a cancelled backpack break (Lycanites cancels it in boss arenas, which could trap the backpack). */
	@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
	public static void onBlockBreak(BlockEvent.BreakEvent event) {
		if (!event.isCanceled() || !ModConfig.ignoreCancellation() || event.getLevel().isClientSide()) return;
		if (event.getLevel().getBlockEntity(event.getPos()) instanceof TileEntityBackpack)
			event.setCanceled(false);
	}

	/** Right clicking someone's back opens their equipped backpack. */
	@SubscribeEvent
	public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
		if (!ModConfig.enableEquippedInteraction() || (event.getHand() != InteractionHand.MAIN_HAND)) return;
		if (!(event.getTarget() instanceof LivingEntity target)) return;
		Player player = event.getEntity();

		IBackpack backpack = BackpackHelper.getBackpack(target);
		if ((backpack == null) || !BackpackHelper.canInteractWithEquippedBackpack(player, target)) return;

		IBackpackType type = backpack.getBackpackType();
		if (type == null) {
			WearableBackpacks.LOG.error("Backpack type was null when accessing equipped backpack");
			return;
		}
		if (!player.level().isClientSide && (backpack.getData() == null)) {
			IBackpackData data = type.createBackpackData(backpack.getStack());
			if (data != null) {
				// Only show this error message if the backpack type is supposed to have backpack data.
				WearableBackpacks.LOG.error("Backpack data was null when accessing equipped backpack");
				backpack.setData(data);
			}
		}
		type.onEquippedInteract(player, target, backpack);
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.sidedSuccess(player.level().isClientSide));
	}

	@SubscribeEvent
	public static void onLivingTick(LivingEvent.LivingTickEvent event) {
		// Update equipped backpacks and check if they've been removed somehow.
		LivingEntity entity = event.getEntity();
		if (!(BackpackHelper.getBackpackCapability(entity) instanceof BackpackCapability backpack)) return;

		if ((backpack.spawnWith != null) && !entity.level().isClientSide)
			onSpawnedWith(entity, backpack, backpack.spawnWith);
		boolean hasBackpack = !backpack.getStack().isEmpty();

		if (backpack.lastType != null) {
			// The backpack was in the Curios slot. If it's gone without being placed
			// down (another mod, /clear...), drop its contents so they aren't lost.
			if (!hasBackpack && !entity.level().isClientSide) {
				backpack.lastType.onFaultyRemoval(entity, backpack);
				backpack.lastType = null;
				backpack.setData(null);
				return;
			}
		} else if (!hasBackpack) return;

		if (backpack.getBackpackType() == null) return;
		backpack.getBackpackType().onEquippedTick(entity, backpack);
		// Backpacks in the hidden slot get the worn effect here (Curios ones via curioTick).
		if (!backpack.stack.isEmpty()) ItemBackpack.applyWornEffect(entity);
		if (entity.level().isClientSide)
			BackpackHelper.updateLidTicks(backpack, entity.getX(), entity.getY() + 1.0, entity.getZ());
	}

	/** If an entity wearing a backpack dies, try to place it as a block, or drop the items.
	 *  Runs last and skips cancelled deaths, so mods that stop a death (revive mods) keep the backpack on. */
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onLivingDeath(LivingDeathEvent event) {
		LivingEntity entity = event.getEntity();
		Level level = entity.level();
		if (level.isClientSide) return;

		if (!(BackpackHelper.getBackpackCapability(entity) instanceof BackpackCapability backpack)) return;
		if (backpack.getStack().isEmpty()) return;

		// If keep inventory is on, keep the backpack capability so we
		// can copy it over to the new player entity in onPlayerClone.
		if (WorldUtils.shouldKeepItem(entity)) return;

		// Attempt to place the backpack as a block instead of dropping the items.
		if (ModConfig.dropAsBlockOnDeath()) {

			List<BlockCoord> coords = new ArrayList<>();
			for (int x = -2; x <= 2; x++)
				for (int z = -2; z <= 2; z++)
					coords.add(new BlockCoord(entity, x, z));

			// Try to place the backpack on the ground nearby,
			// or look for a ground above or below to place it.
			coords.sort(Comparator.comparingDouble(c -> c.distance));
			boolean mayDespawn = backpack.mayDespawn;
			while (!coords.isEmpty()) {
				Iterator<BlockCoord> iter = coords.iterator();
				while (iter.hasNext()) {
					BlockCoord coord = iter.next();
					BlockPos pos = coord.pos();
					// Attempt to place and unequip the backpack at
					// this coordinate. If successful, we're done here.
					// In the air, it falls (as an EntityFallingBackpack) and becomes a placed backpack
					// where it lands. With nothing to land on (the void), "voidBehavior" decides:
					// FLOAT places it right here; BOTTOM and FALL let it fall (see the entity).
					BlockPos landing = landingSpot(level, pos);
					boolean falls = (landing == null) ? (ModConfig.voidBehavior() != ModConfig.VoidBehavior.FLOAT) : !landing.equals(pos);
					if (falls && mayPlaceAt(entity, pos, backpack.getStack())
					    && startFalling(level, pos, entity, backpack, mayDespawn)) return;
					// Not falling, or the falling backpack couldn't spawn (another mod stopped it):
					// place it right here, as 1.12.2 did.
					if (BackpackHelper.placeBackpack(level, pos, backpack.getStack(), entity, true)) {
						if (level.getBlockEntity(pos) instanceof TileEntityBackpack placed)
							placed.setPlacedOnDeath(mayDespawn);
						return;
					}
					boolean replaceable = level.getBlockState(pos).canBeReplaced();
					coord.y += (replaceable ? -1 : 1);
					coord.moved += (replaceable ? 1 : 5);
					if ((coord.y <= level.getMinBuildHeight()) || (coord.y >= level.getMaxBuildHeight()) ||
					    (coord.moved > 24 - coord.distance * 4)) iter.remove();
				}
			}

		}

		// In the case of regular backpacks, this causes their contents to be dropped.
		backpack.getBackpackType().onDeath(entity, backpack);

		// Drop the backpack as an item and remove it from the entity.
		if (!backpack.getStack().isEmpty())
			WorldUtils.dropStackFromEntity(entity, backpack.getStack(), 4.0F);
		BackpackHelper.setEquippedBackpack(entity, ItemStack.EMPTY, null);
	}

	/** Where a backpack at `pos` would come to rest if it fell: through air and other replaceable
	 *  blocks without fluid (tall grass, snow layers...) down to the first solid block, or into the
	 *  top block of a fluid it reaches. Returns `pos` itself if it's in a fluid already, sits on
	 *  something solid, or can't be placed there anyway (not replaceable), and null if there's
	 *  nothing below it down to the bottom of the world (the void). */
	private static BlockPos landingSpot(Level level, BlockPos pos) {
		if (!level.getBlockState(pos).canBeReplaced()) return pos; // placing here fails anyway
		if (!level.getFluidState(pos).isEmpty()) return pos; // died in water or lava: 1.12.2 placement
		BlockPos current = pos;
		// The lowest layer of the world counts too (bedrock at the bottom of the Overworld is ground).
		while (current.getY() - 1 >= level.getMinBuildHeight()) {
			BlockPos below = current.below();
			if (!level.getFluidState(below).isEmpty()) return below; // reaches the surface of a fluid
			if (!level.getBlockState(below).canBeReplaced()) return current; // lands on solid ground
			current = below; // still falling
		}
		return null; // nothing to land on
	}

	/** Whether the backpack may start falling from pos: a dying player must be allowed to build there
	 *  (spawn protection), the same check placing the backpack directly would make. */
	private static boolean mayPlaceAt(LivingEntity entity, BlockPos pos, ItemStack stack) {
		return !(entity instanceof Player player) || player.mayUseItemAt(pos, Direction.UP, stack);
	}

	/** Lets the backpack and its contents fall from pos, taking them off the dying entity.
	 *  Returns false (and leaves the backpack on the entity) if the falling backpack couldn't join
	 *  the world: another mod can cancel EntityJoinLevelEvent, and the contents mustn't vanish. */
	private static boolean startFalling(Level level, BlockPos pos, LivingEntity entity, BackpackCapability backpack, boolean mayDespawn) {
		ItemStack stack = backpack.getStack().copy();
		IBackpackData data = backpack.getData();
		if (data == null) data = backpack.getBackpackType().createBackpackData(stack);
		if (!level.addFreshEntity(EntityFallingBackpack.create(level, pos, stack, data, entity.getDirection(), mayDespawn)))
			return false;
		// Only now take it off. This also clears the back slot, so Curios doesn't drop the backpack as well.
		BackpackHelper.setEquippedBackpack(entity, ItemStack.EMPTY, null);
		return true;
	}

	/** A spot near a dying entity to try placing its backpack at. */
	private static final class BlockCoord {
		final int x, z;
		int y;
		final double distance;
		int moved = 0;
		BlockCoord(Entity entity, int dx, int dz) {
			x = (int)Math.floor(entity.getX()) + dx;
			y = (int)Math.floor(entity.getY());
			z = (int)Math.floor(entity.getZ()) + dz;
			distance = Math.sqrt(Math.pow(x + 0.5 - entity.getX(), 2) +
			                     Math.pow(y + 0.5 - entity.getY(), 2) +
			                     Math.pow(z + 0.5 - entity.getZ(), 2));
		}
		BlockPos pos() { return new BlockPos(x, y, z); }
	}

	/** Forge's conversion event: covers modded conversions that don't go through Mob.convertTo.
	 *  For vanilla ones it fires after MobMixin already moved the backpack, so it finds nothing left to do. */
	@SubscribeEvent
	public static void onLivingConvert(LivingConversionEvent.Post event) {
		moveBackpackOnConversion(event.getEntity(), event.getOutcome());
	}

	/** A mob turning into another (zombie -> drowned, husk -> zombie, skeleton -> stray...). Minecraft
	 *  builds a new mob and only copies its armor, so the worn backpack and its contents would vanish.
	 *  If the new mob can wear backpacks, the backpack moves over; otherwise the contents and the
	 *  backpack drop where the old mob was (like a faulty removal). Safe to call twice: the first call
	 *  empties the old mob's backpack slot. */
	public static void moveBackpackOnConversion(LivingEntity from, LivingEntity to) {
		if (from.level().isClientSide) return;
		// The old mob is already removed, which invalidated its capabilities: bring them back for this.
		from.reviveCaps();
		try {
			if (!(BackpackHelper.getBackpackCapability(from) instanceof BackpackCapability old)) return;
			if (old.getStack().isEmpty() && (old.spawnWith == null)) return;
			if ((BackpackHelper.getBackpackCapability(to) instanceof BackpackCapability next) && (BackpackHelper.getBackpack(to) == null)) {
				if (!old.getStack().isEmpty()) BackpackHelper.setEquippedBackpack(to, old.getStack(), old.getData());
				next.mayDespawn = old.mayDespawn;
				next.spawnWith  = old.spawnWith; // a backpack it was about to get on its first tick
			} else if (!old.getStack().isEmpty()) {
				old.getBackpackType().onFaultyRemoval(from, old); // drops the contents
				WorldUtils.dropStackFromEntity(from, old.getStack(), 4.0F);
			}
			old.stack = ItemStack.EMPTY;
			old.data = null;
			old.lastType = null;
			old.spawnWith = null;
		} finally {
			from.invalidateCaps();
		}
	}

	/** With keepInventory on (or returning from the End), copies the backpack over to the new player entity. */
	@SubscribeEvent
	public static void onPlayerClone(PlayerEvent.Clone event) {
		Player original = event.getOriginal();
		original.reviveCaps();
		try {
			if (!(BackpackHelper.getBackpackCapability(original) instanceof BackpackCapability from)) return;
			if (!(BackpackHelper.getBackpackCapability(event.getEntity()) instanceof BackpackCapability to)) return;
			// Copy the fields directly: Curios copies its own slot over separately.
			to.stack    = from.stack;
			to.lastType = from.lastType;
			to.data     = from.data;
		} finally {
			original.invalidateCaps();
		}
	}

	/** Encumbered slows mining (1.20.1 has no mining speed attribute for it to change). */
	@SubscribeEvent
	public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
		EncumberedEffect.onBreakSpeed(event);
	}

}
