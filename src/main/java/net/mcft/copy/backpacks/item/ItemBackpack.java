package net.mcft.copy.backpacks.item;

import java.util.List;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurio;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import net.mcft.copy.backpacks.WearableBackpacks;
import net.mcft.copy.backpacks.api.BackpackHelper;
import net.mcft.copy.backpacks.api.IBackpack;
import net.mcft.copy.backpacks.api.IBackpackData;
import net.mcft.copy.backpacks.api.IBackpackType;
import net.mcft.copy.backpacks.client.ClientUtils;
import net.mcft.copy.backpacks.compat.CuriosCompat;
import net.mcft.copy.backpacks.config.ModConfig;
import net.mcft.copy.backpacks.container.ContainerBackpack;
import net.mcft.copy.backpacks.misc.BackpackDataItems;
import net.mcft.copy.backpacks.misc.BackpackSize;
import net.mcft.copy.backpacks.misc.util.WorldUtils;

/** The backpack item. Dyeable like leather armor (vanilla's armor dye recipe
 *  and cauldron washing both work with it), worn in the Curios back slot. */
public class ItemBackpack extends Item implements IBackpackType, DyeableLeatherItem, ICurioItem {

	/** Same brown as leather armor (DyeableLeatherItem's default color). */
	public static final int DEFAULT_COLOR = 0xA06540;
	public static final ResourceLocation LOOT_TABLE =
		new ResourceLocation(WearableBackpacks.MOD_ID, "backpack/default");

	/** Item NBT path for a custom size: backpack:{size:[columns,rows]}. */
	public static final String TAG_BACKPACK = "backpack";
	public static final String TAG_SIZE     = "size";

	public ItemBackpack() {
		super(new Item.Properties().stacksTo(1));
	}

	// Curios implementation

	/** Applies the configured effect (by default: Encumbered) to players wearing the backpack in the Curios slot.
	 *  Backpacks worn in the hidden slot get it from CommonEvents.onLivingTick instead. */
	@Override
	public void curioTick(SlotContext slotContext, ItemStack stack) {
		applyWornEffect(slotContext.entity());
	}

	/** Re-applies the worn effect every 9 ticks, lasting 10, like 1.12.2. */
	public static void applyWornEffect(LivingEntity entity) {
		if ((entity instanceof Player) && !entity.level().isClientSide
		    && (entity.tickCount % 9 == 0) && ModConfig.doPotionEffect())
			entity.addEffect(new MobEffectInstance(ModConfig.getBackpackEffect(), 10,
				ModConfig.potionEffectAmplifier(), true, false, true));
	}

	/** Placing the backpack down (sneak + right click the ground) takes it off, not the Curios screen. */
	@Override
	public boolean canUnequip(SlotContext slotContext, ItemStack stack) {
		return false;
	}

	/** Breaking a placed backpack while sneaking puts it on. Stops it being moved into
	 *  the slot by hand in the Curios screen, since its contents live on the wearer. */
	@Override
	public boolean canEquip(SlotContext slotContext, ItemStack stack) {
		return !((slotContext.entity() instanceof Player player) && CuriosCompat.isCuriosMenuOpen(player));
	}

