package com.wiggox.wigaddons;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Bouncy Beach Ball (Year of the Seal fishing item): uses a ball, walks so it keeps landing on your head until it has bounced the
 * chosen number of times, then walks back to where you started and lets it drop. When the game says the run is over it uses the next ball.
 * The ball is an unnamed armor stand with a player head that appears right after the ball is used; the bounces are read from the action bar.
 */
public final class BeachBall {
	private static final double DEAD_ZONE = 0.15;
	/** How far off-centre it stands, on the side away from the start, at most: this bounces the ball back toward the start. */
	private static final double STEER = 0.2;
	private static final double HOME_RADIUS = 0.5;

	private enum State { OFF, USE, WAIT_BALL, BOUNCE, HOME, WAIT_END, DELAY, RETURN }

	private static State state = State.OFF;
	private static double homeX;
	private static double homeZ;
	private static int bounces;
	private static int ballId = -1;
	private static int timer;
	private static int tries;
	private static int runs;
	private static Set<Integer> before = new HashSet<>();
	private static boolean clickDown;
	private static int fwd;
	private static int left;
	private static boolean sneaking;
	private static double lastBallY = Double.NaN;
	private static boolean falling;
	private static String lastSeen = "";
	private static boolean logCounts;
	private static boolean rawShown;
	private static int loggedCount = -1;
	private static long logStart;
	private static long logLast;
	private static boolean sprintAway;
	/** Where the view is locked: the mouse does not turn it while the script runs, so any change is the server's. */
	private static float lockYaw;
	private static float lockPitch;
	private static int expectedSlot = -1;
	private static long serverSlotAt;
	private static net.minecraft.world.phys.Vec3 lastPos;
	private static double lastSpeed;
	private static Object lastLevel;
	/** How far off the ball has to be before the precise mode steps; a little different for every ball so it is not exact. */
	private static double stepAt = 0.25;
	private static int lastFwd;
	private static int lastLeft;
	private static double awayX;
	private static double awayZ;
	private static final double RELEASE_DISTANCE = 5.0;

