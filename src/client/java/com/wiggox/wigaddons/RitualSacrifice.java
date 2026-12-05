package com.wiggox.wigaddons;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Sacrifices the dragon boots in the hotbar at the Draconic Altar, one pair after another: takes the boots in hand, looks at the altar's purple
 * glass block and right clicks it, clicks the sacrifice button in the menu that opens, and waits for the "SACRIFICE!" message before the next.
 */
public final class RitualSacrifice {
	private enum Phase {
		SELECT, AIM, OPENING, CLICK_BUTTON, RESULT, COOLDOWN, CRAFT_COMMAND, CRAFT_WAIT, CRAFT_CLICK, CRAFT_RESULT, CLAIM_COMMAND, CLAIM_WAIT_BZ, CLAIM_WAIT_ORDERS, CLAIM_RUN, DEPOSIT_START, DEPOSIT_WAIT_SACK, DEPOSIT_CLICK, DEPOSIT_DONE
	}

	private static final double REACH = 4.5;
	private static final int SEARCH = 6;
	private static final long TIMEOUT_MS = 3500;
	/** The altar takes a while to answer a sacrifice: the message came after more than 3.5 seconds. */
	private static final long RESULT_TIMEOUT_MS = 12_000;

	private static boolean active;
	private static Phase phase = Phase.SELECT;
	private static long phaseAt;
	private static long waitUntil;
	private static BlockPos altar;
	private static Vec3 startPos;
	private static int tries;
	private static int done;
	private static boolean sawSacrifice;
	private static int bootsBefore;
	private static int lastBootsSlot = -1;
	private static int openTries;
	private static long claimedAt;
	private static long shortSince;
	private static boolean armed;
	private static long noneSince;
	private static int lastClaimSlot = -1;
	private static long lastClaimAt;
	/** How long the loop waits for orders to fill, claiming every minute, before it gives up. */
	private static final long WAIT_FOR_ORDERS_MS = 20 * 60_000L;

