package com.spicesfire.sayitenglish;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;

/**
 * Everyday action sentences (Issue #9): "I am swimming.", "I am riding a horse.", "I am eating an apple." …
 *
 * <p>Asked only when something CHANGES (getting into water, mounting, eating, the first chest of the session, meeting a
 * player, handing an item over): walking or jumping alone never, and never while fighting or falling. They have their
 * own pace (at most one every 90 seconds, the same one every 10 minutes, five in 15 minutes) on top of the usual
 * sentence gap, and their own switch in the player's settings. A language without the sentences never asks them.
 *
 * <p>Only clients that know about them get them: a new client tells the server so with a {@link #FEATURES_ID} result
 * (an id no challenge ever has, so an older server just ignores it).
 */
final class Actions {
	private Actions() {
	}

	static final String[] STEMS = {"swim", "sprint", "climb", "glide", "horse", "boat", "minecart", "eat", "drink", "cook", "smelt",
			"chest", "wake", "place", "break", "meet", "give"};
	private static final Set<String> STEM_SET = Set.of(STEMS);

	/** Client → server: "I know action sentences" (bit 1) and "I want them" (bit 2), sent as a Result with this id. */
	static final int FEATURES_ID = Packets.FEATURES_ID;
	static final int KNOWS = 1, WANTS = 2;
	/** 1.3.12: the client has the furnace sentences too (an older client would show their raw key). */
	static final int KNOWS_SMELT = Packets.KNOWS_SMELT;

	private static final long GAP = 90 * 20L, SAME = 10 * 60 * 20L, WINDOW = 15 * 60 * 20L;
	private static final int PER_WINDOW = 5;

	private static final Set<String> HORSES = Set.of("horse", "donkey", "mule", "skeleton_horse", "zombie_horse", "camel");
	private static final Set<String> DRINKS = Set.of("minecraft:potion", "minecraft:milk_bucket", "minecraft:honey_bottle",
			"minecraft:ominous_bottle");

	/** What the player was doing at the last look, and when each action sentence was asked. */
	static final class Watch {
		int features;
		/** The learned language had no action sentences (the client said so): none are asked in it. */
		String missingIn;
		boolean sleeping, chestSeen;
		int sprintLooks;
		/**
		 * Lasting states (swimming, sprinting, climbing, gliding, riding) already asked about while they last. A state
		 * is offered at every look until it is really asked: entering the water right after another question no
		 * longer loses the sentence, it comes once the pauses allow, as long as the player is still swimming.
		 */
		final Set<String> told = new HashSet<>();
		int food = -1;
		Map<Item, Integer> used, dropped;
		final Set<UUID> met = new HashSet<>();
		long last = Long.MIN_VALUE / 2;
		final Map<String, Long> stemAt = new HashMap<>();
		final Deque<Long> recent = new ArrayDeque<>();
	}

	static boolean isAction(String stem) {
		return STEM_SET.contains(stem);
	}

	/** Does this player get action sentences (new client, switched on, the learned language has them)? */
	static boolean on(Watch w, String language) {
		return (w.features & (KNOWS | WANTS)) == (KNOWS | WANTS) && !(language != null && language.equals(w.missingIn));
	}

	/** May this action sentence be asked now (its own pace)? */
	static boolean ready(Watch w, String stem, long now) {
		while (!w.recent.isEmpty() && now - w.recent.peekFirst() > WINDOW) {
			w.recent.pollFirst();
		}
		Long at = w.stemAt.get(stem);
		return now - w.last > GAP && (at == null || now - at > SAME) && w.recent.size() < PER_WINDOW;
	}

	/** It is being asked: start its pause. */
	static void asked(Watch w, String stem, long now) {
		w.told.add(stem);
		w.last = now;
		w.stemAt.put(stem, now);
		w.recent.addLast(now);
	}

	/** Fighting, hurt or falling: no action sentence then. */
	private static boolean busy(ServerPlayer p) {
		return p.hurtTime > 0 || p.getLastHurtByMob() != null || p.getHealth() <= 6 || p.fallDistance > 3
				|| (p.getLastHurtMob() != null && p.tickCount - p.getLastHurtMobTimestamp() < 200);
	}

