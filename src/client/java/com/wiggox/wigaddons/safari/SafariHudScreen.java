package com.wiggox.wigaddons.safari;

import com.wiggox.wigaddons.gui.WigGui;
import com.wiggox.wigaddons.ui.Round;
import com.wiggox.wigaddons.ui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Drag the Critter Safari's checklist and contest timer where you want them. Esc to finish. */
public final class SafariHudScreen extends Screen {
	private int[] checklist = {0, 0, 0, 0};
	private int[] timer = {0, 0, 0, 0};
	/** Which box is being dragged: 0 none, 1 the checklist, 2 the timer. */
	private int dragging;
	private double grabX;
	private double grabY;
	private int[] startPosition = {0, 0};

	public SafariHudScreen() {
		super(Component.literal("Move the safari HUD"));
	}

	public static void open() {
		com.wiggox.wigaddons.Compat.setScreen(Minecraft.getInstance(), new SafariHudScreen());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		extractTransparentBackground(graphics);
		checklist = CritterChecklist.preview(graphics, minecraft);
		timer = MiriaTimer.preview(graphics, minecraft);
		frame(graphics, checklist, "Checklist", dragging == 1 || (dragging == 0 && inside(checklist, mouseX, mouseY)));
		frame(graphics, timer, "Contest timer", dragging == 2 || (dragging == 0 && inside(timer, mouseX, mouseY)));
		graphics.centeredText(font, "Drag the boxes to move them. Esc to finish.", width / 2, height - 24, 0xFFFFFFFF);
	}

	private void frame(GuiGraphicsExtractor graphics, int[] box, String label, boolean lit) {
		int pad = 3;
		Round.rbox(graphics, box[0] - pad, box[1] - pad, box[2] + pad * 2, box[3] + pad * 2, 4, 0x33000000, lit ? Theme.ACCENT : 0x88FFFFFF);
		graphics.text(font, label, box[0] - pad, box[1] - pad - 10, lit ? Theme.ACCENT : 0xAAFFFFFF, false);
	}

	private static boolean inside(int[] box, double x, double y) {
		return x >= box[0] - 3 && x < box[0] + box[2] + 3 && y >= box[1] - 3 && y < box[1] + box[3] + 3;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == 0) {
			if (inside(checklist, event.x(), event.y())) {
				dragging = 1;
				startPosition = CritterChecklist.position();
			} else if (inside(timer, event.x(), event.y())) {
				dragging = 2;
				startPosition = MiriaTimer.position();
			}
			if (dragging != 0) {
				grabX = event.x();
				grabY = event.y();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging == 0) {
			return super.mouseDragged(event, dx, dy);
		}
		int moveX = (int) Math.round(event.x() - grabX);
		int moveY = (int) Math.round(event.y() - grabY);
		if (dragging == 1) {
			CritterChecklist.moveTo(Math.max(0, startPosition[0] + moveX), Math.max(0, startPosition[1] + moveY));
		} else {
			MiriaTimer.moveTo(startPosition[0] + moveX, Math.max(0, startPosition[1] + moveY));
		}
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging != 0) {
			dragging = 0;
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public void onClose() {
		WigGui.open("safari");
	}
}
