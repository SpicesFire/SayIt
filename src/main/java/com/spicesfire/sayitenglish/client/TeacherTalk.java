package com.spicesfire.sayitenglish.client;

import com.spicesfire.sayitenglish.ChallengeManager;
import com.spicesfire.sayitenglish.Config;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * The talking teacher (Settings › Display): now and then the villager says something in the language being learned
 * — the name of a learned item you just took in hand, or a short sentence when rain starts or night falls — read
 * aloud and shown over the hotbar with its reading and your own word. Never during a question, never while paused.
 */
public final class TeacherTalk {
	private TeacherTalk() {
	}

	private static String lastHeld = "";
	private static long nextTalk;
	private static Boolean wasRaining, wasNight;
	/** 1.3.5: the newest thing to say; an older one waiting is replaced, so the teacher never falls behind. */
	private static Words.Prompt pending;
	/** 1.3.5: what the player is doing now (swim, ride a horse, eat …), and when each was last talked about. */
	private static String lastAction = "";
	/** 1.3.6: how many of each item were in the inventory a second ago (picking up several makes a counted sentence). */
	private static java.util.Map<String, Integer> lastCounts;
	private static final java.util.Map<String, Long> SAID = new java.util.HashMap<>();
	/** When the pending phrase was offered, and its action key (counted as said only once it is really said). */
	private static long pendingAt;
	private static String pendingKey;

