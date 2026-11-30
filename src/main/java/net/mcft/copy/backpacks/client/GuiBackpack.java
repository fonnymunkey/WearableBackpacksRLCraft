package net.mcft.copy.backpacks.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

import net.mcft.copy.backpacks.WearableBackpacks;
import net.mcft.copy.backpacks.container.ContainerBackpack;

/** The backpack screen. Pieces it together from a 512x512 texture so it fits
 *  any backpack size from 1x1 to 17x6, exactly like the 1.12.2 mod. */
public class GuiBackpack extends AbstractContainerScreen<ContainerBackpack> {

	private static final ResourceLocation CONTAINER_TEX =
		new ResourceLocation(WearableBackpacks.MOD_ID, "textures/gui/backpack.png");
	private static final int TEX_SIZE = 512;

	public GuiBackpack(ContainerBackpack container, Inventory inventory, Component title) {
		super(container, inventory, title);
		imageWidth  = container.getWidth();
		imageHeight = container.getHeight();
		// Label positions (1.12.2: drawGuiContainerForegroundLayer).
		titleLabelX = container.getBorderSide() + 1;
		titleLabelY = 6;
		inventoryLabelX = container.getPlayerInvXOffset() + 1;
		inventoryLabelY = container.getBorderTop() + container.getContainerInvHeight() + 3;
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, partialTicks);
		renderTooltip(graphics, mouseX, mouseY);
	}

	/** Draws part of the texture (u, v and sizes in texture pixels). */
	private static void drawQuad(GuiGraphics graphics, int x, int y, int u, int v, int w, int h) {
		if ((w <= 0) || (h <= 0)) return;
		graphics.blit(CONTAINER_TEX, x, y, u, v, w, h, TEX_SIZE, TEX_SIZE);
	}

	@Override
	protected void renderBg(GuiGraphics graphics, float partialTicks, int mouseX, int mouseY) {
		ContainerBackpack c = menu;

		int x = leftPos;
		int y = topPos;

		int b = c.getBorderSide();
		int bTop = c.getBorderTop();
		int bBot = c.getBorderBottom();
		int w = imageWidth - b * 2;
		int h = c.getContainerInvHeight();
		int pw = c.getPlayerInvWidth();
		int ph = c.getPlayerInvHeight();
		int maxw = c.getMaxColumns() * 18;
		int maxh = c.getMaxRows() * 18;
		int bufi = c.getBufferInventory();

		int x1 = x;
		int x2 = x + b;
		int x3 = x + imageWidth - b;
		int px = x + c.getPlayerInvXOffset();

		// Where each piece sits on the texture.
		int tx1 = 4;
		int tx2 = tx1 + b + 2;
		int tx3 = tx2 + maxw + 2;
		int ty = 4;
		int tpx = 2 + b + 2 + (maxw - (pw + b * 2)) / 2 + 2;

		// Top
		drawQuad(graphics, x1, y, tx1, ty, b, bTop);
		drawQuad(graphics, x2, y, tx2, ty, w, bTop);
		drawQuad(graphics, x3, y, tx3, ty, b, bTop);
		y += bTop; ty += bTop + 2;

		// Container background
		drawQuad(graphics, x1, y, tx1, ty, b, h);
		drawQuad(graphics, x2, y, tx2, ty, w, h);
		drawQuad(graphics, x3, y, tx3, ty, b, h);
		// Container slots
		drawQuad(graphics, x + c.getContainerInvXOffset(), y, tx2, 256, c.getContainerInvWidth(), h);
		y += h; ty += maxh + 2;

		// Space between container and player inventory
		if (c.size.getColumns() > 9) {
			int sw = (w - (pw + b * 2)) / 2;
			drawQuad(graphics, x1, y, tx1 - 2, ty, b, bBot);
			drawQuad(graphics, x2, y, tx1 + b, ty, sw, bBot);
			drawQuad(graphics, px - b, y, tpx, ty, pw + b * 2, bufi);
			drawQuad(graphics, px + pw + b, y, tx3 - sw, ty, sw, bBot);
			drawQuad(graphics, x3, y, tx3 + 2, ty, b, bBot);
		}
		ty += bufi + 2;
		if (c.size.getColumns() <= 9)
			drawQuad(graphics, x, y, tpx, ty, pw + b * 2, bufi);
		y += bufi; ty += bufi + 2;

		// Player inventory
		drawQuad(graphics, px - b, y, tpx, ty, pw + b * 2, ph + bBot);
	}

}
