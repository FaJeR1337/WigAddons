package com.wiggox.wigaddons.safari;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Finds "Mounds" in Critter Safari - marked by an item-display player head
 * using a specific, fixed skin (confirmed via /sparkling mounds's reflective
 * dump: profile id 0c15c4e6-4c44-3139-909e-290eb46c8863). Draws a
 * see-through-walls box on the block, same approach as FloorDrops.
 *
 * Matching by the profile's UUID rather than decoding the base64 texture
 * property at runtime - simpler, and typed compile-time access to
 * ResolvableProfile's internals proved unreliable (three wrong guesses in a
 * row for its real accessor names), so this reuses the same reflective
 * field/method walk that successfully pulled the UUID out in the debug tool.
 */
public final class Mounds {

	private static final String MOD_ID = "sparklingsafari";
	private static final UUID MOUND_HEAD_ID = UUID.fromString("0c15c4e6-4c44-3139-909e-290eb46c8863");

	// --- Detection ---

	private static final int SCAN_INTERVAL_TICKS = 20;
	private static final long HOLD_MILLIS = 1_500;

	private static final Map<BlockPos, Long> confirmed = new HashMap<>();
	private static int ticks;
	private static volatile boolean enabled = ModConfig.INSTANCE.moundsEnabled;

	/** Sets the feature from the settings screen (the config is saved there). */
	public static void setEnabled(boolean value) {
		enabled = value;
	}

	// Delay between a mound-destroyed chat message and the rescan it
	// triggers, so the entities have a moment to actually despawn first.
	private static final int DESTROYED_RESCAN_DELAY_TICKS = 5;
	private static int pendingDestroyedRescanTicks;

	private Mounds() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
		LevelRenderEvents.BEFORE_GIZMOS.register(Mounds::render);