	/** Called once a second from the client tick. */
	static void tick(Minecraft mc) {
		Config c = Config.get();
		if (c.teacherTalk <= 0 || !c.teacher || c.paused || mc.player == null || mc.level == null
				|| !ChallengeSession.synced || ChallengeSession.askLanguage || ChallengeSession.current != null
				|| ClientCompat.currentScreen(mc) != null) {
			pending = null;
			return;
		}
		long now = System.currentTimeMillis();
		// the weather and the time of day: once when they change
		boolean raining = mc.level.isRaining();
		//? if >=1.21.5 {
		boolean night = mc.level.isDarkOutside();
		//?} else {
		/*boolean night = mc.level.isNight();
		*///?}
		String stem = null;
		if (wasRaining != null && raining && !wasRaining) {
			stem = "rain";
		} else if (wasNight != null && night && !wasNight) {
			stem = "night";
		}
		wasRaining = raining;
		wasNight = night;
		if (stem != null && c.talkWeather && Words.hasSentence(stem, "")) {
			offer(Words.sentence(stem, ""));
		}
		// a learned item just taken in hand
		ItemStack held = mc.player.getMainHandItem();
		String id = held.isEmpty() ? "" : ChallengeManager.itemId(held.getItem());
		if (!id.equals(lastHeld)) {
			lastHeld = id;
			if (c.talkItems && !id.isEmpty() && ChallengeSession.words.contains(id) && !Words.untranslated(id)) {
				offer(Words.word(id));
			}
		}
		// 1.3.6: several of a learned item picked up at once: "I picked up three oak logs." (English)
		if (c.talkItems && Words.learning().english()) {
			java.util.Map<String, Integer> invCounts = new java.util.HashMap<>();
			var inv = mc.player.getInventory();
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack st = inv.getItem(i);
				if (!st.isEmpty()) {
					invCounts.merge(ChallengeManager.itemId(st.getItem()), st.getCount(), Integer::sum);
				}
			}
			if (lastCounts != null) {
				for (var e : invCounts.entrySet()) {
					int got = e.getValue() - lastCounts.getOrDefault(e.getKey(), 0);
					if (got >= 2 && got <= 12 && ChallengeSession.words.contains(e.getKey())) {
						offer(Words.counted(e.getKey(), got));
					}
				}
			}
			lastCounts = invCounts;
		} else {
			lastCounts = null;
		}
		// 1.3.5: what the player is doing, said once when it starts (and not again for a minute)
		String[] action = action(mc);
		String key = action == null ? "" : action[0] + action[1];
		if (!key.equals(lastAction)) {
			lastAction = key;
			if (action != null && now - SAID.getOrDefault(key, 0L) > 60_000) {
				boolean on = switch (action[0]) {
					case "swim", "sprint", "climb", "glide" -> c.talkMoves;
					case "horse", "boat", "minecart" -> c.talkRides;
					default -> c.talkFood;
				};
				// only sentences the learned language has its own translation for (no English to a Czech learner)
				if (on && Words.hasSentence(action[0], action[1])) {
					offer(Words.sentence(action[0], action[1]));
					pendingKey = key;
				}
			}
		}
		// a phrase that waited too long is about something that is over ("I am swimming" long after the swim)
		if (pending != null && now - pendingAt > 8_000) {
			pending = null;
		}
		// only the newest, and only once the computer is quiet and the pause between talks is over
		if (pending != null && now >= nextTalk && !Speaker.busy()) {
			Words.Prompt p = pending;
			pending = null;
			if (pendingKey != null) {
				SAID.put(pendingKey, now);
			}
			talk(p, now, c);
		}
	}

	/** Keeps p as the next thing to say (replacing an older one) when the learned language has that text. */
	private static void offer(Words.Prompt p) {
		if (p != null && !p.target().isEmpty() && !p.target().startsWith("sayitenglish.")) {
			pending = p;
			pendingAt = System.currentTimeMillis();
			pendingKey = null;
		}
	}

	/** {stem, argument} for what the player is doing right now, or null. */
	private static String[] action(Minecraft mc) {
		var player = mc.player;
		if (player.getVehicle() != null) {
			String type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(player.getVehicle().getType()).getPath();
			if (type.contains("horse") || type.contains("donkey") || type.contains("mule") || type.contains("camel")) {
				return new String[] {"horse", ""};
			}
			if (type.contains("boat") || type.contains("raft")) {
				return new String[] {"boat", ""};
			}
			if (type.contains("minecart")) {
				return new String[] {"minecart", ""};
			}
			return null;
		}
		if (player.isUsingItem()) {
			// the item's own use animation says whether it is eaten or drunk (a bow, a shield, a spyglass are neither)
			String anim = player.getUseItem().getUseAnimation().name();
			String item = ChallengeManager.itemId(player.getUseItem().getItem());
			if (anim.equals("DRINK")) {
				return new String[] {"drink", "item:" + item};
			}
			if (anim.equals("EAT")) {
				return new String[] {"eat", "item:" + item};
			}
		}
		if (player.isFallFlying()) {
			return new String[] {"glide", ""};
		}
		if (player.isSwimming() || player.isInWater() && !player.onGround()) {
			return new String[] {"swim", ""};
		}
		if (player.onClimbable() && !player.onGround()) {
			return new String[] {"climb", ""};
		}
		if (player.isSprinting()) {
			return new String[] {"sprint", ""};
		}
		return null;
	}

	private static void talk(Words.Prompt p, long now, Config c) {
		// "sometimes": at most every 45 seconds; "often": every 15
		nextTalk = now + (c.teacherTalk >= 2 ? 15_000 : 45_000);
		Teacher.talk();
		Speaker.say(p.target(), ChallengeSession.language);
		String reading = Words.reading(p.target());
		StringBuilder line = new StringBuilder("🗣 ").append(p.target());
		if (!reading.isEmpty()) {
			line.append(" · ").append(reading);
		}
		if (!Words.gameIsTarget() && !p.nativeText().equals(p.target())) {
			line.append("  (").append(p.nativeText()).append(")");
		}
		SayItClient.message(Component.literal(line.toString()).withStyle(net.minecraft.ChatFormatting.YELLOW), true);
	}

	/** Leaving the world: start fresh next time. */
	static void forget() {
		lastHeld = "";
		wasRaining = null;
		wasNight = null;
	}
}