	/**
	 * Looks at what changed since the last look (every 2 seconds) and returns the action sentences worth asking, as
	 * {stem, arg}. The state is always updated, also when nothing may be asked.
	 */
	static List<String[]> look(ServerPlayer p, Watch w, boolean active, Map<Item, Integer> used, Map<Item, Integer> dropped) {
		List<String[]> out = new ArrayList<>();
		// lasting states: in the water (not just standing in a puddle), sprinting for a while, on a ladder, gliding, riding
		Entity ride = p.getVehicle();
		Set<String> now = new HashSet<>();
		if (ride == null && p.isInWater() && (!p.onGround() || p.isSwimming() || p.isUnderWater())) {
			now.add("swim");
		}
		w.sprintLooks = p.isSprinting() ? w.sprintLooks + 1 : 0;
		if (w.sprintLooks >= 2) {
			now.add("sprint");
		}
		if (p.onClimbable() && !p.onGround()) {
			now.add("climb");
		}
		if (p.isFallFlying()) {
			now.add("glide");
		}
		if (ride != null) {
			String path = BuiltInRegistries.ENTITY_TYPE.getKey(ride.getType()).getPath();
			String vehicle = HORSES.contains(path) ? "horse" : path.endsWith("boat") || path.endsWith("raft") ? "boat"
					: path.contains("minecart") ? "minecart" : "";
			if (!vehicle.isEmpty()) {
				now.add(vehicle);
			}
		}
		w.told.retainAll(now); // a state that ended may be asked again next time
		for (String stem : now) {
			if (!w.told.contains(stem)) {
				out.add(new String[] {stem, ""});
			}
		}
		// waking up
		boolean sleeping = p.isSleeping();
		if (w.sleeping && !sleeping) {
			out.add(new String[] {"wake", ""});
		}
		w.sleeping = sleeping;
		// the first chest of the session
		if (!w.chestSeen && p.containerMenu instanceof net.minecraft.world.inventory.ChestMenu) {
			w.chestSeen = true;
			out.add(new String[] {"chest", ""});
		}
		// meeting a player for the first time this session
		for (ServerPlayer other : p.level().getEntitiesOfClass(ServerPlayer.class, p.getBoundingBox().inflate(8))) {
			if (other != p && !other.isSpectator() && w.met.add(other.getUUID())) {
				out.add(new String[] {"meet", ""});
			}
		}
		// eating, drinking, placing blocks (items used), giving (an item dropped next to another player)
		int food = p.getFoodData().getFoodLevel();
		boolean fed = w.food >= 0 && food > w.food;
		w.food = food;
		// the item stats come from watch()'s single registry pass; null while action sentences are off (the baseline
		// starts again then, so switching them on does not count everything used meanwhile)
		List<Item> usedNow = new ArrayList<>(), droppedNow = new ArrayList<>();
		if (used != null && w.used != null) {
			used.forEach((item, u) -> {
				if (u > w.used.getOrDefault(item, 0)) {
					usedNow.add(item);
				}
			});
		}
		if (dropped != null && w.dropped != null) {
			dropped.forEach((item, d) -> {
				if (d > w.dropped.getOrDefault(item, 0)) {
					droppedNow.add(item);
				}
			});
		}
		w.used = used;
		w.dropped = dropped;
		for (Item item : usedNow) {
			String id = ChallengeManager.itemId(item);
			if (DRINKS.contains(id)) {
				out.add(new String[] {"drink", ""});
			} else if (fed) {
				out.add(new String[] {"eat", "item:" + id});
			} else if (item instanceof BlockItem) {
				out.add(new String[] {"place", "item:" + id});
			}
		}
		if (!droppedNow.isEmpty()) {
			for (ServerPlayer other : p.level().getEntitiesOfClass(ServerPlayer.class, p.getBoundingBox().inflate(5))) {
				if (other != p && !other.isSpectator()) {
					out.add(new String[] {"give", "item:" + ChallengeManager.itemId(droppedNow.get(0))});
					break;
				}
			}
		}
		if (!active || busy(p)) {
			out.clear();
		}
		return out;
	}

	/** Food that comes out of a furnace, smoker or campfire: taking it is "cooking" rather than "crafting". */
	static boolean cooked(Item item) {
		String path = ChallengeManager.itemId(item);
		path = path.substring(path.indexOf(':') + 1);
		return path.startsWith("cooked_") || path.equals("baked_potato") || path.equals("dried_kelp");
	}

	private static final Set<String> SMELTED = Set.of("netherite_scrap", "iron_nugget", "gold_nugget", "copper_nugget", "glass",
			"stone", "smooth_stone", "smooth_sandstone", "smooth_red_sandstone", "smooth_quartz", "smooth_basalt", "brick",
			"nether_brick", "resin_brick", "terracotta", "charcoal");
	private static final Set<String> CRACKED = Set.of("cracked_stone_bricks", "cracked_deepslate_bricks", "cracked_deepslate_tiles",
			"cracked_nether_bricks", "cracked_polished_blackstone_bricks");

	/**
	 * 1.3.12: things that are really made in a furnace: metal, glass, bricks, stone. Anything else taken while a furnace
	 * is open keeps the ordinary "I made …" sentence, which is never wrong (it may have been crafted a second earlier).
	 */
	static boolean smelted(Item item) {
		String path = ChallengeManager.itemId(item);
		path = path.substring(path.indexOf(':') + 1);
		return SMELTED.contains(path) || CRACKED.contains(path) || path.endsWith("_glazed_terracotta")
				|| path.endsWith("_ingot") && !path.equals("netherite_ingot");
	}
}
