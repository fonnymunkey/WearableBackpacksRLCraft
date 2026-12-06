package net.mcft.copy.backpacks.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.client.model.data.ModelData;

import net.mcft.copy.backpacks.entity.EntityFallingBackpack;
import net.mcft.copy.backpacks.WearableBackpacks;
import net.mcft.copy.backpacks.api.BackpackHelper;
import net.mcft.copy.backpacks.api.BackpackRegistry;
import net.mcft.copy.backpacks.api.BackpackRegistry.BackpackEntityEntry;
import net.mcft.copy.backpacks.api.BackpackRegistry.RenderOptions;
import net.mcft.copy.backpacks.api.IBackpack;
import net.mcft.copy.backpacks.api.IBackpackType;
import net.mcft.copy.backpacks.block.entity.TileEntityBackpack;
import net.mcft.copy.backpacks.compat.CuriosCompat;
import net.mcft.copy.backpacks.config.ModConfig;
import net.mcft.copy.backpacks.item.ItemBackpack;
import net.mcft.copy.backpacks.misc.BackpackCapability;

/** Draws backpacks: placed down (block entity renderer) and worn (a layer on entity renderers).
 *  Both draw the same three block models: the body, the lid ("top", which swings open)
 *  and, when placed, the straps. */
public final class RendererBackpack {

	private RendererBackpack() {  }

	public static final ResourceLocation MODEL_BACKPACK        = new ResourceLocation(WearableBackpacks.MOD_ID, "block/backpack");
	public static final ResourceLocation MODEL_BACKPACK_TOP    = new ResourceLocation(WearableBackpacks.MOD_ID, "block/backpack_top");
	public static final ResourceLocation MODEL_BACKPACK_STRAPS = new ResourceLocation(WearableBackpacks.MOD_ID, "block/backpack_straps");

	// Filled after models bake (see onModelsBaked).
	private static List<BakedQuad> _body = List.of(), _top = List.of(), _straps = List.of();
	// Same, without the untinted "overlay" quads (the enchantment glint is drawn on these).
	private static List<BakedQuad> _bodyGlint = List.of(), _topGlint = List.of();
	/** The bounds of the backpack model (body + lid), in block units. */
	private static AABB _box = new AABB(3 / 16.0, 0, 5 / 16.0, 13 / 16.0, 12 / 16.0, 12 / 16.0);

	/** Grabs the baked backpack models and works out their bounds. */
	public static void onModelsBaked(Map<ResourceLocation, BakedModel> models) {
		_body   = quadsOf(models.get(MODEL_BACKPACK));
		_top    = quadsOf(models.get(MODEL_BACKPACK_TOP));
		_straps = quadsOf(models.get(MODEL_BACKPACK_STRAPS));
		_bodyGlint = withoutOverlay(_body);
		_topGlint  = withoutOverlay(_top);
		if (!_body.isEmpty()) _box = boundsOf(_body, _top);
	}

	/** All quads of a model, from every side. */
	private static List<BakedQuad> quadsOf(BakedModel model) {
		List<BakedQuad> quads = new ArrayList<>();
		if (model == null) return quads;
		RandomSource rnd = RandomSource.create(42);
		for (Direction side : Direction.values())
			quads.addAll(model.getQuads(null, side, rnd, ModelData.EMPTY, null));
		quads.addAll(model.getQuads(null, null, rnd, ModelData.EMPTY, null));
		return quads;
	}

	/** Removes the quads using the overlay texture (1.12.2: BakedModelDefaultTexture). */
	private static List<BakedQuad> withoutOverlay(List<BakedQuad> quads) {
		return quads.stream().filter(q -> !q.getSprite().contents().name().getPath().contains("overlay")).toList();
	}

	/** Bounds of the quads' vertices (positions are the first 3 floats of each 8-int BLOCK vertex). */
	@SafeVarargs
	private static AABB boundsOf(List<BakedQuad>... quadLists) {
		float minX = 1, minY = 1, minZ = 1, maxX = 0, maxY = 0, maxZ = 0;
		for (List<BakedQuad> quads : quadLists)
			for (BakedQuad quad : quads) {
				int[] data = quad.getVertices();
				int stride = data.length / 4;
				for (int v = 0; v < 4; v++) {
					float x = Float.intBitsToFloat(data[v * stride]);
					float y = Float.intBitsToFloat(data[v * stride + 1]);
					float z = Float.intBitsToFloat(data[v * stride + 2]);
					minX = Math.min(minX, x); maxX = Math.max(maxX, x);
					minY = Math.min(minY, y); maxY = Math.max(maxY, y);
					minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
				}
			}
		return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
	}


