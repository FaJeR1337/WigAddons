package com.wiggox.wigaddons;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** Development only (-Dwigaddons.smoke=true): opens each settings tab on the title screen and takes a picture of it. */
public final class SmokeTest {
	private static final String[] TABS = {"about", "list", "routes", "hunt", "zealots", "fishing", "jerry", "experimentation", "tablist", "autoclicker", "highlight", "ritual", "safari", "tiny", "hud", "safety"};
	private static int tick;

	private SmokeTest() {
	}

	public static void register() {
		if (Boolean.getBoolean("wigaddons.smoke")) {
			ClientTickEvents.END_CLIENT_TICK.register(SmokeTest::tick);
		}
	}

	private static void tick(Minecraft mc) {
		tick++;
		String only = System.getProperty("wigaddons.smoke.tab");
		int start = 200;
		int each = 50;
		if (tick < start) {
			return;
		}
		int step = (tick - start) / each;
		int inStep = (tick - start) % each;
		if (step >= TABS.length + 2) {
			mc.stop();
			return;
		}
		String tab = step < TABS.length ? (only != null ? only : TABS[step]) : step == TABS.length ? "safarihud" : "hudpos";
		if (only != null && step > 0) {
			mc.stop();
			return;
		}
		if (inStep == 0 && step == TABS.length) {
			com.wiggox.wigaddons.safari.SafariHudScreen.open();
		} else if (inStep == 0 && step == TABS.length + 1) {
			com.wiggox.wigaddons.HudPositionScreen.open();
		} else if (inStep == 0) {
			if (tab.equals("highlight") && WigState.config.mobHighlightNames.isEmpty()) {
				WigState.config.mobHighlightNames.addAll(java.util.List.of("Zealot", "Enderman"));
			}
			com.wiggox.wigaddons.gui.WigGui.open(tab);
			if (Boolean.getBoolean("wigaddons.smoke.expand")) {
				com.wiggox.wigaddons.gui.WigGui.smokeExpand();
			}
		}
		if (inStep == 25) {
			Screenshot.grab(mc.gameDirectory, "smoke-" + tab + ".png", mc.gameRenderer.mainRenderTarget(), 1, c -> {
			});
		}
	}
}