		// Clear a mound's highlight the instant its block is hit.
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
			confirmed.remove(pos);
			return InteractionResult.PASS;
		});

		// Hypixel announces a mound's destruction in chat (with or without a
		// Rockmite inside) - rescan shortly after to refresh the boxes
		// instead of waiting out the normal periodic scan.
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!enabled) {
				return;
			}
			String text = message.getString();
			if (text.contains("The mound falls apart") || text.contains("The mound fell apart")) {
				pendingDestroyedRescanTicks = DESTROYED_RESCAN_DELAY_TICKS;
			}
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommands.literal("safari")
						.then(ClientCommands.literal("mounds").executes(context -> {
							toggle(context.getSource());
							return 1;
						}))));
	}

	private static void toggle(FabricClientCommandSource source) {
		enabled = !enabled;
		if (!enabled) {
			confirmed.clear();
		}
		ModConfig.INSTANCE.moundsEnabled = enabled;
		ModConfig.INSTANCE.save();
		Component status = Component.literal("Mound highlighting: " + (enabled ? "ON" : "OFF"))
				.withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED);
		source.sendFeedback(status);
	}

	private static void tick() {
		if (!enabled) {
			return;
		}

		if (pendingDestroyedRescanTicks > 0) {
			pendingDestroyedRescanTicks--;
			if (pendingDestroyedRescanTicks == 0) {
				scanForMounds(true);
			}
		}

		if (++ticks < SCAN_INTERVAL_TICKS) {
			return;
		}
		ticks = 0;

		scanForMounds(false);
	}

	/**
	 * @param immediateRemoval if true, any previously-confirmed position not
	 *                         found in this scan is dropped right away (used
	 *                         after a destruction is confirmed via chat)
	 *                         instead of waiting out the normal grace period
	 *                         (used for the routine periodic scan).
	 */
	private static void scanForMounds(boolean immediateRemoval) {
		if (!SparklingSafariClient.isInTargetArea()) {
			confirmed.clear();
			return;
		}

		Minecraft client = Minecraft.getInstance();
		if (client.level == null || client.player == null) {
			return;
		}

		Quadrants.Quadrant playerQuadrant = Quadrants.of(client.player.getX(), client.player.getZ());
		if (playerQuadrant == null) {
			confirmed.clear();
			return;
		}

		Map<BlockPos, Boolean> foundNow = new HashMap<>();
		long now = System.currentTimeMillis();
		for (Entity entity : client.level.entitiesForRendering()) {
			if (!(entity instanceof Display.ItemDisplay display)) {
				continue;
			}
			if (!isMoundHead(display)) {
				continue;
			}
			BlockPos pos = entity.blockPosition();
			if (Quadrants.of(pos.getX(), pos.getZ()) != playerQuadrant) {
				continue;
			}
			if (client.level.getBlockState(pos.below()).isAir()) {
				// Nothing solid underneath - not a real mound to highlight.
				continue;
			}
			foundNow.put(pos, Boolean.TRUE);
			confirmed.put(pos, now);
		}

		if (immediateRemoval) {
			confirmed.keySet().retainAll(foundNow.keySet());
		} else {
			confirmed.values().removeIf(seen -> now - seen > HOLD_MILLIS);
		}
	}

	// Caches the (expensive, reflection-based) mound-head check per entity,
	// since a display's head texture never changes over its lifetime - this
	// was recomputing the full reflective scan on every nearby player head
	// every single second, which was expensive enough to cause a noticeable
	// stall (this is client-side, but a bad enough main-thread stall can
	// delay keep-alive packet handling and show up as increased ping).
	// WeakHashMap so entries are dropped automatically once an entity
	// despawns, rather than growing forever.
	private static final Map<Entity, Boolean> moundHeadCache = new java.util.WeakHashMap<>();

	private static boolean isMoundHead(Display.ItemDisplay display) {
		Boolean cached = moundHeadCache.get(display);
		if (cached != null) {
			return cached;
		}

		boolean result = computeIsMoundHead(display);
		moundHeadCache.put(display, result);
		return result;
	}

	private static boolean computeIsMoundHead(Display.ItemDisplay display) {
		Display.ItemDisplay.ItemRenderState state = display.itemRenderState();
		if (state == null) {
			return false;
		}
		ItemStack stack = state.itemStack();
		if (stack.isEmpty()) {
			return false;
		}
		return isMoundHead(stack);
	}

	private static boolean isMoundHead(ItemStack stack) {
		if (stack.getItem() != Items.PLAYER_HEAD) {
			return false;
		}
		ResolvableProfile profile = stack.get(DataComponents.PROFILE);
		if (profile == null) {
			return false;
		}
		UUID id = findProfileId(profile);
		return MOUND_HEAD_ID.equals(id);
	}

	private static final UUID NIL_UUID = new UUID(0L, 0L);

	/**
	 * Recursively walks the profile object's fields/methods collecting every
	 * UUID (or Optional<UUID>) found, then returns the first non-nil one -
	 * the object graph has more than one UUID-typed value in it, and the
	 * first one found by a plain depth-first walk turned out to be
	 * Minecraft's all-zero "nil UUID" sentinel, not the real profile id.
	 * Only descends into mojang/minecraft/java.util types to avoid
	 * wandering into unrelated game state, and tracks visited objects to
	 * avoid cycles.
	 */
	private static UUID findProfileId(Object target) {
		List<UUID> found = new java.util.ArrayList<>();
		collectUuids(target, 6, java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()), found);
		for (UUID id : found) {
			if (!id.equals(NIL_UUID)) {
				return id;
			}
		}
		return found.isEmpty() ? null : found.get(0);
	}

	private static void collectUuids(Object target, int depthRemaining, java.util.Set<Object> visited, List<UUID> found) {
		if (target == null || depthRemaining <= 0) {
			return;
		}
		if (target instanceof UUID uuid) {
			found.add(uuid);
			return;
		}
		if (target instanceof Optional<?> optional) {
			optional.ifPresent(v -> collectUuids(v, depthRemaining - 1, visited, found));
			return;
		}
		if (!visited.add(target)) {
			return;
		}

		Class<?> clazz = target.getClass();
		String packageName = clazz.getPackageName();
		boolean safeToDescend = packageName.startsWith("com.mojang")
				|| packageName.startsWith("net.minecraft")
				|| packageName.startsWith("java.util");
		if (!safeToDescend) {
			return;
		}

		for (Field field : clazz.getDeclaredFields()) {
			try {
				field.setAccessible(true);
				collectUuids(field.get(target), depthRemaining - 1, visited, found);
			} catch (Exception ignored) {
			}
		}
		for (Method method : clazz.getDeclaredMethods()) {
			if (method.getParameterCount() != 0) {
				continue;
			}
			try {
				method.setAccessible(true);
				collectUuids(method.invoke(target), depthRemaining - 1, visited, found);
			} catch (Exception ignored) {
			}
		}
	}

	/** The mound block positions currently known. */
	public static List<BlockPos> positions() {
		return new java.util.ArrayList<>(confirmed.keySet());
	}

	// --- Rendering ---

	private static final float MAX_DISTANCE = 64.0f;
	private static final int COLOR = 0xB8BF661A;

	private static void render(LevelRenderContext context) {
		if (!enabled) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return;
		}
		Vec3 eye = client.player.getEyePosition();
		try {
			for (BlockPos pos : positions()) {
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
