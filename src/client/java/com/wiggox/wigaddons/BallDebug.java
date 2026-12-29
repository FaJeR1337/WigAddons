package com.wiggox.wigaddons;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * Dev tool for the beach ball script: /wig ball debug watches the entities near you for 8 seconds and prints the ones that
 * move (type, name, offset from you, what they hold) plus every action bar line, so the ball can be told apart.
 */
public final class BallDebug {
	private static final int TICKS = 160;
	private static int left;
	private static final Map<Integer, Vec3> last = new HashMap<>();

	private BallDebug() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(BallDebug::tick);
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			String text = message.getString();
			if (left > 0 && overlay && !text.startsWith("[WigAddons]")) {
				Chat.info("bar: " + text);
			}
		});
	}

	public static int start() {
		left = TICKS;
		last.clear();
		Chat.info("Ball debug: watching nearby moving things for 8 seconds. Use a ball now.");
		return 1;
	}

	private static void tick(Minecraft mc) {
		if (left <= 0 || mc.level == null || mc.player == null) {
			return;
		}
		left--;
		if (left % 4 == 0) {
			for (Entity entity : mc.level.getEntities((Entity) null, mc.player.getBoundingBox().inflate(8))) {
				if (entity == mc.player || entity instanceof Player) {
					continue;
				}
				Vec3 now = entity.position();
				Vec3 before = last.put(entity.getId(), now);
				if (before == null || before.distanceToSqr(now) < 1.0E-4) {
					continue;
				}
				String held = "";
				if (entity instanceof ArmorStand stand) {
					held = " head=" + stand.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD)
						+ " mainhand=" + stand.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND)
						+ " offhand=" + stand.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND);
				} else if (entity instanceof ItemEntity item) {
					held = " item=" + item.getItem();
				} else if (entity instanceof Display.ItemDisplay display) {
					held = " display=" + display.getSlot(0).get();
				}
				String name = entity.getCustomName() != null ? entity.getCustomName().getString() : "";
				Vec3 rel = now.subtract(mc.player.position());
				Chat.info(String.format("%s #%d dx=%.2f dy=%.2f dz=%.2f %s%s", entity.getType().builtInRegistryHolder().key().identifier().getPath(),
					entity.getId(), rel.x, rel.y, rel.z, name.isEmpty() ? "" : "name=\"" + name + "\" ", held));
			}
		}
		if (left == 0) {
			Chat.info("Ball debug done.");
		}
	}
}
