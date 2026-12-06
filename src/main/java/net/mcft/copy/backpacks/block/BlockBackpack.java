package net.mcft.copy.backpacks.block;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import net.mcft.copy.backpacks.BackpacksContent;
import net.mcft.copy.backpacks.api.BackpackHelper;
import net.mcft.copy.backpacks.api.IBackpack;
import net.mcft.copy.backpacks.block.entity.TileEntityBackpack;
import net.mcft.copy.backpacks.client.ClientUtils;
import net.mcft.copy.backpacks.misc.util.WorldUtils;

/** A placed backpack. The block itself is invisible; TileEntityBackpack holds
 *  the backpack and its renderer draws it (with the opening lid). */
public class BlockBackpack extends BaseEntityBlock implements SimpleWaterloggedBlock {

	/** Which way the backpack faces. 1.12.2 kept this on the tile entity; here it's a block state. */
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	/** Whether the backpack sits in a water source (like a waterlogged chest). 1.12.2 couldn't do this,
	 *  so a backpack placed in water on death deleted the water block; now the water stays around it,
	 *  and when the backpack is broken or picked up, the water source is left behind. */
	public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

	/** Number of ticks a backpack will be resistant
	 *  to explosions for after being placed on death. */
	public static final int EXPLOSION_RESIST_TICKS = 10;

	// 12 x 13 x 10 pixels, rotated to match the facing.
	private static final VoxelShape SHAPE_Z = Block.box(2, 0, 3, 14, 13, 13);
	private static final VoxelShape SHAPE_X = Block.box(3, 0, 2, 13, 13, 14);

	public BlockBackpack() {
		super(BlockBehaviour.Properties.of()
			.mapColor(MapColor.WOOL)
			.strength(1.5F)
			.sound(SoundType.SNOW)
			.noOcclusion()
			.pushReaction(PushReaction.BLOCK));
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(WATERLOGGED, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, WATERLOGGED);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection())
			.setValue(WATERLOGGED, context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER);
	}

	/** A waterlogged backpack holds a water source (same as vanilla's waterloggable blocks). */
	@Override
	public FluidState getFluidState(BlockState state) {
		return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
	}

	/** Lets the water in a waterlogged backpack flow into neighbours that change (same as vanilla). */
	@Override
	public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
	                              LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
		if (state.getValue(WATERLOGGED))
			level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
		return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new TileEntityBackpack(pos, state);
	}

	@Nullable
	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return createTickerHelper(type, BackpacksContent.BACKPACK_BLOCK_ENTITY.get(),
			level.isClientSide ? TileEntityBackpack::clientTick : TileEntityBackpack::serverTick);
	}

	// Block properties

	/** Drawn by the block entity renderer instead of as part of the chunk. */
	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return (state.getValue(FACING).getAxis() == Direction.Axis.Z) ? SHAPE_Z : SHAPE_X;
	}

	/** Backpacks mine twice as fast as their hardness says (1.12.2 RLCraft Edition, since sneak-breaking no longer speeds it up). */
	@Override
	public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
		return super.getDestroyProgress(state, player, level, pos) * 2;
	}

	// Block methods / events

	@Override
	public ItemStack getCloneItemStack(BlockState state, HitResult target, BlockGetter level, BlockPos pos, Player player) {
		IBackpack backpack = BackpackHelper.getBackpack(level.getBlockEntity(pos));
		return ((backpack != null) && !backpack.getStack().isEmpty())
			? backpack.getStack().copy()
			: new ItemStack(BackpacksContent.BACKPACK.get());
	}

	/** Shows a help message if the local player tries to equip a backpack when it's not possible. */
	@Override
	public void attack(BlockState state, Level level, BlockPos pos, Player player) {
		if (level.isClientSide && player.isShiftKeyDown() && !BackpackHelper.canEquipBackpack(player))
			ClientUtils.showCantEquipMessage(player);
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
	                             InteractionHand hand, BlockHitResult hit) {
		if (level.isClientSide) return InteractionResult.SUCCESS;
		BlockEntity entity = level.getBlockEntity(pos);
		IBackpack backpack = BackpackHelper.getBackpack(entity);
		if ((backpack != null) && (backpack.getBackpackType() != null))
			backpack.getBackpackType().onPlacedInteract(player, entity, backpack);
		return InteractionResult.CONSUME;
	}

	// Equipping / block breaking / drops related

	/** Breaking the backpack while sneaking puts it on, if the player can wear it right now. */
	@Override
	public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide && player.isShiftKeyDown() && BackpackHelper.canEquipBackpack(player))
			BackpackHelper.equipBackpack(player, level.getBlockEntity(pos));
		super.playerWillDestroy(level, pos, state, player);
	}

	/** When the block goes away for any reason (broken, exploded, replaced), drops the
	 *  backpack and its contents - unless it was just equipped, which emptied it. */
	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
		if (!state.is(newState.getBlock())) dropBackpack(level, pos, level.getBlockEntity(pos));
		super.onRemove(state, level, pos, newState, isMoving);
	}

	protected void dropBackpack(Level level, BlockPos pos, BlockEntity entity) {
		// While Forge undoes a cancelled placement it puts the item back in the player's hand itself,
		// then removes the block again; dropping here too would duplicate the backpack.
		// (Vanilla's Block.popResource skips drops during restoringBlockSnapshots the same way.)
		if (level.isClientSide || level.restoringBlockSnapshots) return;
		IBackpack backpack = BackpackHelper.getBackpack(entity);
		if ((backpack != null) && (backpack.getBackpackType() != null) && !backpack.getStack().isEmpty()) {
			// This drops the contents of a normal backpack.
			backpack.getBackpackType().onBlockBreak(entity, backpack);
			// This drops the backpack itself.
			WorldUtils.dropStackFromBlock(level, pos, backpack.getStack());
			backpack.setStack(ItemStack.EMPTY);
			backpack.setData(null);
		}
	}

	/** A backpack placed on death can't be blown up in its first few ticks
	 *  (it ages from -EXPLOSION_RESIST_TICKS), so the explosion that killed its owner doesn't destroy it. */
	protected boolean preventExplosionDestroy(Level level, BlockPos pos) {
		return (level.getBlockEntity(pos) instanceof TileEntityBackpack backpack) && (backpack.getAge() < 0);
	}

	@Override
	public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
		if (preventExplosionDestroy(level, pos)) return;
		super.onBlockExploded(state, level, pos, explosion);
	}

	@Override
	public boolean canDropFromExplosion(BlockState state, BlockGetter level, BlockPos pos, Explosion explosion) {
		// The backpack drops itself in onRemove; the loot table is empty anyway.
		return false;
	}

	@Override
	public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return true;
	}

}