	@Override
	public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
		return false;
	}

	/** Keeps the backpack in the back slot on death whenever this mod keeps its contents on the player
	 *  (keepInventory, see WorldUtils.shouldKeepItem). Curios decides on its own with its keepCurios
	 *  setting otherwise, and with keepCurios OFF it would drop the backpack at the death spot while the
	 *  contents stay on the player and drop at the respawn point. An item's own drop rule comes before
	 *  keepCurios. Without keepInventory this mod places or drops the backpack before Curios looks. */
	@Override
	public ICurio.DropRule getDropRule(SlotContext slotContext, DamageSource source, int lootingLevel,
	                                   boolean recentlyHit, ItemStack stack) {
		return WorldUtils.shouldKeepItem(slotContext.entity()) ? ICurio.DropRule.ALWAYS_KEEP : ICurio.DropRule.DEFAULT;
	}

	// Item properties

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
		// Only the client knows the key bindings and the local player.
		if ((level != null) && level.isClientSide)
			ClientUtils.addBackpackTooltip(stack, tooltip, flag);
	}

	/** Reads the custom size from the item's NBT, or null if it has none. */
	@Nullable
	public static Tag getCustomSizeTag(ItemStack stack) {
		return (stack.getTagElement(TAG_BACKPACK) != null)
			? stack.getTagElement(TAG_BACKPACK).get(TAG_SIZE) : null;
	}

	// The RLCraft Edition doesn't allow enchanting backpacks (soulbound and the like don't work with it).
	@Override
	public boolean isEnchantable(ItemStack stack) { return false; }
	@Override
	public int getEnchantmentValue() { return 0; }
	@Override
	public boolean isBookEnchantable(ItemStack stack, ItemStack book) { return false; }
	@Override
	public boolean canApplyAtEnchantingTable(ItemStack stack, Enchantment enchantment) { return false; }

	// Item events

	/** Places the backpack on the ground. */
	@Override
	public InteractionResult useOn(UseOnContext context) {
		BlockPos pos = placementPos(context.getLevel(), context.getClickedPos(), context.getClickedFace());
		if (pos == null) return InteractionResult.FAIL;
		Player player = context.getPlayer();
		return BackpackHelper.placeBackpack(context.getLevel(), pos, context.getItemInHand(), player, false)
			? InteractionResult.sidedSuccess(context.getLevel().isClientSide) : InteractionResult.FAIL;
	}

	/** Works out where a backpack placed by clicking this block face would go, or null if it can't be placed there. */
	@Nullable
	public static BlockPos placementPos(Level level, BlockPos pos, Direction face) {
		BlockState state = level.getBlockState(pos);
		// If the block is replaceable, keep the placing position
		// the same but check the block below for a solid top.
		if (state.canBeReplaced()) {
			BlockPos below = pos.below();
			if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) return null;
		}
		// Otherwise make sure the top side is used, and
		// change the placing position to the block above.
		else if (face == Direction.UP) pos = pos.above();
		else return null;

		// Don't place in liquids (1.12.2 RLCraft Edition: SimpleDifficulty compat).
		if (!level.getFluidState(pos).isEmpty()) return null;
		return pos;
	}

	/** In creative, right clicking a mob that can wear backpacks makes it wear the held one. */
	@Override
	public InteractionResult interactLivingEntity(ItemStack stack, Player player,
	                                              LivingEntity target, InteractionHand hand) {
		// Check for the capability itself: a mob added to the entity list by a config reload while it
		// already existed is listed (canEntityWearBackpacks) but never got the capability.
		if (player.level().isClientSide || !player.isCreative() ||
		    (BackpackHelper.getBackpackCapability(target) == null) ||
		    (target instanceof Player)) return InteractionResult.PASS;

		// If the target entity is already wearing a backpack, call onFaultyRemoval, which
		// drops the backpack's items, and drop the old backpack itself too (it's replaced below).
		IBackpack backpack = BackpackHelper.getBackpack(target);
		if (backpack != null) {
			ItemStack old = backpack.getStack();
			backpack.getBackpackType().onFaultyRemoval(target, backpack);
			WorldUtils.dropStackFromEntity(target, old, 4.0F);
		}

		stack = stack.split(1);
		IBackpackData data = BackpackHelper.getBackpackType(stack).createBackpackData(stack);
		BackpackHelper.setEquippedBackpack(target, stack, data);
		return InteractionResult.SUCCESS;
	}

	// IBackpackType implementation

	@Override
	public void onSpawnedWith(LivingEntity entity, IBackpack backpack, String lootTable) {
		// Set backpack's loot table.
		IBackpackData data = backpack.getData();
		if ((lootTable != null) && (data instanceof BackpackDataItems dataItems))
			dataItems.setLootTable(lootTable, entity.getRandom().nextLong());
	}

	@Override
	public void onEquip(LivingEntity entity, BlockEntity blockEntity, IBackpack backpack) {  }

	@Override
	public void onUnequip(LivingEntity entity, BlockEntity blockEntity, IBackpack backpack) {  }

	@Override
	public void onPlacedInteract(Player player, BlockEntity blockEntity, IBackpack backpack) {
		if (player.level().isClientSide) return;
		openContainer(player, backpack, p -> p.isAlive()
			&& !blockEntity.isRemoved()
			&& (p.level().getBlockEntity(blockEntity.getBlockPos()) == blockEntity)
			&& (p.distanceToSqr(blockEntity.getBlockPos().getCenter()) <= 64));
	}

	@Override
	public void onEquippedInteract(Player player, LivingEntity target, IBackpack backpack) {
		if (player.level().isClientSide) return;
		// The capability stays the same object when the backpack is swapped, so also check that it
		// still holds the contents this screen opened; otherwise the screen would keep showing (and
		// handing out) the old backpack's items after they were dropped.
		IBackpackData opened = backpack.getData();
		openContainer(player, backpack, p -> (backpack.getData() == opened)
			&& BackpackHelper.canInteractWithEquippedBackpack(p, target));
	}

	/** Opens the backpack screen for a player. */
	private static void openContainer(Player player, IBackpack backpack,
	                                  Predicate<Player> stillValid) {
		if (!(player instanceof ServerPlayer serverPlayer)) return;
		if (!(backpack.getData() instanceof BackpackDataItems data)) return;
		BackpackSize size = data.getSize();
		NetworkHooks.openScreen(serverPlayer,
			new SimpleMenuProvider(
				(id, inventory, p) -> new ContainerBackpack(id, inventory, backpack, stillValid),
				ContainerBackpack.getTitle(backpack.getStack())),
			buffer -> ContainerBackpack.writeClientData(buffer, size));
	}

	@Override
	public void onEquippedTick(LivingEntity entity, IBackpack backpack) {  }

	@Override
	public void onDeath(LivingEntity entity, IBackpack backpack) {
		if (!(backpack.getData() instanceof BackpackDataItems dataItems)) return;
		// takeAllItems empties the slots, so the dropped stacks aren't shared with a screen still open
		// on this backpack; unrolled loot is rolled where the entity is, not at (0,0,0).
		WorldUtils.dropStacksFromEntity(entity, dataItems.takeAllItems(entity.level(), entity.position()), 4.0F);
	}

	@Override
	public void onEquippedBroken(LivingEntity entity, IBackpack backpack)
		{ onDeath(entity, backpack); }

	@Override
	public void onFaultyRemoval(LivingEntity entity, IBackpack backpack)
		{ onDeath(entity, backpack); }

	@Override
	public void onBlockBreak(BlockEntity blockEntity, IBackpack backpack) {
		if (!(backpack.getData() instanceof BackpackDataItems dataItems)) return;
		// Same as onDeath: take the stacks out of the slots, and roll unrolled loot at the block.
		WorldUtils.dropStacksFromBlock(blockEntity.getLevel(), blockEntity.getBlockPos(),
			dataItems.takeAllItems(blockEntity.getLevel(), Vec3.atCenterOf(blockEntity.getBlockPos())));
	}

	@Override
	public IBackpackData createBackpackData(ItemStack stack) {
		BackpackSize size = ModConfig.getBackpackSize();

		// Custom size can be specified in stack's NBT data.
		Tag customSize = getCustomSizeTag(stack);
		if (customSize != null)
			try { size = BackpackSize.parse(customSize); }
			catch (Exception ex) { WearableBackpacks.LOG.error(
				"Error trying to read backpack size from custom size NBT tag.", ex); }

		return new BackpackDataItems(size);
	}

}