	private RitualSacrifice() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(RitualSacrifice::tick);
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (active && !overlay && RitualAltar.parseSacrificed(message.getString().replaceAll("§.", "")) != null) {
				sawSacrifice = true;
			}
		});
	}

	public static boolean isActive() {
		return active;
	}

	public static int toggle() {
		if (active) {
			stop("you turned it off");
			return 1;
		}
		return start();
	}

	private static int start() {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.gameMode == null) {
			Chat.error("Not in a world.");
			return 0;
		}
		if (!RitualSession.inRitualArea(mc)) {
			Chat.error("You are not in Void Slate.");
			return 0;
		}
		altar = findAltar(mc, player);
		if (altar == null) {
			Chat.error("No purple glass block (the altar) within " + SEARCH + " blocks. Stand next to the altar.");
			return 0;
		}
		if (bootsSlot(player) < 0 && inventoryBootsSlot(player) < 0 && !(WigState.config.ritualCraft && craftDragon() != null)) {
			Chat.error("There are no dragon boots in your inventory.");
			return 0;
		}
		active = true;
		done = 0;
		tries = 0;
		shortSince = 0;
		claimedAt = 0;
		startPos = player.position();
		enter(Phase.SELECT, 0);
		Chat.info("Sacrificing the dragon boots in your hotbar. /wig ritual sacrifice or /wig stop ends it.");
		return 1;
	}

	public static void stop(String reason) {
		if (!active) {
			return;
		}
		active = false;
		Chat.info("Ritual sacrifice stopped (" + reason + "): " + done + (done == 1 ? " pair" : " pairs") + " sacrificed.");
	}

	private static void enter(Phase next, long delayMs) {
		phase = next;
		phaseAt = System.currentTimeMillis();
		waitUntil = phaseAt + delayMs;
	}

	private static long jitter(int min, int max) {
		return ThreadLocalRandom.current().nextInt(min, max + 1);
	}

	private static String id(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? "" : data.copyTag().getStringOr("id", "");
	}

	private static int bootsSlot(LocalPlayer player) {
		for (int i = 0; i < 9; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (!stack.isEmpty() && RitualAltar.bootsOf(id(stack)) != null) {
				return i;
			}
		}
		return -1;
	}

	/** The inventory slot (9 to 35) of dragon boots that are not in the hotbar, or -1. */
	private static int inventoryBootsSlot(LocalPlayer player) {
		for (int i = 9; i < 36; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (!stack.isEmpty() && RitualAltar.bootsOf(id(stack)) != null) {
				return i;
			}
		}
		return -1;
	}

	/** The hotbar slot the boots are brought into: an empty one, else the one the boots were in last, else the selected one, never a sack's. */
	private static int hotbarTarget(LocalPlayer player) {
		for (int i = 0; i < 9; i++) {
			if (player.getInventory().getItem(i).isEmpty()) {
				return i;
			}
		}
		if (lastBootsSlot >= 0 && !id(player.getInventory().getItem(lastBootsSlot)).endsWith("_SACK")) {
			return lastBootsSlot;
		}
		for (int i = 0; i < 9; i++) {
			int slot = (player.getInventory().getSelectedSlot() + i) % 9;
			if (!id(player.getInventory().getItem(slot)).endsWith("_SACK")) {
				return slot;
			}
		}
		return player.getInventory().getSelectedSlot();
	}

	/** How many dragon boots there are in the inventory, the hotbar included. */
	private static int bootsCount(LocalPlayer player) {
		int count = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (!stack.isEmpty() && RitualAltar.bootsOf(id(stack)) != null) {
				count += stack.getCount();
			}
		}
		return count;
	}

	private static BlockPos findAltar(Minecraft mc, LocalPlayer player) {
		BlockPos origin = player.blockPosition();
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (int dx = -SEARCH; dx <= SEARCH; dx++) {
			for (int dy = -SEARCH; dy <= SEARCH; dy++) {
				for (int dz = -SEARCH; dz <= SEARCH; dz++) {
					BlockPos pos = origin.offset(dx, dy, dz);
					var key = BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(pos).getBlock());
					if (key.getPath().equals("purple_stained_glass")) {
						double distance = player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos));
						if (distance < bestDistance) {
							bestDistance = distance;
							best = pos;
						}
					}
				}
			}
		}
		return best;
	}

	/** Out of fragments: claim the filled orders (and wait for more to fill) when the settings say so, else stop. */
	private static void outOfFragments(LocalPlayer player, Minecraft mc, String have) {
		long now = System.currentTimeMillis();
		if (!WigState.config.ritualClaim) {
			stop("there are not enough fragments for another pair" + have);
			return;
		}
		if (shortSince == 0) {
			shortSince = now;
		}
		if (now - shortSince > WAIT_FOR_ORDERS_MS) {
			stop("the orders did not fill with enough fragments in " + WAIT_FOR_ORDERS_MS / 60_000 + " minutes");
			return;
		}
		if (Compat.screen(mc) != null) {
			player.closeContainer();
		}
		// the orders are claimed at most once a minute
		long wait = Math.max(0, claimedAt + 60_000 - now);
		if (wait > 0) {
			Chat.info("Waiting for orders to fill, claiming again in " + (wait / 1000) + " seconds.");
		}
		enter(Phase.CLAIM_COMMAND, wait + jitter(400, 800));
	}

	/** The dragon the settings name for crafting, or null. */
	private static RitualAltar.Dragon craftDragon() {
		String name = WigState.config.ritualDragon == null ? "" : WigState.config.ritualDragon.trim();
		for (RitualAltar.Dragon dragon : RitualAltar.DRAGONS) {
			if (dragon.name().equalsIgnoreCase(name)) {
				return dragon;
			}
		}
		return null;
	}

	private static boolean isSacrificeMenu(Screen screen) {
		return screen instanceof AbstractContainerScreen<?> && screen.getTitle().getString().contains("Draconic Sacrifice");
	}

	private static List<String> lore(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		return lore == null ? List.of() : lore.lines().stream().map(Component::getString).toList();
	}

	private static void tick(Minecraft mc) {
		if (!active) {
			return;
		}
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.gameMode == null) {
			stop("you left the world");
			return;
		}
		if (!RitualSession.inRitualArea(mc)) {
			stop("you left Void Slate");
			return;
		}
		if (player.position().distanceTo(startPos) > 2.5) {
			stop("you were moved away from the altar");
			return;
		}
		long now = System.currentTimeMillis();
		if (now < waitUntil) {
			return;
		}
		Screen screen = Compat.screen(mc);
		switch (phase) {
			case SELECT -> {
				int slot = bootsSlot(player);
				boolean inventoryOpen = screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen;
				if (screen != null && !isSacrificeMenu(screen) && !inventoryOpen) {
					if (now - phaseAt > TIMEOUT_MS) {
						stop("a menu is open");
					}
					return;
				}
				if (slot >= 0 && inventoryOpen) {
					// the boots are in the hotbar: the inventory goes shut again before the altar
					player.closeContainer();
					enter(Phase.SELECT, jitter(200, 400));
					return;
				}
				if (slot < 0) {
					int from = inventoryBootsSlot(player);
					if (from < 0) {
						if (!WigState.config.ritualCraft || craftDragon() == null) {
							stop("no dragon boots left");
							return;
						}
						if (inventoryOpen) {
							player.closeContainer();
						}
						tries = 0;
						enter(Phase.CRAFT_COMMAND, jitter(300, 600));
						return;
					}
					// moving things takes the inventory being open, like for a player: open it, wait a moment, then move
					if (!inventoryOpen) {
						if (++openTries > 3) {
							stop("the inventory would not open");
							return;
						}
						Chat.info("Opening the inventory to get dragon boots.");
						Compat.setScreen(mc, new net.minecraft.client.gui.screens.inventory.InventoryScreen(player));
						enter(Phase.SELECT, jitter(300, 550));
						return;
					}
					// out of the inventory and into the hotbar: a swap with the hotbar slot, as the click with a number key does
					int target = hotbarTarget(player);
					mc.gameMode.handleContainerInput(player.inventoryMenu.containerId, from, target, ContainerInput.SWAP, player);
					lastBootsSlot = target;
					openTries = 0;
					enter(Phase.SELECT, jitter(200, 380));
					return;
				}
				lastBootsSlot = slot;
				if (player.getInventory().getSelectedSlot() != slot) {
					player.getInventory().setSelectedSlot(slot);
				}
				enter(Phase.AIM, jitter(120, 260));
			}
			case AIM -> {
				if (screen != null) {
					if (isSacrificeMenu(screen)) {
						enter(Phase.CLICK_BUTTON, jitter(150, 300));
					}
					return;
				}
				Vec3 eye = player.getEyePosition();
				Vec3 target = Vec3.atCenterOf(altar);
				if (eye.distanceTo(target) > REACH) {
					stop("the altar is out of reach");
					return;
				}
				double dx = target.x - eye.x;
				double dy = target.y - eye.y;
				double dz = target.z - eye.z;
				double yaw = Math.toDegrees(Math.atan2(-dx, dz));
				double pitch = -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
				float newYaw = (float) RouteFollower.stepYaw(player.getYRot(), yaw, 22);
				float newPitch = (float) RouteFollower.stepToward(player.getXRot(), pitch, 14);
				player.setYRot(newYaw);
				player.yRotO = newYaw;
				player.setXRot(newPitch);
				player.xRotO = newPitch;
				if (Math.abs(RouteFollower.wrapDegrees(yaw - newYaw)) < 2 && Math.abs(pitch - newPitch) < 2) {
					Direction face = Direction.getApproximateNearest(eye.x - target.x, eye.y - target.y, eye.z - target.z);
					Vec3 hit = target.add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
					mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, altar, false));
					player.swing(InteractionHand.MAIN_HAND);
					enter(Phase.OPENING, jitter(80, 160));
				} else if (now - phaseAt > TIMEOUT_MS * 2) {
					stop("could not look at the altar");
				}
			}
			case OPENING -> {
				if (isSacrificeMenu(screen)) {
					enter(Phase.CLICK_BUTTON, jitter(200, 350));
				} else if (now - phaseAt > TIMEOUT_MS) {
					if (++tries > 3) {
						stop("the sacrifice menu did not open");
					} else {
						enter(Phase.AIM, jitter(300, 600));
					}
				}
			}
			case CLICK_BUTTON -> {
				if (!isSacrificeMenu(screen)) {
					enter(Phase.AIM, jitter(200, 400));
					return;
				}
				AbstractContainerScreen<?> menu = (AbstractContainerScreen<?>) screen;
				int button = -1;
				for (Slot slot : menu.getMenu().slots) {
					ItemStack stack = slot.getItem();
					if (!stack.isEmpty() && lore(stack).stream().anyMatch(line -> line.contains("Click to sacrifice"))) {
						button = slot.index;
						break;
					}
				}
				if (button < 0) {
					if (now - phaseAt > TIMEOUT_MS) {
						stop("no sacrifice button in the menu");
					}
					return;
				}
				sawSacrifice = false;
				bootsBefore = bootsCount(player);
				mc.gameMode.handleContainerInput(menu.getMenu().containerId, button, 0, ContainerInput.PICKUP, player);
				enter(Phase.RESULT, 0);
			}
			case RESULT -> {
				// the message, or the boots gone from the inventory: the server took them
				if (sawSacrifice || bootsCount(player) < bootsBefore) {
					done++;
					tries = 0;
					if (screen != null) {
						player.closeContainer();
					}
					enter(Phase.COOLDOWN, jitter(300, 600));
				} else if (now - phaseAt > RESULT_TIMEOUT_MS) {
					stop("no SACRIFICE! message came and the boots are still there; the menu was " + (screen == null ? "closed" : "\"" + screen.getTitle().getString() + "\""));
				}
			}
			case COOLDOWN -> enter(Phase.SELECT, 0);
			case CLAIM_COMMAND -> {
				if (screen != null) {
					player.closeContainer();
					enter(Phase.CLAIM_COMMAND, jitter(250, 450));
					return;
				}
				claimedAt = now;
				armed = false;
				player.connection.sendCommand("bz");
				enter(Phase.CLAIM_WAIT_BZ, 0);
			}
			case CLAIM_WAIT_BZ -> {
				if (screen instanceof AbstractContainerScreen<?> menu && screen.getTitle().getString().contains("Bazaar") && !RitualClaim.isOrdersMenu(screen)) {
					if (!armed) {
						armed = true;
						waitUntil = now + jitter(300, 600);
						return;
					}
					for (Slot slot : menu.getMenu().slots) {
						if (!slot.getItem().isEmpty() && slot.getItem().getHoverName().getString().contains("Manage Orders")) {
							mc.gameMode.handleContainerInput(menu.getMenu().containerId, slot.index, 0, ContainerInput.PICKUP, player);
							enter(Phase.CLAIM_WAIT_ORDERS, 0);
							return;
						}
					}
					StringBuilder names = new StringBuilder();
					for (Slot slot : menu.getMenu().slots) {
						if (!slot.getItem().isEmpty() && slot.index < menu.getMenu().slots.size() - 36) {
							names.append(names.length() > 0 ? ", " : "").append(slot.getItem().getHoverName().getString());
						}
					}
					stop("no Manage Orders button in the Bazaar menu; it has: " + names);
				} else if (now - phaseAt > TIMEOUT_MS) {
					if (++tries > 3) {
						stop("the Bazaar menu did not open");
					} else {
						enter(Phase.CLAIM_COMMAND, jitter(500, 900));
					}
				}
			}
			case CLAIM_WAIT_ORDERS -> {
				if (RitualClaim.isOrdersMenu(screen)) {
					noneSince = 0;
					lastClaimSlot = -1;
					enter(Phase.CLAIM_RUN, jitter(500, 800));
				} else if (now - phaseAt > TIMEOUT_MS) {
					stop("the orders menu did not open");
				}
			}
			case CLAIM_RUN -> {
				if (!RitualClaim.isOrdersMenu(screen)) {
					stop("the orders menu closed");
					return;
				}
				AbstractContainerScreen<?> menu = (AbstractContainerScreen<?>) screen;
				int slot = RitualClaim.claimable(menu);
				if (slot >= 0) {
					noneSince = 0;
					if (slot == lastClaimSlot && now - lastClaimAt < 2000) {
						waitUntil = now + 300;
						return;
					}
					mc.gameMode.handleContainerInput(menu.getMenu().containerId, slot, 0, ContainerInput.PICKUP, player);
					lastClaimSlot = slot;
					lastClaimAt = now;
					waitUntil = now + jitter(450, 800);
				} else if (noneSince == 0) {
					noneSince = now;
				} else if (now - noneSince > 1500) {
					player.closeContainer();
					tries = 0;
					enter(Phase.DEPOSIT_START, jitter(500, 900));
				}
			}
			case DEPOSIT_START -> {
				boolean inventoryOpen = screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen;
				if (screen != null && !inventoryOpen) {
					player.closeContainer();
					enter(Phase.DEPOSIT_START, jitter(250, 450));
					return;
				}
				int sack = -1;
				for (int i = 0; i < 36 && sack < 0; i++) {
					if (id(player.getInventory().getItem(i)).endsWith("_DRAGON_SACK")) {
						sack = i;
					}
				}
				if (sack < 0) {
					stop("there is no dragon sack in your inventory to put the fragments in");
					return;
				}
				if (!inventoryOpen) {
					Compat.setScreen(mc, new net.minecraft.client.gui.screens.inventory.InventoryScreen(player));
					enter(Phase.DEPOSIT_START, jitter(300, 550));
					return;
				}
				// a right click on the sack, in the inventory, opens it
				mc.gameMode.handleContainerInput(player.inventoryMenu.containerId, sack < 9 ? 36 + sack : sack, 1, ContainerInput.PICKUP, player);
				enter(Phase.DEPOSIT_WAIT_SACK, 0);
			}
			case DEPOSIT_WAIT_SACK -> {
				if (screen instanceof AbstractContainerScreen<?> && !(screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)
					&& screen.getTitle().getString().contains("Sack")) {
					enter(Phase.DEPOSIT_CLICK, jitter(300, 550));
				} else if (now - phaseAt > TIMEOUT_MS) {
					if (++tries > 3) {
						stop("the sack did not open");
					} else {
						enter(Phase.DEPOSIT_START, jitter(400, 800));
					}
				}
			}
			case DEPOSIT_CLICK -> {
				if (!(screen instanceof AbstractContainerScreen<?> menu)) {
					enter(Phase.DEPOSIT_START, jitter(300, 600));
					return;
				}
				for (Slot slot : menu.getMenu().slots) {
					if (!slot.getItem().isEmpty() && slot.getItem().getHoverName().getString().contains("Insert inventory")) {
						mc.gameMode.handleContainerInput(menu.getMenu().containerId, slot.index, 0, ContainerInput.PICKUP, player);
						enter(Phase.DEPOSIT_DONE, jitter(900, 1400));
						return;
					}
				}
				stop("no Insert inventory button in the sack");
			}
			case DEPOSIT_DONE -> {
				if (screen != null) {
					player.closeContainer();
				}
				tries = 0;
				enter(Phase.CRAFT_COMMAND, jitter(500, 900));
			}
			case CRAFT_COMMAND -> {
				if (screen != null) {
					player.closeContainer();
					enter(Phase.CRAFT_COMMAND, jitter(250, 450));
					return;
				}
				RitualAltar.Dragon dragon = craftDragon();
				if (dragon == null) {
					stop("the dragon to craft is not one of the dragons");
					return;
				}
				player.connection.sendCommand("viewrecipe " + dragon.name().toUpperCase() + "_DRAGON_BOOTS");
				enter(Phase.CRAFT_WAIT, 0);
			}
			case CRAFT_WAIT -> {
				RitualAltar.Dragon dragon = craftDragon();
				if (dragon != null && screen instanceof AbstractContainerScreen<?> && screen.getTitle().getString().equals(dragon.name() + " Dragon Boots")) {
					enter(Phase.CRAFT_CLICK, jitter(250, 450));
				} else if (now - phaseAt > TIMEOUT_MS) {
					if (++tries > 3) {
						stop("the recipe did not open");
					} else {
						enter(Phase.CRAFT_COMMAND, jitter(400, 800));
					}
				}
			}
			case CRAFT_CLICK -> {
				if (!(screen instanceof AbstractContainerScreen<?> menu)) {
					enter(Phase.CRAFT_COMMAND, jitter(300, 600));
					return;
				}
				int button = -1;
				for (Slot slot : menu.getMenu().slots) {
					ItemStack stack = slot.getItem();
					if (stack.isEmpty()) {
						continue;
					}
					List<String> lines = lore(stack);
					// with the ingredients missing the button says so, and has no "Click to craft"
					if (lines.stream().anyMatch(line -> line.contains("Missing ingredients"))) {
						String have = lines.stream().filter(line -> line.contains("Fragment") && line.contains("/")).findFirst().orElse("").replaceAll("[^\\d/,]", " ").trim();
						outOfFragments(player, mc, have.isEmpty() ? "" : " (" + have.split("\\s+")[0] + ")");
						return;
					}
					if (lines.stream().anyMatch(line -> line.contains("Click to craft"))) {
						for (String line : lines) {
							// "128/40 Holy Dragon Fragment": the ingredient line says what there is and what it takes
							java.util.regex.Matcher m = java.util.regex.Pattern.compile("([\\d,]+)/([\\d,]+)").matcher(line);
							if (line.contains("Fragment") && m.find()
								&& Integer.parseInt(m.group(1).replace(",", "")) < Integer.parseInt(m.group(2).replace(",", ""))) {
								outOfFragments(player, mc, " (" + m.group(1) + "/" + m.group(2) + ")");
								return;
							}
						}
						button = slot.index;
						break;
					}
				}
				if (button < 0) {
					stop("no craft button in the recipe");
					return;
				}
				bootsBefore = bootsCount(player);
				mc.gameMode.handleContainerInput(menu.getMenu().containerId, button, 0, ContainerInput.PICKUP, player);
				enter(Phase.CRAFT_RESULT, 0);
			}
			case CRAFT_RESULT -> {
				if (bootsCount(player) > bootsBefore) {
					if (screen != null) {
						player.closeContainer();
					}
					tries = 0;
					shortSince = 0;
					enter(Phase.SELECT, jitter(300, 600));
				} else if (now - phaseAt > RESULT_TIMEOUT_MS) {
					stop("the boots did not arrive after crafting");
				}
			}
		}
	}
}