	private BeachBall() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(BeachBall::tick);
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			String plain = message.getString();
			int read = plain.startsWith("[WigAddons]") ? -1 : readBounces(plain);
			if (logCounts && read >= 0) {
				if (read != loggedCount) {
					long now = System.currentTimeMillis();
					if (loggedCount < 0 || read < loggedCount) {
						logStart = now;
						logLast = now;
					}
					Chat.info(String.format("Bounces: %d  (+%.1fs, %.1fs in)", read, (now - logLast) / 1000.0, (now - logStart) / 1000.0));
					loggedCount = read;
					logLast = now;
				}
			} else if (logCounts && plain.contains("Bouncy Beach Ball") && !plain.startsWith("[WigAddons]")) {
				loggedCount = -1;
			} else if (logCounts && overlay && !rawShown && read < 0 && !plain.startsWith("[WigAddons]")) {
				// an action bar line with no Bounces in it: shown once, character by character, to see what the game really sends
				rawShown = true;
				StringBuilder raw = new StringBuilder();
				for (int i = 0; i < plain.length() && i < 80; i++) {
					char c = plain.charAt(i);
					raw.append(c >= 32 && c < 127 ? String.valueOf(c) : String.format("<U+%04X>", (int) c));
				}
				Chat.info("Action bar without Bounces (once): " + raw);
			}
			if (state == State.OFF) {
				return;
			}
			String text = message.getString();
			if (text.startsWith("[WigAddons]")) {
				return;
			}
			if (read >= 0) {
				bounces = read;
				return;
			}
			if (text.contains("You can't use this here")) {
				stop("the ball can't be used here");
			} else if (text.contains("You kept the Bouncy Beach Ball in the air") || text.contains("Your Bouncy Beach Ball hit the")) {
				runs++;
				if (state == State.BOUNCE || state == State.HOME || state == State.WAIT_END) {
					if ((state == State.BOUNCE || state == State.WAIT_END) && bounces < WigState.config.ballBounces) {
						Chat.info("Lost the ball early. Last seen: " + lastSeen);
					}
					state = State.DELAY;
					timer = 20 + (int) (Math.random() * 15);
					ballId = -1;
				}
			}
		});
	}

	/** /wig ball log: prints every change of the Bounces number with the seconds since the last change and since the first. */
	public static int toggleLog() {
		logCounts = !logCounts;
		loggedCount = -1;
		rawShown = false;
		Chat.info("Bounce log " + (logCounts ? "on: every change of the Bounces number is printed." : "off."));
		return 1;
	}

	/**
	 * The number after "Bounces:" in an action bar line, or -1 when there is none. The text is cleaned first (look-alike letters turned into
	 * ordinary ones, hidden characters dropped, every kind of space a plain one), so odd characters in the line don't hide it.
	 */
	static int readBounces(String text) {
		String folded = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKD).toLowerCase(Locale.ROOT);
		StringBuilder clean = new StringBuilder();
		for (int i = 0; i < folded.length(); i++) {
			char c = folded.charAt(i);
			switch (c) {
				case '\u0430' -> c = 'a';
				case '\u0435' -> c = 'e';
				case '\u043e', '\u03bf' -> c = 'o';
				case '\u0440', '\u03c1' -> c = 'p';
				case '\u0441' -> c = 'c';
				case '\u0445' -> c = 'x';
				case '\u0443' -> c = 'y';
				case '\u0456', '\u0131' -> c = 'i';
				case '\u043c' -> c = 'm';
				case '\u0433' -> c = 'r';
				case '\u0432' -> c = 'v';
				case '\u0455' -> c = 's';
				default -> {
				}
			}
			int type = Character.getType(c);
			if (type == Character.FORMAT || type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK || type == Character.COMBINING_SPACING_MARK) {
				continue; // hidden characters and accents
			}
			if (c >= 'a' && c <= 'z') {
				clean.append(c);
			} else if (Character.isDigit(c)) {
				clean.append((char) ('0' + Character.digit(c, 10)));
			} else {
				clean.append(' ');
			}
		}
		Matcher m = Pattern.compile("ounces\\D{0,8}?(\\d+)").matcher(clean);
		return m.find() ? Integer.parseInt(m.group(1)) : -1;
	}

	public static boolean isActive() {
		return state != State.OFF;
	}

	public static int toggle() {
		if (state != State.OFF) {
			stop("you used /wig ball");
			return 1;
		}
		return start();
	}

	public static int start() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return 0;
		}
		if (slotOfBall(mc.player) < 0) {
			Chat.error("No Bouncy Beach Ball in your hotbar.");
			return 0;
		}
		homeX = mc.player.getX();
		homeZ = mc.player.getZ();
		lockYaw = mc.player.getYRot();
		lockPitch = mc.player.getXRot();
		expectedSlot = mc.player.getInventory().getSelectedSlot();
		lastPos = null;
		runs = 0;
		tries = 0;
		state = State.USE;
		Chat.info("Beach ball started. You will go back to this spot after " + WigState.config.ballBounces + " bounces. /wig stop ends it.");
		return 1;
	}

	public static void stop(String reason) {
		if (state == State.OFF) {
			return;
		}
		state = State.OFF;
		fwd = 0;
		left = 0;
		sneaking = false;
		sprintAway = false;
		Chat.info("Beach ball stopped: " + reason + " (" + runs + " runs).");
	}

	/** The server changed the held slot (a macro check or a warp), not the player. */
	public static void onServerHeldSlot() {
		serverSlotAt = System.nanoTime();
	}

	/** Things a server might check for: the view turned, the held slot changed, a teleport. */
	private static void checkMacro(Minecraft mc, LocalPlayer player) {
		double limit = WigState.config.rotationStopDegrees;
		double yaw = Math.abs(net.minecraft.util.Mth.wrapDegrees(player.getYRot() - lockYaw));
		double pitch = Math.abs(player.getXRot() - lockPitch);
		if (yaw >= limit || pitch >= limit) {
			lockYaw = player.getYRot();
			lockPitch = player.getXRot();
			macro("Your view was turned by something else");
			if (state == State.OFF) {
				return;
			}
		}
		int slot = player.getInventory().getSelectedSlot();
		if (slot != expectedSlot) {
			expectedSlot = slot;
			if (System.nanoTime() - serverSlotAt < 300_000_000L) {
				macro("The hotbar slot was changed");
			} else {
				stop("you changed the hotbar slot");
			}
			if (state == State.OFF) {
				return;
			}
		}
		net.minecraft.world.phys.Vec3 now = player.position();
		if (lastPos != null && (mc.level != lastLevel || Teleport.teleported(now.distanceTo(lastPos), lastSpeed))) {
			macro("You were teleported");
		}
		lastPos = now;
		lastLevel = mc.level;
		lastSpeed = player.getDeltaMovement().length();
	}

	/** A macro check: with the ping well above the average or a slow server it may only be lag (a note, and it carries on); otherwise the alarm sounds and it stops. */
	private static void macro(String reason) {
		String lag = Runner.lagNote();
		if (lag != null) {
			Chat.info("Possible macro check (" + reason.toLowerCase(Locale.ROOT) + "), but " + lag + ". Carrying on.");
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Compat.setTimes(mc, 0, 100, 20);
		Compat.setTitle(mc, net.minecraft.network.chat.Component.literal("WARNING").withColor(0xFF5555));
		Compat.setSubtitle(mc, net.minecraft.network.chat.Component.literal(reason).withColor(0xFF5555));
		Runner.alarm();
		stop("a macro check was detected (" + reason.toLowerCase(Locale.ROOT) + ")");
	}

	/** The player pressed a movement key of their own. */
	public static void userMoved() {
		if (state != State.OFF) {
			stop("you pressed a movement key");
		}
	}

	public static boolean wantsInput() {
		return state != State.OFF;
	}

	public static int forward() {
		return fwd;
	}

	/** Whether sneak is held: close to where it is going it creeps, so it does not overshoot. */
	public static boolean sprint() {
		return sprintAway && state == State.HOME;
	}

	public static boolean sneak() {
		// held for the whole time the ball is being bounced, so it is the same every step; let go to walk away, walk back and use the next ball
		return state == State.BOUNCE || state == State.WAIT_BALL || state == State.USE;
	}

	public static int strafeLeft() {
		return left;
	}

	private static int slotOfBall(LocalPlayer player) {
		for (int i = 0; i < 9; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (!stack.isEmpty() && stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains("bouncy beach ball")) {
				return i;
			}
		}
		return -1;
	}

	private static void tick(Minecraft mc) {
		if (clickDown) {
			mc.options.keyUse.setDown(false);
			clickDown = false;
		}
		lastFwd = fwd;
		lastLeft = left;
		fwd = 0;
		left = 0;
		if (state != State.BOUNCE && state != State.HOME && state != State.RETURN) {
			sneaking = false;
		}
		if (state == State.OFF) {
			return;
		}
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null) {
			stop("left the world");
			return;
		}
		if (Compat.screen(mc) != null) {
			stop("a screen was opened");
			return;
		}
		checkMacro(mc, player);
		if (state == State.OFF) {
			return;
		}
		switch (state) {
			case USE -> {
				int slot = slotOfBall(player);
				if (slot < 0) {
					stop("out of balls");
					return;
				}
				before.clear();
				for (Entity e : mc.level.getEntities((Entity) null, player.getBoundingBox().inflate(16))) {
					before.add(e.getId());
				}
				player.getInventory().setSelectedSlot(slot);
				expectedSlot = slot;
				bounces = 0;
				ballId = -1;
				KeyMapping use = mc.options.keyUse;
				use.setDown(true);
				KeyMapping.click(InputConstants.getKey(use.saveString()));
				clickDown = true;
				state = State.WAIT_BALL;
				timer = 0;
			}
			case WAIT_BALL -> {
				Entity ball = findNewBall(mc, player);
				if (ball != null) {
					ballId = ball.getId();
					lastBallY = Double.NaN;
					falling = false;
					stepAt = 0.12 + Math.random() * 0.08;
					state = State.BOUNCE;
					timer = 0;
				} else if (++timer > 40) {
					if (++tries >= 3) {
						stop("the ball did not appear after using it");
					} else {
						state = State.USE;
					}
				}
			}
			case BOUNCE -> {
				tries = 0;
				Entity ball = mc.level.getEntity(ballId);
				if (ball == null || !ball.isAlive()) {
					// the ball is gone: the game's end message follows
					state = State.WAIT_END;
					timer = 0;
					return;
				}
				// whether the ball is rising or falling: stand still while it rises, move once it falls
				double y = ball.getY();
				if (!Double.isNaN(lastBallY)) {
					if (y < lastBallY - 0.01) {
						falling = true;
					} else if (y > lastBallY + 0.01) {
						falling = false;
					}
				}
				lastBallY = y;
				lastSeen = String.format("ball off the head by %.2f, %.2f (ahead/aside in blocks N/E), %.1f above, %s, you %s, at bounce %d", ball.getX() - player.getX(), ball.getZ() - player.getZ(), y - player.getY(), falling ? "falling" : "rising", sneak() ? "sneaking" : "standing", bounces);
				if (bounces >= WigState.config.ballBounces) {
					// let it go: walk out from under it, away from where the ball is (straight away from the start if the player is on it)
					double fromX = player.getX() - ball.getX();
					double fromZ = player.getZ() - ball.getZ();
					double len = Math.hypot(fromX, fromZ);
					if (len < 0.05) {
						fromX = player.getX() - homeX;
						fromZ = player.getZ() - homeZ;
						len = Math.hypot(fromX, fromZ);
					}
					if (len < 0.05) {
						fromX = 1;
						fromZ = 0;
						len = 1;
					}
					awayX = ball.getX() + fromX / len * RELEASE_DISTANCE;
					awayZ = ball.getZ() + fromZ / len * RELEASE_DISTANCE;
					state = State.HOME;
					sprintAway = true;
					return;
				}
				// stand under the ball, but off-centre on the side away from the start: the ball is bounced off the head toward the start
				double tx = ball.getX();
				double tz = ball.getZ();
				double awayX = tx - homeX;
				double awayZ = tz - homeZ;
				double away = Math.hypot(awayX, awayZ);
				if (away > 1.0E-3) {
					// the further the ball is from the start, the more off-centre (up to the steering setting)
					double lean = Math.min(STEER, away * 0.25);
					tx += awayX / away * lean;
					tz += awayZ / away * lean;
				}
				if (!falling) {
					// rising: only head roughly toward the ball, at a normal pace; a wide margin so there is nothing to over-correct
					walkTo(player, ball.getX(), ball.getZ(), 0.8, false);
					return;
				}
				walkTo(player, tx, tz, DEAD_ZONE, true);
			}
			case HOME -> {
				if (!walkTo(player, awayX, awayZ, HOME_RADIUS, false)) {
					state = State.WAIT_END;
					timer = 0;
				}
			}
			case RETURN -> {
				// the run is over: back to the start spot before the next ball
				if (!walkTo(player, homeX, homeZ, HOME_RADIUS, false)) {
					if (slotOfBall(player) < 0) {
						stop("out of balls");
					} else {
						state = State.USE;
					}
				}
			}
			case WAIT_END -> {
				sprintAway = false;
				if (++timer > 20 * 60) {
					stop("the end message never came");
				}
			}
			case DELAY -> {
				if (--timer <= 0) {
					state = State.RETURN;
				}
			}
			default -> {
			}
		}
	}

	/** The unnamed armor stand with a player head and a slime beside it that were not there before the ball was used, close by. */
	private static Entity findNewBall(Minecraft mc, LocalPlayer player) {
		Entity best = null;
		double bestDist = Double.MAX_VALUE;
		for (Entity e : mc.level.getEntities((Entity) null, player.getBoundingBox().inflate(10))) {
			if (before.contains(e.getId()) || !(e instanceof ArmorStand stand) || stand.hasCustomName()) {
				continue;
			}
			if (!stand.getItemBySlot(EquipmentSlot.HEAD).is(Items.PLAYER_HEAD)) {
				continue;
			}
			// the ball has a slime (its hitbox) right next to it, a pet does not
			boolean hasSlime = false;
			for (Entity other : mc.level.getEntities((Entity) null, e.getBoundingBox().inflate(0.8, 3.5, 0.8))) {
				if (other.getType().builtInRegistryHolder().key().identifier().getPath().equals("slime") && !before.contains(other.getId())
					&& Math.hypot(other.getX() - e.getX(), other.getZ() - e.getZ()) < 0.8) {
					hasSlime = true;
					break;
				}
			}
			if (!hasSlime) {
				continue;
			}
			double d = Math.hypot(e.getX() - player.getX(), e.getZ() - player.getZ());
			if (d < bestDist) {
				bestDist = d;
				best = e;
			}
		}
		return best;
	}

	/** Presses the keys that move the player toward x,z (relative to where the player looks: the view is never turned). Returns false once there. */
	private static boolean walkTo(LocalPlayer player, double x, double z, double deadZone, boolean precise) {
		double distance = Math.hypot(x - player.getX(), z - player.getZ());
		if (distance <= deadZone) {
			sneaking = false;
			return false;
		}
		boolean rough = !precise && deadZone > 0.6;
		// a gentle look-ahead (a little braking), not an aim for the exact spot
		net.minecraft.world.phys.Vec3 speed = player.getDeltaMovement();
		double dx = x - (player.getX() + speed.x * 2);
		double dz = z - (player.getZ() + speed.z * 2);
		double yaw = Math.toRadians(player.getYRot());
		double ahead = dx * -Math.sin(yaw) + dz * Math.cos(yaw);
		double aside = dx * Math.cos(yaw) + dz * Math.sin(yaw);
		// the rough walk only moves when well off; the precise one when about a quarter of a block off
		double start = rough ? 0.6 : precise ? stepAt : 0.3;
		double keep = rough ? 0.25 : start * 0.5;
		fwd = decide(ahead, lastFwd, start, keep);
		left = decide(aside, lastLeft, start, keep);
		// sneak only while a small step is being taken, not all the time
		sneaking = !rough && (fwd != 0 || left != 0) && distance < 1.5;
		return true;
	}

	/** 1, -1 or 0 for an error along one axis: a key pressed last tick is only let go closer to the target than it was pressed (no twitching). */
	private static int decide(double error, int pressed, double start, double keep) {
		if (pressed > 0) {
			return error > keep ? 1 : error < -start ? -1 : 0;
		}
		if (pressed < 0) {
			return error < -keep ? -1 : error > start ? 1 : 0;
		}
		return error > start ? 1 : error < -start ? -1 : 0;
	}
}
