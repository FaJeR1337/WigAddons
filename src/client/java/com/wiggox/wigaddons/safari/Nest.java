package com.wiggox.wigaddons.safari;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Highlights a fixed set of bee_nest blocks in the Forest quadrant, in
 * yellow, checking their real block state every 2 seconds (like Walls, but
 * without any grace period or chat trigger, since this is a plain direct
 * world-state check with no entity/network timing to account for). A nest
 * is cleared the instant it's punched or interacted with, and is then
 * excluded from further scans until you next enter Critter Safari after
 * being outside it, at which point every nest becomes highlightable again
 * for the new run.
 */
public final class Nest {

	private static final String MOD_ID = "sparklingsafari";

	// The known bee_nest positions to highlight.
	private static final List<BlockPos> NEST_POSITIONS = List.of(
			new BlockPos(18, 114, 79),
			new BlockPos(16, 114, 87),
			new BlockPos(-17, 68, 41),
			new BlockPos(-22, 68, 39),
			new BlockPos(25, 70, 41),
			new BlockPos(23, 70, 46),
			new BlockPos(-1, 81, 60),
			new BlockPos(-9, 81, 58),
			new BlockPos(-13, 103, 21),
			new BlockPos(-11, 103, 13),
			new BlockPos(15, 88, 31),
			new BlockPos(20, 88, 33),
			new BlockPos(-1, 84, 9)
	);

	private static final int SCAN_INTERVAL_TICKS = 40; // 2 seconds at 20 ticks/sec

	// Currently confirmed as still a bee_nest and not yet interacted with.
	private static final Set<BlockPos> confirmed = new HashSet<>();
	// Excluded once punched/interacted with, until the next fresh entry into the area.
	private static final Set<BlockPos> used = new HashSet<>();
	private static int ticks;
	private static volatile boolean enabled = ModConfig.INSTANCE.nestEnabled;

	/** Sets the feature from the settings screen (the config is saved there). */
	public static void setEnabled(boolean value) {
		enabled = value;
	}
	private static boolean wasInArea = false;

	private Nest() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
		LevelRenderEvents.BEFORE_GIZMOS.register(Nest::render);

		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
			markUsed(pos);
			return InteractionResult.PASS;
		});

		UseBlockCallback.EVENT.register((player, level, hand, hitResult) -> {
			markUsed(hitResult.getBlockPos());
			return InteractionResult.PASS;
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommands.literal("safari")
						.then(ClientCommands.literal("nest").executes(context -> {
							toggle(context.getSource());
							return 1;
						}))));
	}

	private static void markUsed(BlockPos pos) {
		if (NEST_POSITIONS.contains(pos)) {
			used.add(pos);
			confirmed.remove(pos);
		}
	}

	private static void toggle(FabricClientCommandSource source) {
		enabled = !enabled;
		if (!enabled) {
			confirmed.clear();
		}
		ModConfig.INSTANCE.nestEnabled = enabled;
		ModConfig.INSTANCE.save();
		Component status = Component.literal("Nest highlighting: " + (enabled ? "ON" : "OFF"))
				.withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED);
		source.sendFeedback(status);
	}

	private static void tick() {
		boolean inArea = SparklingSafariClient.isInTargetArea();
		if (inArea && !wasInArea) {
			// Just entered after being outside - forget which nests were
			// used, so a fresh run starts with all of them highlightable again.
			used.clear();
			confirmed.clear();
		}
		wasInArea = inArea;

		if (!enabled) {
			return;
		}

		if (++ticks < SCAN_INTERVAL_TICKS) {
			return;
		}
		ticks = 0;

		scanForNests();
	}

	private static void scanForNests() {
		if (!SparklingSafariClient.isInTargetArea()) {
			confirmed.clear();
			return;
		}

		Minecraft client = Minecraft.getInstance();
		ClientLevel level = client.level;
		if (level == null || client.player == null) {
			return;
		}

		Quadrants.Quadrant quadrant = Quadrants.of(client.player.getX(), client.player.getZ());
		if (quadrant != Quadrants.Quadrant.FOREST) {
			confirmed.clear();
			return;
		}

		for (BlockPos pos : NEST_POSITIONS) {
			if (used.contains(pos)) {
				continue;
			}
			if (level.getBlockState(pos).is(Blocks.BEE_NEST)) {
				confirmed.add(pos);
			} else {
				confirmed.remove(pos);
			}
		}
	}

	// --- Rendering ---

	private static final float MAX_DISTANCE = 128.0f;
	private static final int COLOR = 0xD9FFE61A;

	private static void render(LevelRenderContext context) {
		if (!enabled || confirmed.isEmpty()) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return;
		}
		Vec3 eye = client.player.getEyePosition();
		try {
			for (BlockPos pos : confirmed) {
				if (Vec3.atCenterOf(pos).distanceToSqr(eye) > MAX_DISTANCE * MAX_DISTANCE) {
					continue;
				}
				Gizmos.cuboid(pos, GizmoStyle.stroke(COLOR, 3.0f)).setAlwaysOnTop();
			}
		} catch (IllegalStateException e) {
			// no gizmo collector at this point of the frame
		}
	}
}