	/** Draws a backpack with its model origin at the current pose origin. */
	private static void renderBackpack(IBackpack backpack, float partialTicks, boolean renderStraps,
	                                   PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
		float lidAngle = 0.0F;
		IBackpackType type = backpack.getBackpackType();
		if (type != null) lidAngle = type.getLidAngle(backpack.getLidTicks(), backpack.getPrevLidTicks(), partialTicks);
		renderStack(backpack.getStack(), lidAngle, renderStraps, pose, buffers, light, overlay);
	}

	/** Draws a backpack item stack (its color and glint) with the lid opened by lidAngle degrees. */
	private static void renderStack(ItemStack stack, float lidAngle, boolean renderStraps,
	                                PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
		int color = (stack.getItem() instanceof DyeableLeatherItem dyeable) ? dyeable.getColor(stack) : ItemBackpack.DEFAULT_COLOR;
		float r = (color >> 16 & 0xFF) / 255.0F;
		float g = (color >> 8 & 0xFF) / 255.0F;
		float b = (color & 0xFF) / 255.0F;

		VertexConsumer consumer = buffers.getBuffer(Sheets.cutoutBlockSheet());
		renderModel(pose, consumer, _body, renderStraps ? _straps : List.of(), _top, lidAngle, r, g, b, light, overlay);

		// Enchantment glint, drawn over the parts without the overlay texture.
		if (stack.hasFoil() && (ModConfig.enchantEffectOpacity() > 0)) {
			VertexConsumer glint = buffers.getBuffer(RenderType.entityGlintDirect());
			renderModel(pose, glint, _bodyGlint, List.of(), _topGlint, lidAngle, 1, 1, 1, light, overlay);
		}
	}

	/** Draws the body (and straps) as-is and the lid rotated open by lidAngle degrees. */
	private static void renderModel(PoseStack pose, VertexConsumer consumer,
	                                List<BakedQuad> body, List<BakedQuad> straps, List<BakedQuad> top,
	                                float lidAngle, float r, float g, float b, int light, int overlay) {
		renderQuads(pose, consumer, body, r, g, b, light, overlay);
		renderQuads(pose, consumer, straps, r, g, b, light, overlay);

		// The lid's hinge (1.12.2 FIXME: allow a custom lid position).
		float lidYOffset = 9 / 16.0F;
		float lidZOffset = 5 / 16.0F;
		pose.pushPose();
		pose.translate(0.0F, lidYOffset, lidZOffset);
		pose.mulPose(Axis.XN.rotationDegrees(lidAngle));
		pose.translate(0.0F, -lidYOffset, -lidZOffset);
		renderQuads(pose, consumer, top, r, g, b, light, overlay);
		pose.popPose();
	}

	/** Draws quads, tinting the ones marked with a tint index (the dyeable parts). */
	private static void renderQuads(PoseStack pose, VertexConsumer consumer, List<BakedQuad> quads,
	                                float r, float g, float b, int light, int overlay) {
		PoseStack.Pose last = pose.last();
		for (BakedQuad quad : quads) {
			if (quad.isTinted()) consumer.putBulkData(last, quad, r, g, b, light, overlay);
			else consumer.putBulkData(last, quad, 1.0F, 1.0F, 1.0F, light, overlay);
		}
	}


	/** Draws placed backpacks. */
	public static class BlockEntity implements BlockEntityRenderer<TileEntityBackpack> {

		public BlockEntity(BlockEntityRendererProvider.Context context) {  }

		@Override
		public void render(TileEntityBackpack entity, float partialTicks, PoseStack pose,
		                   MultiBufferSource buffers, int light, int overlay) {
			IBackpack backpack = BackpackHelper.getBackpack(entity);
			if ((backpack == null) || backpack.getStack().isEmpty()) return;
			float angle = entity.getFacing().toYRot();

			pose.pushPose();
			pose.translate(0.5, 0.5, 0.5);
			pose.mulPose(Axis.YN.rotationDegrees(angle));
			pose.translate(-0.5, -0.5, -0.5);
			renderBackpack(backpack, partialTicks, true, pose, buffers, light, overlay);
			pose.popPose();
		}

	}


	/** Draws falling backpacks: the placed backpack's model, closed, turned the way it will face. */
	public static class Falling extends EntityRenderer<EntityFallingBackpack> {

		public Falling(EntityRendererProvider.Context context) { super(context); shadowRadius = 0.3F; }

		@Override
		public void render(EntityFallingBackpack entity, float yaw, float partialTicks, PoseStack pose,
		                   MultiBufferSource buffers, int light) {
			ItemStack stack = entity.getStack();
			if (stack.isEmpty()) return;
			pose.pushPose();
			// Entity origin is its bottom center; the block model's is its corner.
			pose.mulPose(Axis.YN.rotationDegrees(entity.getYRot()));
			pose.translate(-0.5, 0, -0.5);
			renderStack(stack, 0.0F, true, pose, buffers, light, OverlayTexture.NO_OVERLAY);
			pose.popPose();
			super.render(entity, yaw, partialTicks, pose, buffers, light);
		}

		@Override
		public ResourceLocation getTextureLocation(EntityFallingBackpack entity) { return TextureAtlas.LOCATION_BLOCKS; }

	}


	/** Draws equipped backpacks on players and mobs. Added to every living entity renderer;
	 *  it only draws something for entities that are wearing a backpack. */
	public static class Layer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {

		public Layer(RenderLayerParent<T, M> parent) { super(parent); }

		@Override
		public void render(PoseStack pose, MultiBufferSource buffers, int light, T entity,
		                   float limbSwing, float limbSwingAmount, float partialTicks,
		                   float ageInTicks, float netHeadYaw, float headPitch) {
			if (entity.isInvisible()) return;
			IBackpack backpack = BackpackHelper.getBackpack(entity);
			if (backpack == null) return;
			BackpackEntityEntry entry = BackpackRegistry.getEntityEntry(entity);
			RenderOptions renderOptions = (entry != null) ? entry.renderOptions : null;
			if (renderOptions == null) return;
			// Respect the Curios "hide this slot" toggle for backpacks in the back slot.
			if ((entity instanceof Player player) && (backpack instanceof BackpackCapability cap)
			    && cap.stack.isEmpty() && !CuriosCompat.isBackpackSlotVisible(player)) return;

			pose.pushPose();

			if (entity.isBaby()) {
				pose.scale(0.5F, 0.5F, 0.5F);
				pose.translate(0.0F, 1.5F, 0.0F);
			}

			if (getParentModel() instanceof HumanoidModel<?> humanoid) {
				// Follow the body (this also handles the crouching tilt and offset).
				humanoid.body.translateAndRotate(pose);
			} else {
				// Fallback for non-humanoid models.
				// Make backpack swing with body as entities swing their arms.
				float swingProgress = entity.getAttackAnim(partialTicks);
				float swingAngle = Mth.sin(Mth.sqrt(swingProgress) * ((float)Math.PI * 2.0F)) * 0.2F;
				if ((entity.swingingArm == InteractionHand.OFF_HAND) ^ (entity.getMainArm() == HumanoidArm.LEFT))
					swingAngle *= -1;
				if (swingAngle != 0) pose.mulPose(Axis.YP.rotation(swingAngle));
				// Rotate backpack if entity is sneaking.
				if (entity.isCrouching()) {
					pose.translate(0.0F, 0.2F, 0.0F);
					pose.mulPose(Axis.XP.rotationDegrees(90.0F / (float)Math.PI));
				}
			}

			// Move the backpack onto the back. Same transform as 1.12.2 (model pixel = 1/16).
			float scale = (float)renderOptions.scale;
			pose.scale(scale, scale, scale);
			pose.translate(8.0F / 16, renderOptions.y / 16, renderOptions.z / 16);
			pose.mulPose(Axis.ZP.rotationDegrees(180.0F));
			pose.mulPose(Axis.XP.rotationDegrees((float)renderOptions.rotate));
			pose.translate(0, -_box.maxY, -_box.minZ);

			renderBackpack(backpack, partialTicks, false, pose, buffers, light, OverlayTexture.NO_OVERLAY);

			pose.popPose();
		}

	}

}
