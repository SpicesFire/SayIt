package com.spicesfire.sayitenglish;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import com.spicesfire.sayitenglish.platform.Platform;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/**
 * The server side of the game: notices items a player has not said in English yet, asks for them one
 * at a time, applies the penalty when time runs out, and now and then asks a sentence about what the
 * player just did (crafting, fighting, sleeping, travelling…). Everything is read from vanilla statistics,
 * so no extra loader events are needed.
 */
public final class ChallengeManager {
	private ChallengeManager() {
	}

	private static final Random RANDOM = new Random();
	private static final Map<UUID, State> STATES = new HashMap<>();
	/**
	 * Custom statistics that can start a sentence. The vanilla constants themselves must be used: the custom stat
	 * registry looks its values up by identity, so an equal but new id is not found.
	 */
	private static final Identifier[] CUSTOM_STATS = {
			Stats.SLEEP_IN_BED, Stats.FISH_CAUGHT, Stats.ANIMALS_BRED, Stats.TRADED_WITH_VILLAGER, Stats.ENCHANT_ITEM};
	/** The sentence stem each of {@link #CUSTOM_STATS} starts. */
	private static final String[] CUSTOM_STEMS = {"sleep", "fish", "breed", "trade", "enchant"};

	/**
	 * Something the player could be asked about: a sentence (stem + what fills it) or a short extra challenge
	 * (number / color / biome).
	 */
	private record Event(String kind, String subject, String arg) {
		Event(String stem, String arg) {
			this("sentence", stem, arg);
		}
	}

	/** Dye colours, longest first so "light_blue_wool" is not read as "blue". */
	private static final String[] COLORS = {"light_blue", "light_gray", "white", "orange", "magenta", "yellow", "lime",
			"pink", "gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};

	/** The word race: everyone gets the same item at once, the first to say it right wins. */
	private static final class Race {
		final String item;
		final java.util.Set<UUID> players = new java.util.HashSet<>();
		boolean won;

		Race(String item) {
			this.item = item;
		}
	}

	private static Race race;
	/** Who is the best speaker (most words) among the players online, and who actually wears the crown. */
	private static UUID crownOwner, crown;
	/** 1.3.6: the last "who is asked what" list sent to the players (sent again only when it changes). */
	private static List<String> othersSent = List.of();
	/** Who got the last list (a player who joins gets it too). */
	private static java.util.Set<java.util.UUID> othersTo = java.util.Set.of();
	/** 1.3.6: who was asked the holiday greeting on which day ("2026-12-24"), kept while the server runs. */
	private static final Map<UUID, String> GREETED = new HashMap<>();

	private static final class State {
		Progress progress;
		final Deque<String> queue = new ArrayDeque<>();
		Packets.Challenge active;
		long deadline;
		int nextId = 1;
		long lastSentence;
		/** item id → tick until which it is not asked again (after "drop"). */
		final Map<String, Long> cooldown = new HashMap<>();
		Map<Item, Integer> crafted;
		Map<EntityType<?>, Integer> killed;
		int[] custom;
		ResourceKey<Level> dimension;
		boolean hurt;
		Event pending;
		long quietSince;
		/** Items already carried when the language was chosen: asked, but never taken away. */
		final java.util.Set<String> grace = new java.util.HashSet<>();
		/** A learned item in the inventory whose review is due (null = none). */
		String review;
		/** Tick of the last review (the first one waits a minute after joining). */
		long lastReview;
		/** Wrong answers in a row (hard mode). */
		int misses;
		/** 1.3.9: right answers in a row (graded questions); every 5th gives regeneration, every 10th golden hearts. */
		int combo;
		/** 1.3.6: tick this player was first seen (the holiday greeting waits a minute after joining). */
		long seenAt = -1;
		/** Deaths seen so far (statistic), -1 until first read: a new death means a new Pocket Dictionary. */
		int deaths = -1;
		/** Items failed while hidden (none left to take): taken when they come back into the inventory. */
		final java.util.Set<String> owed = new java.util.HashSet<>();
		/** The creature whose name is being asked (it may run away after a wrong answer). */
		java.util.UUID mob;
		/** Dev mode: a show of every kind of question, nothing is kept or punished while it runs. */
		final Deque<Event> dev = new ArrayDeque<>();
		boolean devActive;
		/** The player paused SayIt (pause key): nothing is asked, reviewed or punished. */
		boolean paused;
		/** A word the player picked in the dictionary: asked again until it is said right (at most DRILL_TRIES times). */
		String drill;
		int drillTries;
		long drillAt;
		/** The villager whose trade screen is open (null = none), and which of its offers is being asked. */
		java.util.UUID tradeWith;
		int tradeOffer = -1;
		/** villager → tick until which its trades are not asked again (one question per villager every few minutes). */
		final Map<java.util.UUID, Long> tradeCooldown = new HashMap<>();
		/** villager → the discount won there (offer index, emeralds off, until which tick): the villager keeps its word. */
		final Map<java.util.UUID, long[]> tradeDeals = new HashMap<>();
		int devTotal;
		/** Everyday action sentences: what the player was doing, and their own pace. */
		final Actions.Watch actions = new Actions.Watch();
		/**
		 * 1.3.1 unlock rules "every" and "held": the items said right since they came into the inventory (with
		 * "permanent" the learned words decide instead), filled at the first look with what is carried and known.
		 */
		final java.util.Set<String> cleared = new java.util.HashSet<>();
		boolean clearedInit;
		/** How many of each item were carried at the last look ("every": more of it means asking again). */
		Map<String, Integer> counts = new HashMap<>();
		/** 1.3.1 exam: the words still to ask, how many were asked and said right, and the ones missed. */
		final Deque<String> exam = new ArrayDeque<>();
		boolean examOn;
		long examAt;
		int examTotal, examRight;
		final List<String> examMissed = new ArrayList<>();
	}

	/** A new language or a reset: what was said under the unlock rule, a running exam and a drill no longer count. */
	private static void freshStart(State s) {
		s.cleared.clear();
		s.clearedInit = false;
		s.counts = new HashMap<>();
		s.exam.clear();
		s.examOn = false;
		s.drill = null;
	}

	/** Is this item known right now, under the server's unlock rule? */
	private static boolean known(State s, String id) {
		return Config.get().unlock.equals("permanent") ? s.progress.words().containsKey(id) : s.cleared.contains(id);
	}

	public static void init() {
		Platform p = Platform.I;
		p.onServerTickEnd(ChallengeManager::tick);
		p.onJoin(ChallengeManager::join);
		p.onLeave(player -> {
			leaveRace(player);
			State s = STATES.remove(player.getUUID());
			if (s != null) {
				s.progress.save(server(player), player.getUUID());
			}
		});
		p.onServerStopped(server -> {
			STATES.clear();
			race = null;
			crown = null;
			crownOwner = null;
		});
		p.onBlockBroken((level, player, pos, state, be) -> {
			if (player instanceof ServerPlayer sp) {
				State s = STATES.get(sp.getUUID());
				Item item = state.getBlock().asItem();
				if (s != null && item != Items.AIR && RANDOM.nextInt(4) == 0) {
					boolean broke = Actions.on(s.actions, s.progress.language) && RANDOM.nextBoolean();
					s.pending = new Event(broke ? "break" : "mine", "item:" + itemId(item));
				}
			}
		});
		p.onEntityAction(ChallengeManager::creatureLocked);
		p.serverboundPacket(Packets.Result.TYPE, ChallengeManager::result);
		p.serverboundPacket(Packets.Practice.TYPE, (pkt, player) -> practice(player, pkt.unused(), pkt.word()));
		p.serverboundPacket(Packets.Wish.TYPE, (pkt, player) -> barterWish(player, pkt.piglin(), pkt.item()));
		p.serverboundPacket(Packets.ChooseLanguage.TYPE, (pkt, player) -> chooseLanguage(player, pkt.code()));
		p.serverboundPacket(Packets.SetPenalty.TYPE, (pkt, player) -> setRules(player, pkt));
		p.serverboundPacket(Packets.SetRules.TYPE, (pkt, player) -> setMoreRules(player, pkt));
		p.serverboundPacket(Packets.ProgressRequest.TYPE, ChallengeManager::progressFile);
		p.serverboundPacket(Packets.SetPause.TYPE, (pkt, player) -> {
			State s = state(player);
			s.paused = pkt.paused();
			if (s.paused && s.active != null && !s.devActive) {
				// a running question just goes away: pausing never costs anything
				Platform.I.sendToPlayer(player, new Packets.Cancel(s.active.id()));
				if (s.active.kind().equals("practice")) {
					if (s.examOn) {
						s.exam.addFirst(s.active.subject()); // asked again once SayIt is resumed
					}
					if (s.active.subject().equals(s.drill)) {
						s.drillAt = server(player).getTickCount();
					}
				}
				s.active = null;
				s.queue.clear();
			}
		});
		p.serverboundPacket(Packets.SetCrown.TYPE, (pkt, player) -> {
			State s = state(player);
			boolean changed = false;
			if (s.progress.hideCrown == pkt.wear()) {
				s.progress.hideCrown = !pkt.wear();
				changed = true;
			}
			if (pkt.level() >= 0 && pkt.level() <= 2 && pkt.level() != s.progress.level) {
				s.progress.level = pkt.level();
				changed = true;
				sync(player);
			}
			if (changed) {
				s.progress.save(server(player), player.getUUID());
			}
			updateCrown(server(player));
		});
	}

	/** Settings screen of an operator: penalty, rewards and hard mode live in the server's config, not the player's. */
	private static void setRules(ServerPlayer player, Packets.SetPenalty rules) {
		if (!List.of(Config.PENALTIES).contains(rules.penalty())) {
			return;
		}
		Config c = Config.get();
		int strikes = Math.max(0, Math.min(10, rules.strikes()));
		if (c.penalty.equals(rules.penalty()) && c.rewards == rules.rewards() && c.strikes == strikes) {
			return;
		}
		if (!isOp(player)) {
			player.sendSystemMessage(Component.translatable("sayitenglish.chat.penalty_denied"));
			return;
		}
		c.penalty = rules.penalty();
		c.rewards = rules.rewards();
		c.strikes = strikes;
		Config.save(c);
	}

	/** The 1.1.9 rules (answer time, extra penalty, repeats, look-at-block): an operator's choice too. */
	private static void setMoreRules(ServerPlayer player, Packets.SetRules rules) {
		if (!List.of(Config.EXTRA_PENALTIES).contains(rules.extraPenalty()) || !List.of(Config.REPEATS).contains(rules.repeat())) {
			return;
		}
		Config c = Config.get();
		int seconds = rules.wordSeconds() == 0 ? 0 : Math.max(4, Math.min(60, rules.wordSeconds()));
		int look = Math.max(0, Math.min(100, rules.lookChance()));
		if (c.wordSeconds == seconds && c.extraPenalty.equals(rules.extraPenalty()) && c.repeat.equals(rules.repeat())
				&& c.lookChance == look && c.reviews == rules.reviews() && c.trades == rules.trades()
				&& c.creatureLock == rules.creatureLock()) {
			return;
		}
		if (!isOp(player)) {
			player.sendSystemMessage(Component.translatable("sayitenglish.chat.penalty_denied"));
			return;
		}
		if (c.wordSeconds != seconds) {
			c.wordSeconds = seconds;
			c.sentenceSeconds = seconds == 0 ? 0 : Math.max(5, Math.min(90, Math.round(seconds * 4 / 3f)));
		}
		c.extraPenalty = rules.extraPenalty();
		c.repeat = rules.repeat();
		c.lookChance = look;
		c.reviews = rules.reviews();
		c.trades = rules.trades();
		c.creatureLock = rules.creatureLock();
		Config.save(c);
	}

	/**
	 * Dev mode (/sayitenglish devmode): every kind of question once, ten seconds each, with long names, so the
	 * panels can be checked for text running into each other. Nothing is learned, taken or rewarded meanwhile.
	 */
	public static int devMode(ServerPlayer player) {
		State s = state(player);
		if (s.progress.language == null) {
			return 0;
		}
		s.dev.clear();
		s.dev.add(new Event("word", "minecraft:stick", ""));
		s.dev.add(new Event("word", "minecraft:light_blue_glazed_terracotta", ""));
		s.dev.add(new Event("review", "minecraft:diamond_pickaxe", ""));
		s.dev.add(new Event("practice", "minecraft:oak_log", ""));
		s.dev.add(new Event("quiz", "minecraft:wheat_seeds", ""));
		s.dev.add(new Event("quiz", "minecraft:polished_blackstone_brick_stairs", ""));
		s.dev.add(new Event("block", "minecraft:chiseled_polished_blackstone", ""));
		s.dev.add(new Event("sentence", "craft", "item:minecraft:crafting_table"));
		s.dev.add(new Event("sentence", "kill", "entity:minecraft:zombie_villager"));
		s.dev.add(new Event("sentence", "nether", ""));
		s.dev.add(new Event("number", "7", "item:minecraft:arrow"));
		s.dev.add(new Event("color", "light_blue", "item:minecraft:light_blue_wool"));
		s.dev.add(new Event("biome", "minecraft:old_growth_spruce_taiga", ""));
		s.dev.add(new Event("mob", "entity.minecraft.zombie_villager", "minecraft:zombie_villager"));
		s.dev.add(new Event("race", "minecraft:enchanted_golden_apple", ""));
		s.devTotal = s.dev.size();
		if (s.active != null) {
			Platform.I.sendToPlayer(player, new Packets.Cancel(s.active.id()));
			s.active = null;
		}
		return s.devTotal;
	}

	/** An operator, or the only player of a single player world (so commands work there without cheats). */
	/**
	 * /sayit ask: a modpack, datapack or command block asks this player a sentence of its own ("I am riding the
	 * train."). The texts are ordinary language keys {@code sayitenglish.s.<stem>.<n>} the pack adds in a resource
	 * pack; listening and scoring are SayIt's. A player whose learned language has no such text is not asked (the
	 * client skips it, nothing is kept or punished).
	 *
	 * @return 1 asked; 0 busy (another question is running, try again later); -1 no language chosen yet or paused;
	 *         -2 the player's SayIt is too old to know custom sentences; -3 unknown item
	 */
	public static int ask(ServerPlayer player, String stem, String itemId) {
		State s = state(player);
		if (s.progress.language == null || s.paused || player.isSpectator()
				|| !Platform.I.canSendTo(player, Packets.Challenge.TYPE)) {
			return -1;
		}
		if ((s.actions.features & Actions.KNOWS) == 0) {
			return -2; // an older client would show the raw key
		}
		String arg = "";
		if (itemId != null && !itemId.isBlank()) {
			Item item = item(itemId.trim());
			if (item == null) {
				return -3;
			}
			arg = "item:" + itemId(item);
		}
		if (s.active != null || s.devActive || !s.dev.isEmpty()) {
			return 0;
		}
		long now = server(player).getTickCount();
		s.lastSentence = now;
		start(player, s, now, "sentence", stem, arg, Config.get().sentenceSeconds);
		return 1;
	}

	public static boolean isOp(ServerPlayer player) {
		MinecraftServer server = server(player);
		if (!server.isDedicatedServer() && server.getPlayerList().getPlayerCount() == 1) {
			return true;
		}
		//? if >1.21.10 {
		return player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
		//?} else {
		/*return player.hasPermissions(2);
		*///?}
	}

	/** The player picked the language to learn: a fresh word list for it (the old language's words are kept). */
	private static void chooseLanguage(ServerPlayer player, String code) {
		if (!Languages.known(code)) {
			return;
		}
		State s = state(player);
		s.progress.language = code;
		freshStart(s);
		s.queue.clear();
		s.cooldown.clear();
		s.active = null;
		s.grace.clear();
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			if (!inv.getItem(i).isEmpty()) {
				s.grace.add(itemId(inv.getItem(i).getItem()));
			}
		}
		s.progress.save(server(player), player.getUUID());
		sync(player);
	}

	private static MinecraftServer server(ServerPlayer player) {
		//? if >=1.21.9 {
		return player.level().getServer();
		//?} else {
		/*return player.server;
		*///?}
	}

	private static State state(ServerPlayer player) {
		return STATES.computeIfAbsent(player.getUUID(), u -> {
			State s = new State();
			s.progress = Progress.load(server(player), u);
			return s;
		});
	}

	/**
	 * The Pocket Dictionary is lost on death: after a respawn the player gets a new one if they have none. Deaths are
	 * read from the player's statistics, so it works the same on every loader. Not asked again (like the first one).
	 */
	private static void respawnDictionary(ServerPlayer player, State s) {
		int deaths = player.getStats().getValue(Stats.CUSTOM.get(Stats.DEATHS));
		if (s.deaths < 0) {
			s.deaths = deaths; // first look after joining: nothing to give
			return;
		}
		if (deaths <= s.deaths || !player.isAlive()) {
			return;
		}
		s.deaths = deaths;
		if (Config.get().dictionaryOnRespawn && SayIt.DICTIONARY != null && count(player, SayIt.DICTIONARY) == 0) {
			s.progress.starterDictionary = true;
			ItemStack book = new ItemStack(SayIt.DICTIONARY);
			if (!player.getInventory().add(book)) {
				drop(player, book);
			}
		}
	}

	private static void join(ServerPlayer player) {
		State s = state(player);
		Platform.I.sendToPlayer(player, new Packets.Cancel(Packets.SERVER_132_ID)); // "this server knows 1.3.2 rules"
		s.progress.name = player.getName().getString();
		s.lastReview = server(player).getTickCount() - Config.get().reviewCooldown * 20L + 60 * 20L;
		if (Config.get().giveDictionary && !s.progress.gotDictionary && SayIt.DICTIONARY != null) {
			s.progress.gotDictionary = true;
			s.progress.starterDictionary = true;
			ItemStack book = new ItemStack(SayIt.DICTIONARY);
			if (!player.getInventory().add(book)) {
				drop(player, book);
			}
			// the dictionary is the first word: it is asked like any other item
		}
		sync(player);
		checkAdvancements(player, s.progress);
		if (Platform.I.canSendTo(player, Packets.Crown.TYPE)) {
			Platform.I.sendToPlayer(player, new Packets.Crown(crown == null ? "" : crown.toString()));
		}
		if (s.progress.language == null && Platform.I.canSendTo(player, Packets.AskLanguage.TYPE)) {
			Platform.I.sendToPlayer(player, new Packets.AskLanguage(0));
		}
	}

	public static void sync(ServerPlayer player) {
		if (!Platform.I.canSendTo(player, Packets.Sync.TYPE)) {
			return;
		}
		Progress pr = state(player).progress;
		List<String> w = new ArrayList<>(pr.words().keySet());
		List<Integer> sc = new ArrayList<>(pr.words().values());
		List<Long> due = new ArrayList<>(w.size());
		List<Integer> steps = new ArrayList<>(w.size());
		for (String id : w) {
			Progress.Review r = pr.reviews().get(id);
			due.add(r == null ? 0L : Reviews.mastered(r) ? -1L : r.due);
			steps.add(r == null ? 0 : r.step);
		}
		Platform.I.sendToPlayer(player, new Packets.Sync(pr.language == null ? "" : pr.language, w, sc, due, steps, pr.sentences,
				pr.lost, streak(pr), pr.level, new ArrayList<>(pr.mobs()), goals(pr)));
	}

	// ------------------------------------------------------------------ tick

	private static void tick(MinecraftServer server) {
		long now = server.getTickCount();
		// every 5 ticks (a quarter second): a new item or the next word in the queue shows up almost at once
		if (now % 5 != 0) {
			return;
		}
		if (now % 100 == 0) {
			updateCrown(server);
		}
		if (now % 20 == 0) {
			sendOthers(server);
		}
		Barter.tick(server, now);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			// players without the mod on their client are never asked (and never punished)
			if (!Platform.I.canSendTo(player, Packets.Challenge.TYPE) || player.isSpectator()) {
				continue;
			}
			State s = state(player);
			respawnDictionary(player, s);
			if (s.progress.language == null) {
				continue; // nothing is asked until a language has been chosen
			}
			if (now % 40 == 0) {
				checkDragon(player, s);
			}
			if (s.paused && !s.devActive && s.dev.isEmpty()) {
				continue; // paused by the player
			}
			if (s.devActive || !s.dev.isEmpty()) {
				if (s.active != null) {
					if (now > s.deadline) {
						finish(player, s, 0, "");
					}
				} else if (!s.dev.isEmpty()) {
					Event e = s.dev.poll();
					s.devActive = true;
					player.sendSystemMessage(Component.literal("[SayIt dev] " + (s.devTotal - s.dev.size()) + "/" + s.devTotal
							+ "  " + e.kind() + "  " + e.subject() + (e.arg().isEmpty() ? "" : "  " + e.arg()))
							.withStyle(net.minecraft.ChatFormatting.AQUA));
					start(player, s, now, e.kind(), e.subject(), e.arg(), 10);
				} else {
					s.devActive = false;
					player.sendSystemMessage(Component.literal("[SayIt dev] done").withStyle(net.minecraft.ChatFormatting.AQUA));
				}
				continue;
			}
			if (s.drill != null && s.active == null && now >= s.drillAt) {
				start(player, s, now, "practice", s.drill, "", Config.get().wordSeconds);
			}
			trade(player, s, now);
			scanInventory(player, s, now);
			if (s.active != null) {
				if (now > s.deadline) {
					finish(player, s, 0, "");
				}
				continue;
			}
			if (s.examOn) {
				// an exam runs: one question after another, nothing else in between
				if (now >= s.examAt) {
					if (!s.exam.isEmpty()) {
						start(player, s, now, "practice", s.exam.poll(), "", Config.get().wordSeconds);
					} else {
						endExam(player, s);
					}
				}
				continue;
			}
			if (!s.queue.isEmpty()) {
				String id = s.queue.poll();
				Item item = item(id);
				if (item != null && count(player, item) > 0 && !known(s, id)) {
					start(player, s, now, "word", id, "", Config.get().wordSeconds);
				}
				continue;
			}
			Config rc = Config.get();
			if (rc.reviews && s.review != null && now - s.lastReview > rc.reviewCooldown * 20L
					&& now - s.lastSentence > 30 * 20L) {
				Item item = item(s.review);
				if (item != null && count(player, item) > 0) {
					s.lastReview = now;
					s.lastSentence = now; // no sentence right after a review
					start(player, s, now, "review", s.review, "", rc.wordSeconds);
					s.review = null;
					continue;
				}
			}
			// "often": a learned item in the inventory comes back as a practice word every minute and a half
			if (rc.repeat.equals("often") && now - s.lastReview > 90 * 20L && now - s.lastSentence > 30 * 20L) {
				List<String> carried = learnedCarried(player, s);
				if (!carried.isEmpty()) {
					s.lastReview = now;
					s.lastSentence = now;
					start(player, s, now, "practice", carried.get(RANDOM.nextInt(carried.size())), "", rc.wordSeconds);
					continue;
				}
			}
			// 1.3.6: the holiday greeting, once a day per player, a minute after joining (never punished)
			if (s.seenAt < 0) {
				s.seenAt = now;
			}
			String greet = Config.get().holidays ? Holiday.greeting() : null;
			if (greet != null && now - s.seenAt > 60 * 20L && now - s.lastSentence > 20 * 20L
					&& !java.time.LocalDate.now().toString().equals(GREETED.get(player.getUUID()))) {
				GREETED.put(player.getUUID(), java.time.LocalDate.now().toString());
				s.lastSentence = now;
				start(player, s, now, "sentence", greet, "", Math.max(15, Config.get().sentenceSeconds));
				continue;
			}
			if (now % 40 == 0) {
				Event e = watch(player, s, now);
				Config c = Config.get();
				if (e != null && (c.sentences || !e.kind().equals("sentence"))
						&& now - s.lastSentence > c.sentenceCooldown * 20L) {
					s.lastSentence = now;
					if (e.kind().equals("sentence") && Actions.isAction(e.subject())) {
						Actions.asked(s.actions, e.subject(), now);
					}
					start(player, s, now, e.kind(), e.subject(), e.arg(),
							e.kind().equals("sentence") ? c.sentenceSeconds : c.wordSeconds);
				}
			}
		}
	}

	/**
	 * The trade screen: when a villager's trades open, one of the things it sells is asked ("say it to the villager");
	 * said right, that trade gets cheaper for a whole Minecraft day (20 minutes). Never punished.
	 */
	private static void trade(ServerPlayer player, State s, long now) {
		if (!(player.containerMenu instanceof net.minecraft.world.inventory.MerchantMenu)) {
			s.tradeWith = null;
			return;
		}
		if (s.active != null || s.tradeWith != null || !Config.get().trades) {
			return;
		}
		var trader = Compat.tradingWith(player);
		if (trader == null) {
			return;
		}
		s.tradeWith = trader.getUUID();
		// a discount won earlier stays for the rest of the day (the villager resets special prices when the screen closes)
		long[] deal = s.tradeDeals.get(trader.getUUID());
		if (deal != null) {
			if (deal[2] <= now) {
				s.tradeDeals.remove(trader.getUUID());
			} else if (player.containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu
					&& deal[0] < trader.getOffers().size()) {
				trader.getOffers().get((int) deal[0]).addToSpecialPriceDiff((int) -deal[1]);
				player.sendMerchantOffers(menu.containerId, trader.getOffers(), Compat.traderLevel(trader), trader.getVillagerXp(),
						trader.showProgressBar(), trader.canRestock());
			}
		}
		Long until = s.tradeCooldown.get(trader.getUUID());
		if (until != null && until > now) {
			return;
		}
		var offers = trader.getOffers();
		List<Integer> choices = new ArrayList<>();
		for (int i = 0; i < offers.size(); i++) {
			var offer = offers.get(i);
			if (!offer.isOutOfStock() && !offer.getResult().isEmpty() && offer.getBaseCostA().getCount() > 1) {
				choices.add(i);
			}
		}
		if (choices.isEmpty()) {
			return;
		}
		int pick = choices.get(RANDOM.nextInt(choices.size()));
		s.tradeOffer = pick;
		s.tradeCooldown.put(trader.getUUID(), now + 20L * 60 * 5);
		start(player, s, now, "trade", itemId(offers.get(pick).getResult().getItem()), String.valueOf(pick),
				Config.get().wordSeconds == 0 ? 20 : Config.get().wordSeconds + 4);
	}

	/** A right answer at the trade screen: that trade costs less while the screen is open (the villager is pleased). */
	private static void tradeDiscount(ServerPlayer player, State s, Packets.Challenge c) {
		var trader = Compat.tradingWith(player);
		if (trader == null || !trader.getUUID().equals(s.tradeWith)
				|| !(player.containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu)) {
			return; // the screen was closed meanwhile
		}
		int index;
		try {
			index = Integer.parseInt(c.arg());
		} catch (NumberFormatException e) {
			return;
		}
		var offers = trader.getOffers();
		if (index < 0 || index >= offers.size()) {
			return;
		}
		var offer = offers.get(index);
		int cost = offer.getBaseCostA().getCount();
		int off = Math.min(cost - 1, Math.max(1, Math.round(cost * 0.3f)));
		offer.addToSpecialPriceDiff(-off);
		s.tradeDeals.put(trader.getUUID(), new long[] {index, off, ((net.minecraft.server.level.ServerLevel) player.level()).getServer().getTickCount() + 24000L});
		player.sendMerchantOffers(menu.containerId, offers, Compat.traderLevel(trader), trader.getVillagerXp(),
				trader.showProgressBar(), trader.canRestock());
		player.sendSystemMessage(Component.translatable("sayitenglish.chat.trade_discount",
				offer.getResult().getHoverName(), off, offer.getBaseCostA().getHoverName()).withStyle(net.minecraft.ChatFormatting.GREEN));
	}

	/** Learned items the player carries right now (each once). */
	private static List<String> learnedCarried(ServerPlayer player, State s) {
		Inventory inv = player.getInventory();
		java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack st = inv.getItem(i);
			if (!st.isEmpty()) {
				String id = itemId(st.getItem());
				if (s.progress.words().containsKey(id)) {
					out.add(id);
				}
			}
		}
		return new ArrayList<>(out);
	}

	/**
	 * The block the player looks at (5 blocks), when its item has not been learned yet: a "block" question
	 * (asked like an item name; a wrong answer never takes anything, only the extra penalties apply).
	 */
	private static Event lookedAtBlock(ServerPlayer player, State s, long now) {
		net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
		net.minecraft.world.phys.Vec3 end = eye.add(player.getLookAngle().scale(5.0));
		net.minecraft.world.phys.BlockHitResult hit = player.level().clip(new net.minecraft.world.level.ClipContext(eye, end,
				net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		if (hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
			return null;
		}
		Item item = player.level().getBlockState(hit.getBlockPos()).getBlock().asItem();
		if (item == Items.AIR) {
			return null;
		}
		String id = itemId(item);
		Long until = s.cooldown.get(id);
		if (s.progress.words().containsKey(id) || s.queue.contains(id) || Config.get().exempt.contains(id)
				|| (until != null && until > now)) {
			return null;
		}
		return new Event("block", id, "");
	}

	/** Queues every item in the inventory that has not been said yet. */
	private static void scanInventory(ServerPlayer player, State s, long now) {
		Inventory inv = player.getInventory();
		List<String> exempt = Config.get().exempt;
		// the free starting dictionary is not asked while it stays with the player; once it is gone (dropped,
		// put in a chest) the grace ends, and getting a dictionary again asks its name like any other item
		if (s.progress.starterDictionary && SayIt.DICTIONARY != null && count(player, SayIt.DICTIONARY) == 0) {
			s.progress.starterDictionary = false;
			s.progress.save(server(player), player.getUUID());
		}
		long clock = System.currentTimeMillis();
		boolean scheduled = false, banTaken = false;
		unlockRule(player, s);
		s.review = null;
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack st = inv.getItem(i);
			if (st.isEmpty()) {
				continue;
			}
			String learned = itemId(st.getItem());
			if (s.owed.remove(learned)) {
				collectOwed(player, learned);
				continue;
			}
			if (Config.get().penalty.equals("wipe") && s.progress.banned().contains(learned)
					&& !s.progress.words().containsKey(learned)) {
				// HARDCORE: a wiped item is banned; it never stays in the inventory again
				int n = deleteAll(player, st.getItem());
				s.progress.lost += n;
				banTaken = true;
				// with an English fallback: a SayIt older than 1.3.0 has no such text and would show the raw key
				player.sendSystemMessage(Component.translatableWithFallback("sayitenglish.chat.banned",
						"%s is banned (Hardcore) and was taken.", new ItemStack(st.getItem()).getHoverName()));
				continue;
			}
			if (s.progress.words().containsKey(learned) && known(s, learned)) {
				// words learned before reviews existed get their first review a day after they are first seen
				Progress.Review r = s.progress.reviews().get(learned);
				if (r == null) {
					s.progress.reviews().put(learned, Reviews.learned(clock));
					scheduled = true;
				} else if (s.review == null && Reviews.due(r, clock)
						&& (s.active == null || !s.active.subject().equals(learned))) {
					s.review = learned;
				}
				continue;
			}
			if (s.progress.starterDictionary && st.is(SayIt.DICTIONARY)) {
				continue;
			}
			String id = itemId(st.getItem());
			if (known(s, id) || s.queue.contains(id) || exempt.contains(id)
					|| (s.active != null && !s.active.kind().equals("sentence") && s.active.subject().equals(id))) {
				continue;
			}
			Long until = s.cooldown.get(id);
			if (until != null && until > now) {
				continue;
			}
			s.queue.add(id);
		}
		if (scheduled || banTaken) {
			s.progress.save(server(player), player.getUUID());
		}
		if (banTaken) {
			sync(player); // the "lost" count on the client
		}
	}

	/**
	 * 1.3.1 unlock rules. "held": an item that left the inventory is unknown again. "every": an item whose count went
	 * up (picked up, crafted) is unknown again. At the first look everything carried and learned counts as said.
	 */
	private static void unlockRule(ServerPlayer player, State s) {
		String rule = Config.get().unlock;
		if (rule.equals("permanent")) {
			s.clearedInit = false; // switching to another rule later starts from what is carried then
			return;
		}
		Map<String, Integer> now = new HashMap<>();
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack st = inv.getItem(i);
			if (!st.isEmpty()) {
				now.merge(itemId(st.getItem()), st.getCount(), Integer::sum);
			}
		}
		ItemStack carried = player.containerMenu.getCarried();
		if (!carried.isEmpty()) {
			now.merge(itemId(carried.getItem()), carried.getCount(), Integer::sum);
		}
		if (!s.clearedInit) {
			s.cleared.clear();
			for (String id : now.keySet()) {
				if (s.progress.words().containsKey(id)) {
					s.cleared.add(id);
				}
			}
			s.clearedInit = true;
		} else if (rule.equals("held")) {
			s.cleared.retainAll(now.keySet());
		} else {
			for (Map.Entry<String, Integer> e : now.entrySet()) {
				if (e.getValue() > s.counts.getOrDefault(e.getKey(), 0)
						&& (s.active == null || !s.active.subject().equals(e.getKey()))) {
					s.cleared.remove(e.getKey());
				}
			}
		}
		s.counts = now;
	}

	/** Looks at what changed since last time and returns something worth a sentence (or null). */
	private static Event watch(ServerPlayer player, State s, long now) {
		List<Event> events = new ArrayList<>();
		// crafting, and for action sentences items used (eaten, placed) and dropped: one pass over the item registry
		boolean actions = Actions.on(s.actions, s.progress.language);
		Map<Item, Integer> crafted = new HashMap<>();
		Map<Item, Integer> used = actions ? new HashMap<>() : null, dropped = actions ? new HashMap<>() : null;
		for (Item item : BuiltInRegistries.ITEM) {
			int v = player.getStats().getValue(Stats.ITEM_CRAFTED.get(item));
			if (v > 0) {
				crafted.put(item, v);
			}
			if (actions) {
				int u = player.getStats().getValue(Stats.ITEM_USED.get(item));
				if (u > 0) {
					used.put(item, u);
				}
				int d = player.getStats().getValue(Stats.ITEM_DROPPED.get(item));
				if (d > 0) {
					dropped.put(item, d);
				}
			}
		}
		boolean furnace = player.containerMenu instanceof net.minecraft.world.inventory.AbstractFurnaceMenu;
		if (s.crafted != null) {
			for (Map.Entry<Item, Integer> e : crafted.entrySet()) {
				if (e.getValue() > s.crafted.getOrDefault(e.getKey(), 0)) {
					// taking food out of a furnace counts as crafting it: with action sentences on, it is cooking
					boolean cook = actions && furnace && Actions.cooked(e.getKey());
					// 1.3.12: metal, glass or bricks out of a furnace; while that sentence rests, the ordinary one is asked
					boolean smelt = actions && furnace && (s.actions.features & Actions.KNOWS_SMELT) != 0
							&& Actions.smelted(e.getKey()) && Actions.ready(s.actions, "smelt", now);
					events.add(new Event(cook ? "cook" : smelt ? "smelt" : "craft", "item:" + itemId(e.getKey())));
				}
			}
		}
		s.crafted = crafted;
		// fighting
		Map<EntityType<?>, Integer> killed = new HashMap<>();
		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			int v = player.getStats().getValue(Stats.ENTITY_KILLED.get(type));
			if (v > 0) {
				killed.put(type, v);
			}
		}
		if (s.killed != null) {
			for (Map.Entry<EntityType<?>, Integer> e : killed.entrySet()) {
				if (e.getValue() > s.killed.getOrDefault(e.getKey(), 0)) {
					events.add(new Event("kill", "entity:" + BuiltInRegistries.ENTITY_TYPE.getKey(e.getKey())));
				}
			}
		}
		s.killed = killed;
		// sleeping, fishing, breeding, trading, enchanting
		int[] custom = new int[CUSTOM_STATS.length];
		for (int i = 0; i < CUSTOM_STATS.length; i++) {
			custom[i] = player.getStats().getValue(Stats.CUSTOM.get(CUSTOM_STATS[i]));
			if (s.custom != null && custom[i] > s.custom[i]) {
				events.add(new Event(CUSTOM_STEMS[i], ""));
			}
		}
		s.custom = custom;
		// travelling
		ResourceKey<Level> dim = player.level().dimension();
		if (s.dimension != null && !dim.equals(s.dimension)) {
			events.add(new Event(dim.equals(Level.NETHER) ? "nether" : dim.equals(Level.END) ? "end" : "overworld", ""));
		}
		s.dimension = dim;
		// getting hurt
		boolean hurt = player.getHealth() <= 6;
		if (hurt && !s.hurt) {
			events.add(new Event("hurt", ""));
		}
		s.hurt = hurt;
		if (s.pending != null) {
			events.add(s.pending);
			s.pending = null;
		}
		// everyday actions: swimming, riding, eating … (looked at always, so a change is never stale)
		for (String[] a : Actions.look(player, s.actions, actions, used, dropped)) {
			events.add(new Event(a[0], a[1]));
		}
		events.removeIf(e -> e.kind().equals("sentence") && Actions.isAction(e.subject())
				&& !(actions && Actions.ready(s.actions, e.subject(), now)));
		// a biome whose name has not been said yet
		if (Config.get().biomes) {
			var key = player.level().getBiome(player.blockPosition()).unwrapKey();
			if (key.isPresent()) {
				//? if >1.21.10 {
				String biome = key.get().identifier().toString();
				//?} else {
				/*String biome = key.get().location().toString();
				*///?}
				if (biome.startsWith("minecraft:") && !s.progress.biomes().contains(biome)) {
					events.add(new Event("biome", biome, ""));
				}
			}
		}
		// the block being looked at, now and then (Game rules › Look at a block)
		int look = Config.get().lookChance;
		if (look > 0 && RANDOM.nextInt(100) < look) {
			Event e = lookedAtBlock(player, s, now);
			if (e != null) {
				events.add(e);
			}
		}
		// a creature met for the first time (a Pokemon's own species name with Cobblemon)
		if (Config.get().creatures) {
			Event e = newCreature(player, s, now);
			if (e != null) {
				events.add(e);
			}
		}
		events.removeIf(e -> !allowed(s.progress.level, e));
		if (!events.isEmpty()) {
			s.quietSince = now;
			return events.get(RANDOM.nextInt(events.size()));
		}
		// nothing happened for a while: a sentence about the surroundings
		if (now - s.quietSince > Config.get().sentenceCooldown * 40L) {
			s.quietSince = now;
			Level level = player.level();
			List<Event> quiet = new ArrayList<>();
			if (level.isRaining()) {
				quiet.add(new Event("rain", ""));
			} else {
				//? if >=1.21.5 {
				boolean night = level.isDarkOutside();
				//?} else {
				/*boolean night = level.isNight();
				*///?}
				quiet.add(new Event(night ? "night" : "day", ""));
			}
			// how many of something you carry, and colours
			Inventory inv = player.getInventory();
			List<Event> numbers = new ArrayList<>(), colors = new ArrayList<>();
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack st = inv.getItem(i);
				if (st.isEmpty()) {
					continue;
				}
				String id = itemId(st.getItem());
				if (st.getCount() >= 2 && st.getCount() <= 10) {
					numbers.add(new Event("number", String.valueOf(st.getCount()), "item:" + id));
				}
				String color = colorOf(id);
				if (color != null) {
					colors.add(new Event("color", color, "item:" + id));
				}
			}
			Config cfg = Config.get();
			if (cfg.numbers && !numbers.isEmpty()) {
				quiet.add(numbers.get(RANDOM.nextInt(numbers.size())));
			}
			if (cfg.colors && !colors.isEmpty()) {
				quiet.add(colors.get(RANDOM.nextInt(colors.size())));
			}
			quiet.removeIf(e -> !allowed(s.progress.level, e));
			return quiet.isEmpty() ? null : quiet.get(RANDOM.nextInt(quiet.size()));
		}
		return null;
	}

	/**
	 * The nearest creature in sight (8 blocks) whose name has not been said yet, as a "mob" question: subject = the
	 * translation key of its name ("entity.minecraft.cow", or with Cobblemon "cobblemon.species.pikachu.name"),
	 * arg = its entity type (for the icon). Named or nicknamed creatures (a plain text name) are skipped.
	 */
	private static Event newCreature(ServerPlayer player, State s, long now) {
		net.minecraft.world.entity.LivingEntity best = null;
		String bestKey = null;
		double bestDist = Double.MAX_VALUE;
		for (net.minecraft.world.entity.LivingEntity e : player.level().getEntitiesOfClass(
				net.minecraft.world.entity.LivingEntity.class, player.getBoundingBox().inflate(8))) {
			if (e == player || e instanceof net.minecraft.world.entity.player.Player
					|| e instanceof net.minecraft.world.entity.decoration.ArmorStand || !e.isAlive() || e.isInvisible()) {
				continue;
			}
			String key = nameKey(e.getName());
			if (key == null || !(key.startsWith("entity.") || key.contains(".species.")) || s.progress.mobs().contains(key)) {
				continue;
			}
			Long until = s.cooldown.get("mob:" + key);
			if (until != null && until > now) {
				continue;
			}
			double d = e.distanceToSqr(player);
			if (d < bestDist && player.hasLineOfSight(e)) {
				best = e;
				bestKey = key;
				bestDist = d;
			}
		}
		if (best == null) {
			return null;
		}
		s.mob = best.getUUID();
		return new Event("mob", bestKey, BuiltInRegistries.ENTITY_TYPE.getKey(best.getType()).toString());
	}

	/**
	 * Bestiary rule (Config.creatureLock): an animal whose name has not been said yet cannot be hit, tamed, bred or
	 * fed; its name is asked instead. Hostile creatures can always be fought (being stuck would be deadly): their
	 * name is asked at the first hit. Pets, named creatures and other players are never locked.
	 */
	private static boolean creatureLocked(net.minecraft.world.entity.player.Player p, net.minecraft.world.entity.Entity target, boolean attack) {
		if (!(p instanceof ServerPlayer player) || !Config.get().creatureLock
				|| !(target instanceof net.minecraft.world.entity.LivingEntity living)
				|| target instanceof net.minecraft.world.entity.player.Player
				|| target instanceof net.minecraft.world.entity.decoration.ArmorStand
				|| (target instanceof net.minecraft.world.entity.TamableAnimal pet && pet.isTame())) {
			return false;
		}
		State s = STATES.get(player.getUUID());
		if (s == null || s.progress.language == null || s.paused || s.devActive
				|| !Platform.I.canSendTo(player, Packets.Challenge.TYPE)) {
			return false;
		}
		String key = nameKey(living.getName());
		if (key == null || !(key.startsWith("entity.") || key.contains(".species.")) || s.progress.mobs().contains(key)) {
			return false;
		}
		long now = server(player).getTickCount();
		boolean hostile = target instanceof net.minecraft.world.entity.monster.Enemy;
		if (s.active == null) {
			s.mob = living.getUUID();
			start(player, s, now, "mob", key, BuiltInRegistries.ENTITY_TYPE.getKey(living.getType()).toString(),
					Config.get().wordSeconds == 0 ? 20 : Config.get().wordSeconds);
		}
		if (hostile) {
			return false;
		}
		Long told = s.cooldown.get("lock-told");
		if (told == null || told < now) {
			s.cooldown.put("lock-told", now + 60);
			player.sendSystemMessage(Component.translatable("sayitenglish.chat.say_creature_first", living.getName())
					.withStyle(net.minecraft.ChatFormatting.GOLD));
		}
		return true;
	}

	/** The first translation key in a name (null for a plain text name, like one from a name tag). */
	private static String nameKey(Component name) {
		if (name.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t) {
			return t.getKey();
		}
		for (Component sibling : name.getSiblings()) {
			String key = nameKey(sibling);
			if (key != null) {
				return key;
			}
		}
		return null;
	}

	/**
	 * A wrong name with the "delete" or "drop" penalty: the creature runs away (vanishes in a puff). Never someone's
	 * pet or Pokemon, a named, leashed or ridden creature, or a boss.
	 */
	private static void flee(ServerPlayer player, java.util.UUID id) {
		if (id == null || !(player.level() instanceof net.minecraft.server.level.ServerLevel level)
				|| !(level.getEntity(id) instanceof net.minecraft.world.entity.Mob mob)) {
			return;
		}
		if (!mob.isAlive() || mob.hasCustomName() || mob.isLeashed() || mob.isPassenger() || mob.isVehicle()
				|| mob.isPersistenceRequired() || mob.distanceToSqr(player) > 48 * 48
				|| (mob instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame())
				|| mob instanceof net.minecraft.world.entity.boss.wither.WitherBoss
				|| mob instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon
				|| mob instanceof net.minecraft.world.entity.monster.warden.Warden
				|| mob instanceof net.minecraft.world.entity.monster.ElderGuardian) {
			return;
		}
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, mob.getX(), mob.getY() + mob.getBbHeight() / 2,
				mob.getZ(), 20, mob.getBbWidth() / 2, mob.getBbHeight() / 3, mob.getBbWidth() / 2, 0.02);
		player.sendSystemMessage(Component.translatable("sayitenglish.chat.fled", mob.getName()));
		mob.discard();
	}

	/** Sentences about places (the Nether, the End, back home): asked from the intermediate level on. */
	private static final List<String> PLACES = List.of("nether", "end", "overworld");

	/**
	 * Is this asked at the player's level? Beginner: nothing besides item names (and reviews). Intermediate: places,
	 * biomes, numbers and colours. Advanced: everything.
	 */
	private static boolean allowed(int level, Event e) {
		if (e.kind().equals("block")) {
			return true; // an item name, like the ones from the inventory
		}
		if (level >= 2) {
			return true;
		}
		if (level <= 0) {
			return false;
		}
		if (e.kind().equals("sentence") && Actions.isAction(e.subject())) {
			return true; // short everyday sentences: from the intermediate level on
		}
		return !e.kind().equals("sentence") || PLACES.contains(e.subject());
	}

	// ------------------------------------------------------------------ challenge flow

	private static void start(ServerPlayer player, State s, long now, String kind, String subject, String arg, int seconds) {
		Packets.Challenge c = new Packets.Challenge(s.nextId++, kind, subject, arg, seconds, Config.get().passScore);
		s.active = c;
		// action sentences are only looked at between questions: start their item and food baselines again, so
		// blocks placed or food eaten during this question are not told as new a minute later
		s.actions.used = null;
		s.actions.dropped = null;
		s.actions.food = -1;
		// the client reports the result itself; this is only a safety net if it never answers
		// room for the client's extras: the clock waits while a speech model loads, and a question where nothing at
		// all was heard gets a second round
		s.deadline = now + ((seconds == 0 ? Config.NO_TIMER_LIMIT : seconds * 2L) + 35L) * 20L;
		Platform.I.sendToPlayer(player, c);
	}

	private static final int DRILL_TRIES = 6;

	/**
	 * A practice word from the dictionary, or (quiz) a multiple-choice question about a learned word. A word the
	 * player picked is asked until it is said right.
	 */
	/** 1.3.6: a wish to a piglin: its name is asked (said right, the piglin is more likely to throw it). */
	private static void barterWish(ServerPlayer player, int entityId, String item) {
		State s = state(player);
		if (s.active != null || s.paused || s.examOn || s.progress.language == null || !Barter.ITEMS.containsKey(item)) {
			return;
		}
		net.minecraft.world.entity.Entity e = player.level().getEntity(entityId);
		if (!Barter.isPiglin(e) || e.distanceTo(player) > 10) {
			return;
		}
		start(player, s, server(player).getTickCount(), "barter", item, e.getUUID().toString(),
				Config.get().wordSeconds == 0 ? 20 : Config.get().wordSeconds + 4);
	}

	private static void practice(ServerPlayer player, int what, String picked) {
		if (what == Packets.EXAM) {
			startExam(player, picked);
			return;
		}
		boolean quiz = what == 1;
		State s = state(player);
		if (s.active != null || s.paused || s.examOn || s.progress.words().isEmpty()) {
			return;
		}
		List<String> words = new ArrayList<>(s.progress.words().keySet());
		String id = words.get(RANDOM.nextInt(words.size()));
		if (!quiz && picked != null && s.progress.words().containsKey(picked)) {
			id = picked;
			s.drill = picked;
			s.drillTries = 1;
			s.drillAt = Long.MAX_VALUE; // asked right now; the next try is set when this one ends
		} else {
			s.drill = null;
		}
		start(player, s, server(player).getTickCount(), quiz ? "quiz" : "practice", id, "", Config.get().wordSeconds);
	}

	private static void result(Packets.Result r, ServerPlayer player) {
		State s = state(player);
		if (r.id() == Packets.FEATURES_ID) {
			s.actions.features = r.score();
			return;
		}
		if (r.id() == Packets.PASS_SCORE_ID) {
			Config c = Config.get();
			int pass = Math.max(30, Math.min(100, r.score()));
			if (pass != c.passScore) {
				if (!isOp(player)) {
					player.sendSystemMessage(Component.translatable("sayitenglish.chat.penalty_denied"));
					return;
				}
				c.passScore = pass;
				Config.save(c);
			}
			return;
		}
		if (r.id() == Packets.EXAM_ID) {
			startExam(player, r.heard());
			return;
		}
		if (r.id() == Packets.UNLOCK_ID) {
			Config c = Config.get();
			String rule = Config.UNLOCKS[Math.max(0, Math.min(Config.UNLOCKS.length - 1, r.score()))];
			if (!rule.equals(c.unlock)) {
				if (!isOp(player)) {
					player.sendSystemMessage(Component.translatable("sayitenglish.chat.penalty_denied"));
					return;
				}
				c.unlock = rule;
				Config.save(c);
			}
			return;
		}
		if (s.active == null || s.active.id() != r.id()) {
			return;
		}
		if (r.score() < 0) {
			// skipped by the client: the learned language has no such sentence, so none of them are asked in it
			if (s.active.kind().equals("sentence") && Actions.isAction(s.active.subject())) {
				s.actions.missingIn = s.progress.language;
			}
			s.active = null;
			return;
		}
		finish(player, s, Math.max(0, Math.min(100, r.score())), r.heard());
	}

	private static void finish(ServerPlayer player, State s, int score, String heard) {
		Packets.Challenge c = s.active;
		s.active = null;
		if (s.devActive) {
			return; // dev mode: only a look at the panels, nothing is kept
		}
		Config cfg = Config.get();
		boolean passed = score >= c.passScore();
		Progress pr = s.progress;
		countRun(player, pr, c, passed);
		// under the "every" / "held" unlock rules a learned word is asked again as a "word": that is no new word
		boolean relearn = c.kind().equals("word") && pr.words().containsKey(c.subject());
		if (passed) {
			passedToday(player, pr);
			if (!relearn) {
				dailyGoal(player, pr, c.kind());
			}
		}
		// items carried when the language was chosen are asked but never punished
		boolean graceKept = !passed && c.kind().equals("word") && s.grace.contains(c.subject());
		switch (c.kind()) {
			case "word" -> {
				Item item = item(c.subject());
				if (passed || cfg.penalty.equals("none") || s.grace.remove(c.subject())) {
					s.cleared.add(c.subject());
					if (relearn) {
						// asked again (unlock rule): its best score and review step stay
						if (passed) {
							pr.words().merge(c.subject(), score, Math::max);
						}
					} else {
						pr.words().put(c.subject(), score);
						pr.reviews().put(c.subject(), Reviews.learned(System.currentTimeMillis()));
					}
				} else if (cfg.penalty.equals("effects") || cfg.penalty.equals("hearts") || cfg.penalty.equals("explosion")
						|| cfg.penalty.equals("mobs")) {
					// the item stays (the penalty hits the player instead) and is asked again in a minute
					s.cooldown.put(c.subject(), (long) server(player).getTickCount() + 1200);
				} else if (item != null && cfg.penalty.equals("wipe") && !relearn) {
					// HARDCORE: taken, every dropped stack of it nearby goes too, and it stays banned
					int n = deleteAll(player, item) + wipeNearby(player, item);
					pr.lost += n;
					pr.banned().add(c.subject());
					player.sendSystemMessage(Component.translatableWithFallback("sayitenglish.chat.wiped",
							"%1$s was wiped from the world around you and is now banned (best try: %2$s%%).",
							new ItemStack(item).getHoverName(), score,
							Languages.of(pr.language == null ? "en" : pr.language).selfName()));
				} else if (item != null) {
					int n = cfg.penalty.equals("drop") ? dropAll(player, item) : deleteAll(player, item);
					if (n == 0) {
						s.owed.add(c.subject()); // hidden in a chest during the question: taken when it comes back
					}
					pr.lost += n;
					// no cooldown: getting the same item again (picking up the dropped stack, crafting another) asks again
					player.sendSystemMessage(Component.translatable(
							cfg.penalty.equals("drop") ? "sayitenglish.chat.dropped" : "sayitenglish.chat.deleted",
							new ItemStack(item).getHoverName(), score,
							Languages.of(pr.language == null ? "en" : pr.language).selfName()));
				}
			}
			case "sentence" -> {
				if (passed) {
					pr.sentences++;
					player.giveExperiencePoints(cfg.sentenceXp);
					if (Holiday.isGreeting(c.subject())) {
						holidayGift(player, c.subject());
					}
				}
			}
			case "review" -> {
				// never punished: a miss only brings the word back sooner
				Progress.Review r = pr.reviews().computeIfAbsent(c.subject(), k -> Reviews.learned(System.currentTimeMillis()));
				Item item = item(c.subject());
				Component name = item == null ? Component.literal(c.subject()) : new ItemStack(item).getHoverName();
				if (passed) {
					pr.words().merge(c.subject(), score, Math::max);
					player.giveExperiencePoints(Math.max(1, cfg.sentenceXp / 3));
					int days = Reviews.passed(r, System.currentTimeMillis());
					player.sendSystemMessage(days < 0
							? Component.translatable("sayitenglish.chat.review_mastered", name)
							: Component.translatable("sayitenglish.chat.review_next", name, days));
				} else {
					int days = Reviews.missed(r, System.currentTimeMillis());
					player.sendSystemMessage(Component.translatable("sayitenglish.chat.review_again", name, days));
				}
			}
			case "race" -> {
				if (passed && !pr.words().containsKey(c.subject())) {
					pr.words().put(c.subject(), score);
					pr.reviews().put(c.subject(), Reviews.learned(System.currentTimeMillis()));
				}
				if (passed) {
					s.cleared.add(c.subject());
				}
				raceResult(player, c, passed, score);
			}
			case "number", "color" -> {
				if (passed) {
					player.giveExperiencePoints(Math.max(1, cfg.sentenceXp / 2));
				}
			}
			case "biome" -> {
				if (passed) {
					pr.biomes().add(c.subject());
					player.giveExperiencePoints(cfg.sentenceXp);
				}
			}
			case "barter" -> {
				if (passed) {
					if (!pr.words().containsKey(c.subject())) {
						pr.words().put(c.subject(), score);
						pr.reviews().put(c.subject(), Reviews.learned(System.currentTimeMillis()));
					}
					s.cleared.add(c.subject());
					try {
						Barter.wish(player, UUID.fromString(c.arg()), c.subject(), server(player).getTickCount());
					} catch (IllegalArgumentException ignored) {
					}
				}
			}
			case "trade" -> {
				if (passed) {
					if (!pr.words().containsKey(c.subject())) {
						pr.words().put(c.subject(), score);
						pr.reviews().put(c.subject(), Reviews.learned(System.currentTimeMillis()));
					}
					s.cleared.add(c.subject());
					player.giveExperiencePoints(Math.max(1, cfg.sentenceXp / 2));
					tradeDiscount(player, s, c);
				}
			}
			case "block" -> {
				if (passed) {
					s.cleared.add(c.subject()); // said right: known under every unlock rule, like a picked-up item
					pr.words().put(c.subject(), score);
					pr.reviews().put(c.subject(), Reviews.learned(System.currentTimeMillis()));
				} else {
					s.cooldown.put(c.subject(), (long) server(player).getTickCount() + 1200);
				}
			}
			case "mob" -> {
				if (passed) {
					pr.mobs().add(c.subject());
					player.giveExperiencePoints(cfg.sentenceXp);
				} else {
					s.cooldown.put("mob:" + c.subject(), (long) server(player).getTickCount() + 1200);
					if (cfg.penalty.equals("delete") || cfg.penalty.equals("drop") || cfg.penalty.equals("wipe")) {
						flee(player, s.mob);
					}
				}
				s.mob = null;
			}
			case "practice", "quiz" -> {
				if (passed) {
					s.cleared.add(c.subject());
					pr.words().merge(c.subject(), score, Math::max);
					player.giveExperiencePoints(Math.max(1, cfg.sentenceXp / 3));
				}
				if (s.examOn && c.kind().equals("practice")) {
					s.examTotal++;
					if (passed) {
						s.examRight++;
					} else {
						s.examMissed.add(c.subject());
					}
					s.examAt = server(player).getTickCount() + 60; // after the result banner, about 3 seconds
				}
				if (c.kind().equals("practice") && c.subject().equals(s.drill)) {
					if (passed || s.drillTries >= DRILL_TRIES) {
						if (passed && s.drillTries > 1) {
							player.sendSystemMessage(Component.translatable("sayitenglish.chat.drill_done", s.drillTries)
									.withStyle(net.minecraft.ChatFormatting.GREEN));
						}
						s.drill = null;
					} else {
						s.drillTries++;
						s.drillAt = server(player).getTickCount() + 60; // after the result banner, about 3 seconds
					}
				}
			}
			default -> {
			}
		}
		boolean greeting = c.kind().equals("sentence") && Holiday.isGreeting(c.subject());
		if (List.of("word", "sentence", "number", "color", "biome", "mob", "quiz", "block").contains(c.kind()) && !graceKept && !greeting) {
			reward(player, s, cfg, passed);
		}
		pr.save(server(player), player.getUUID());
		sync(player);
		checkAdvancements(player, pr);
	}

	/** 1.3.6: the gift for a holiday greeting said right: cookies and a cake, or fireworks for the New Year. */
	private static void holidayGift(ServerPlayer player, String stem) {
		List<ItemStack> gift = stem.equals("new_year")
				? List.of(new ItemStack(Items.FIREWORK_ROCKET, 8), new ItemStack(Items.COOKIE, 4))
				: List.of(new ItemStack(Items.COOKIE, 8), new ItemStack(Items.CAKE, 1));
		for (ItemStack st : gift) {
			if (!player.getInventory().add(st)) {
				drop(player, st);
			}
		}
		player.sendSystemMessage(Component.translatable("sayitenglish.chat.holiday_gift").withStyle(net.minecraft.ChatFormatting.GREEN));
	}

	/**
	 * After a graded answer (not reviews, practice or races): a short good effect for a right one; for a wrong one
	 * the "effects" or "hearts" penalty, and in hard mode one strike closer to dying.
	 */
	private static void reward(ServerPlayer player, State s, Config cfg, boolean passed) {
		if (passed) {
			s.misses = 0;
			s.combo++;
			if (cfg.rewards) {
				Compat.randomEffect(player, true, RANDOM);
			}
			if (cfg.comboRewards && s.combo % 5 == 0) {
				// 1.3.9: a run of right answers: regeneration every 5th, golden (absorption) hearts every 10th
				boolean gold = s.combo % 10 == 0;
				Compat.comboEffect(player, gold);
				player.sendSystemMessage(Component.translatableWithFallback(gold ? "sayitenglish.chat.combo_gold" : "sayitenglish.chat.combo",
						gold ? "%s right in a row! Golden hearts." : "%s right in a row! Regeneration.", s.combo)
						.withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
			}
			return;
		}
		s.combo = 0;
		hit(player, cfg.penalty);
		// the extra penalty (Game rules), on top of the main one
		if (!cfg.extraPenalty.equals(cfg.penalty)) {
			hit(player, cfg.extraPenalty);
		}
		if (cfg.strikes <= 0) {
			return;
		}
		s.misses++;
		if (s.misses >= cfg.strikes) {
			s.misses = 0;
			player.sendSystemMessage(Component.translatable("sayitenglish.chat.strike_out", cfg.strikes)
					.withStyle(net.minecraft.ChatFormatting.RED));
			Compat.damage(player, Float.MAX_VALUE);
		} else {
			player.sendSystemMessage(Component.translatable("sayitenglish.chat.strike", cfg.strikes - s.misses)
					.withStyle(net.minecraft.ChatFormatting.GOLD));
		}
	}

	/** The penalties that hit the player (the item penalties are handled in {@link #finish}). */
	private static void hit(ServerPlayer player, String penalty) {
		if (penalty.equals("effects")) {
			Compat.randomEffect(player, false, RANDOM);
		} else if (penalty.equals("hearts") && player.getHealth() > 1) {
			// two hearts, but never the last one: dying is what hard mode is for
			Compat.damage(player, Math.min(4f, player.getHealth() - 1));
		} else if (penalty.equals("explosion")) {
			Compat.explode(player);
		} else if (penalty.equals("mobs")) {
			spawnMobs(player);
		}
	}

	/** 1.3.2 "mobs" penalty: a few common monsters around the player (never bosses, never in peaceful's place). */
	private static final String[] MOBS = {"zombie", "skeleton", "spider", "creeper", "husk", "stray"};

	private static void spawnMobs(ServerPlayer player) {
		if (player.level().getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) {
			Compat.randomEffect(player, false, RANDOM); // monsters would vanish at once: a bad effect instead
			return;
		}
		int made = 0;
		for (int tries = 0; tries < 24 && made < 3; tries++) {
			double a = RANDOM.nextDouble() * Math.PI * 2, r = 4 + RANDOM.nextDouble() * 3;
			net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(player.getX() + Math.cos(a) * r,
					player.getY(), player.getZ() + Math.sin(a) * r);
			if (!player.level().isEmptyBlock(pos) || !player.level().isEmptyBlock(pos.above())
					|| player.level().isEmptyBlock(pos.below())) {
				continue;
			}
			if (Compat.spawn(player, MOBS[RANDOM.nextInt(MOBS.length)], pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5)) {
				made++;
			}
		}
	}

	// ------------------------------------------------------------------ streak, advancements

	/** The streak as it stands today: broken (0) when the last correct answer was before yesterday. */
	private static int streak(Progress pr) {
		long today = java.time.LocalDate.now().toEpochDay();
		return pr.lastDay >= today - 1 ? pr.streak : 0;
	}

	/** Today's goal counts for the client (zeros on a new day), -1 when goals are off. */
	private static List<Integer> goals(Progress pr) {
		if (!Config.get().dailyGoals) {
			return List.of(-1, -1, -1);
		}
		boolean today = pr.goalDay == java.time.LocalDate.now().toEpochDay();
		return today ? List.of(pr.goalWords, pr.goalExtras, pr.goalReviews) : List.of(0, 0, 0);
	}

	/** Today's goals: how many of each make the day. */
	public static final int GOAL_WORDS = 5, GOAL_EXTRAS = 2, GOAL_REVIEWS = 3;

	/** A right answer counts toward today's goals; all three done pays out once a day. */
	private static void dailyGoal(ServerPlayer player, Progress pr, String kind) {
		if (!Config.get().dailyGoals) {
			return;
		}
		long today = java.time.LocalDate.now().toEpochDay();
		if (pr.goalDay != today) {
			pr.goalDay = today;
			pr.goalWords = pr.goalExtras = pr.goalReviews = 0;
			pr.goalDone = false;
		}
		String which;
		int now, need;
		switch (kind) {
			case "word", "block", "trade", "mob" -> {
				which = "words";
				now = ++pr.goalWords;
				need = GOAL_WORDS;
			}
			case "sentence", "number", "color", "biome" -> {
				which = "extras";
				now = ++pr.goalExtras;
				need = GOAL_EXTRAS;
			}
			case "review", "practice", "quiz" -> {
				which = "reviews";
				now = ++pr.goalReviews;
				need = GOAL_REVIEWS;
			}
			default -> {
				return;
			}
		}
		if (now == need) {
			player.sendSystemMessage(Component.translatable("sayitenglish.chat.goal_" + which, need)
					.withStyle(net.minecraft.ChatFormatting.AQUA));
		}
		if (!pr.goalDone && pr.goalWords >= GOAL_WORDS && pr.goalExtras >= GOAL_EXTRAS && pr.goalReviews >= GOAL_REVIEWS) {
			pr.goalDone = true;
			player.giveExperienceLevels(2);
			ItemStack emeralds = new ItemStack(Items.EMERALD, 3);
			if (!player.getInventory().add(emeralds)) {
				drop(player, emeralds);
			}
			player.sendSystemMessage(Component.translatable("sayitenglish.chat.goals_done")
					.withStyle(net.minecraft.ChatFormatting.GREEN));
		}
	}

	private static void passedToday(ServerPlayer player, Progress pr) {
		long today = java.time.LocalDate.now().toEpochDay();
		if (pr.lastDay == today) {
			return;
		}
		pr.streak = pr.lastDay == today - 1 ? pr.streak + 1 : 1;
		pr.lastDay = today;
		if (pr.streak > 1) {
			player.sendSystemMessage(Component.translatable("sayitenglish.chat.streak", pr.streak));
			if (Config.get().streakRewards) {
				// a little XP every day the streak goes on, and a diamond every 7th day
				int xp = Math.min(pr.streak, 10) * 3;
				player.giveExperiencePoints(xp);
				boolean diamond = pr.streak % 7 == 0;
				if (diamond) {
					ItemStack gem = new ItemStack(Items.DIAMOND);
					if (!player.getInventory().add(gem)) {
						drop(player, gem);
					}
				}
				player.sendSystemMessage(Component.translatable(
						diamond ? "sayitenglish.chat.streak_diamond" : "sayitenglish.chat.streak_reward", xp));
			}
		}
	}

	/**
	 * An item that left the inventory while its question was running (put in a chest) and was then failed: it is
	 * taken as soon as it comes back, so hiding it does not dodge the penalty.
	 */
	private static void collectOwed(ServerPlayer player, String id) {
		Config cfg = Config.get();
		Item item = item(id);
		if (item == null || !(cfg.penalty.equals("delete") || cfg.penalty.equals("drop") || cfg.penalty.equals("wipe"))) {
			return;
		}
		int n = cfg.penalty.equals("drop") ? dropAll(player, item) : deleteAll(player, item);
		if (n > 0) {
			player.sendSystemMessage(Component.translatable("sayitenglish.chat.owed", new ItemStack(item).getHoverName()));
		}
	}

	/** Grants every advancement the player has earned (granting one twice does nothing). */
	private static void checkAdvancements(ServerPlayer player, Progress pr) {
		int words = pr.words().size();
		if (words >= 1) {
			award(player, "root");
		}
		if (words >= 10) {
			award(player, "words_10");
		}
		if (words >= 50) {
			award(player, "words_50");
		}
		if (words >= 100) {
			award(player, "words_100");
		}
		if (pr.mastered() >= 1) {
			award(player, "mastered");
		}
		if (pr.sentences >= 10) {
			award(player, "sentences_10");
		}
		if (streak(pr) >= 7) {
			award(player, "streak_7");
		}
		if (pr.biomes().size() >= 10) {
			award(player, "biomes_10");
		}
	}

	static void award(ServerPlayer player, String name) {
		//? if >=1.20.2 {
		var advancement = server(player).getAdvancements().get(SayIt.id(name));
		//?} else {
		/*var advancement = server(player).getAdvancements().getAdvancement(SayIt.id(name));
		*///?}
		if (advancement != null) {
			player.getAdvancements().award(advancement, "done");
		}
	}

	// ------------------------------------------------------------------ crown

	/**
	 * 1.3.6: every second, what each player is asked (name, language, the thing) goes to everyone with the mod when
	 * it changed, so friends see each other's questions in a corner of the screen. Only with 2+ such players.
	 */
	private static void sendOthers(MinecraftServer server) {
		List<ServerPlayer> with = new ArrayList<>();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (Platform.I.canSendTo(p, Packets.Others.TYPE)) {
				with.add(p);
			}
		}
		List<String> list = new ArrayList<>();
		if (with.size() >= 2) {
			for (ServerPlayer p : with) {
				State s = STATES.get(p.getUUID());
				if (s == null || s.active == null || s.progress.language == null || s.devActive) {
					continue;
				}
				Packets.Challenge c = s.active;
				String thing = switch (c.kind()) {
					case "sentence" -> c.arg();
					case "biome" -> "biome:" + c.subject();
					case "number", "color" -> "item:" + c.arg();
					case "mob" -> "entity:" + c.arg();
					default -> c.subject().contains(":") ? "item:" + c.subject() : "";
				};
				String entry = p.getName().getString().replace("|", "") + "|" + s.progress.language + "|" + c.kind() + "|" + thing;
				if (entry.length() <= 250 && list.size() < 64) { // the client reads at most 64 entries of 256
					list.add(entry);
				}
			}
		}
		java.util.Set<java.util.UUID> to = new java.util.HashSet<>();
		for (ServerPlayer p : with) {
			to.add(p.getUUID());
		}
		if (list.equals(othersSent) && to.equals(othersTo)) {
			return; // nothing new, and nobody new to tell
		}
		othersSent = list;
		othersTo = to;
		for (ServerPlayer p : with) {
			Platform.I.sendToPlayer(p, new Packets.Others(list));
		}
	}

	/** The best speaker among 2+ players online wears the crown — unless they switched it off. */
	private static void updateCrown(MinecraftServer server) {
		UUID best = null;
		int bestWords = 0, players = 0;
		if (Config.get().crown) {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				if (!Platform.I.canSendTo(p, Packets.Crown.TYPE)) {
					continue;
				}
				players++;
				int n = state(p).progress.words().size();
				// on a tie the crown stays where it is
				if (n > bestWords || (n == bestWords && n > 0 && p.getUUID().equals(crownOwner))) {
					best = p.getUUID();
					bestWords = n;
				}
			}
		}
		crownOwner = best;
		State holder = best == null ? null : STATES.get(best);
		UUID shown = players >= 2 && holder != null && !holder.progress.hideCrown ? best : null;
		if (java.util.Objects.equals(shown, crown)) {
			return;
		}
		crown = shown;
		ServerPlayer king = shown == null ? null : server.getPlayerList().getPlayer(shown);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (Platform.I.canSendTo(p, Packets.Crown.TYPE)) {
				Platform.I.sendToPlayer(p, new Packets.Crown(shown == null ? "" : shown.toString()));
				if (king != null) {
					p.sendSystemMessage(Component.translatable("sayitenglish.chat.crown", king.getDisplayName(), bestWords));
				}
			}
		}
		if (king != null) {
			award(king, "crown");
		}
	}

	// ------------------------------------------------------------------ word race

	/** Starts a word race for everyone online who is free. Returns how many joined (-1: one is running already). */
	public static int startRace(MinecraftServer server) {
		if (race != null) {
			return -1;
		}
		List<ServerPlayer> players = new ArrayList<>();
		List<String> items = new ArrayList<>();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			State s = state(p);
			if (!Platform.I.canSendTo(p, Packets.Challenge.TYPE) || p.isSpectator() || s.progress.language == null
					|| s.active != null) {
				continue;
			}
			players.add(p);
			Inventory inv = p.getInventory();
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack st = inv.getItem(i);
				if (!st.isEmpty() && !(SayIt.DICTIONARY != null && st.is(SayIt.DICTIONARY))) {
					String id = itemId(st.getItem());
					if (id.startsWith("minecraft:") && !Config.get().exempt.contains(id)) {
						items.add(id);
					}
				}
			}
		}
		if (players.isEmpty()) {
			return 0;
		}
		// something one of them carries, so the word is about the game in front of them
		String[] common = {"minecraft:apple", "minecraft:bread", "minecraft:torch", "minecraft:stick", "minecraft:egg",
				"minecraft:bone", "minecraft:feather", "minecraft:carrot", "minecraft:book", "minecraft:bucket"};
		String item = items.isEmpty() ? common[RANDOM.nextInt(common.length)] : items.get(RANDOM.nextInt(items.size()));
		race = new Race(item);
		long now = server.getTickCount();
		for (ServerPlayer p : players) {
			race.players.add(p.getUUID());
			// a race always has a clock: the first to say it wins
			start(p, state(p), now, "race", item, "", (Config.get().wordSeconds == 0 ? 12 : Config.get().wordSeconds) + 4);
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			p.sendSystemMessage(Component.translatable("sayitenglish.chat.race_start", players.size()));
		}
		return players.size();
	}

	private static void raceResult(ServerPlayer player, Packets.Challenge c, boolean passed, int score) {
		if (race == null || !race.players.remove(player.getUUID())) {
			return;
		}
		MinecraftServer server = server(player);
		Item item = item(race.item);
		Component name = item == null ? Component.literal(race.item) : new ItemStack(item).getHoverName();
		if (passed && !race.won) {
			race.won = true;
			player.giveExperiencePoints(Config.get().sentenceXp * 2);
			award(player, "race_win");
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				p.sendSystemMessage(Component.translatable("sayitenglish.chat.race_won", player.getDisplayName(), name, score));
			}
			// the others' turn is over
			for (UUID other : race.players) {
				State os = STATES.get(other);
				ServerPlayer op = server.getPlayerList().getPlayer(other);
				if (os != null && os.active != null && os.active.kind().equals("race")) {
					int id = os.active.id();
					os.active = null;
					if (op != null) {
						Platform.I.sendToPlayer(op, new Packets.Cancel(id));
					}
				}
			}
			race.players.clear();
		}
		if (race.players.isEmpty()) {
			if (!race.won) {
				for (ServerPlayer p : server.getPlayerList().getPlayers()) {
					p.sendSystemMessage(Component.translatable("sayitenglish.chat.race_none", name));
				}
			}
			race = null;
		}
	}

	private static void leaveRace(ServerPlayer player) {
		if (race != null && race.players.remove(player.getUUID()) && race.players.isEmpty()) {
			race = null;
		}
	}

	// ------------------------------------------------------------------ commands

	/** /sayitenglish review: a review right now (for trying it out without waiting a day). */
	public static boolean reviewNow(ServerPlayer player) {
		State s = state(player);
		if (s.active != null || s.progress.words().isEmpty()) {
			return false;
		}
		String pick = null;
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize() && pick == null; i++) {
			String id = itemId(inv.getItem(i).getItem());
			if (!inv.getItem(i).isEmpty() && s.progress.words().containsKey(id)) {
				pick = id;
			}
		}
		if (pick == null) {
			List<String> words = new ArrayList<>(s.progress.words().keySet());
			pick = words.get(RANDOM.nextInt(words.size()));
		}
		s.progress.reviews().computeIfAbsent(pick, k -> Reviews.learned(System.currentTimeMillis()));
		start(player, s, server(player).getTickCount(), "review", pick, "", Config.get().wordSeconds);
		return true;
	}

	/** /sayitenglish top: the players of this world with the most words (online and offline). */
	public static List<Component> top(MinecraftServer server) {
		Map<UUID, Progress> all = Progress.all(server);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			State s = STATES.get(p.getUUID());
			if (s != null) {
				all.put(p.getUUID(), s.progress);
			}
		}
		List<Map.Entry<UUID, Progress>> list = new ArrayList<>(all.entrySet());
		list.removeIf(e -> e.getValue().language == null || e.getValue().words().isEmpty());
		list.sort((a, b) -> Integer.compare(b.getValue().words().size(), a.getValue().words().size()));
		List<Component> out = new ArrayList<>();
		for (int i = 0; i < Math.min(10, list.size()); i++) {
			Progress pr = list.get(i).getValue();
			ServerPlayer online = server.getPlayerList().getPlayer(list.get(i).getKey());
			String name = online != null ? online.getName().getString()
					: pr.name != null ? pr.name : list.get(i).getKey().toString().substring(0, 8);
			out.add(Component.translatable("sayitenglish.chat.top_line", i + 1, name, pr.words().size(),
					Languages.of(pr.language).selfName(), pr.mastered()));
		}
		return out;
	}

	// ------------------------------------------------------------------ inventory helpers

	/** The dye colour an item id starts with ("minecraft:light_blue_wool" → "light_blue"), or null. */
	static String colorOf(String id) {
		if (!id.startsWith("minecraft:")) {
			return null;
		}
		String path = id.substring(10);
		for (String c : COLORS) {
			if (path.startsWith(c + "_")) {
				return c;
			}
		}
		return null;
	}


	private static int count(ServerPlayer player, Item item) {
		Inventory inv = player.getInventory();
		int n = 0;
		for (int i = 0; i < inv.getContainerSize(); i++) {
			if (inv.getItem(i).is(item)) {
				n += inv.getItem(i).getCount();
			}
		}
		return n;
	}

	/** Removes every stack of the item (inventory and the stack held on the cursor). Returns how many were removed. */
	private static int deleteAll(ServerPlayer player, Item item) {
		int n = 0;
		for (ItemStack st : takeAll(player, item)) {
			n += st.getCount();
		}
		return n;
	}

	/** "wipe": every dropped stack of the item within 32 blocks disappears too. Returns how many items went. */
	private static int wipeNearby(ServerPlayer player, Item item) {
		for (ServerPlayer other : player.level().getEntitiesOfClass(ServerPlayer.class, player.getBoundingBox().inflate(32))) {
			if (other != player && !other.isSpectator()) {
				return 0; // someone else is near: their dropped stacks are theirs, only the inventory is wiped
			}
		}
		int n = 0;
		for (ItemEntity e : player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(32),
				e -> e.getItem().is(item))) {
			n += e.getItem().getCount();
			e.discard();
		}
		return n;
	}

	private static int dropAll(ServerPlayer player, Item item) {
		int n = 0;
		for (ItemStack st : takeAll(player, item)) {
			n += st.getCount();
			drop(player, st);
		}
		return n;
	}

	private static List<ItemStack> takeAll(ServerPlayer player, Item item) {
		List<ItemStack> taken = new ArrayList<>();
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			if (inv.getItem(i).is(item)) {
				taken.add(inv.getItem(i));
				inv.setItem(i, ItemStack.EMPTY);
			}
		}
		ItemStack carried = player.containerMenu.getCarried();
		if (carried.is(item)) {
			taken.add(carried);
			player.containerMenu.setCarried(ItemStack.EMPTY);
		}
		player.containerMenu.broadcastChanges();
		return taken;
	}

	private static void drop(ServerPlayer player, ItemStack stack) {
		ItemEntity e = new ItemEntity(player.level(), player.getX(), player.getEyeY() - 0.3, player.getZ(), stack);
		e.setPickUpDelay(40);
		player.level().addFreshEntity(e);
	}

	public static String itemId(Item item) {
		return BuiltInRegistries.ITEM.getKey(item).toString();
	}

	public static Item item(String id) {
		Identifier key = Identifier.tryParse(id);
		if (key == null) {
			return null;
		}
		//? if >=1.21.2 {
		Item item = BuiltInRegistries.ITEM.getValue(key);
		//?} else {
		/*Item item = BuiltInRegistries.ITEM.get(key);
		*///?}
		return item == Items.AIR ? null : item;
	}

	/** /sayitenglish reset: forgets the player's words. */
	public static void reset(ServerPlayer player) {
		State s = state(player);
		s.progress.words().clear();
		s.progress.reviews().clear();
		s.progress.biomes().clear();
		s.progress.mobs().clear();
		s.progress.banned().clear();
		freshStart(s);
		s.progress.sentences = 0;
		s.progress.lost = 0;
		s.progress.run = new Progress.Run();
		s.queue.clear();
		s.progress.save(server(player), player.getUUID());
		sync(player);
	}

	// ---- 1.3.3: the run tally ----

	private static EntityType<?> dragon;

	/** The Ender Dragon's type, found by name (its constant moved between versions). */
	private static EntityType<?> dragon() {
		if (dragon == null) {
			for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
				if (t.getDescriptionId().equals("entity.minecraft.ender_dragon")) {
					dragon = t;
				}
			}
		}
		return dragon;
	}

	private static int dragonKills(ServerPlayer player) {
		EntityType<?> d = dragon();
		return d == null ? 0 : player.getStats().getValue(Stats.ENTITY_KILLED.get(d));
	}

	private static void startRun(ServerPlayer player, Progress pr) {
		Progress.Run r = new Progress.Run();
		r.started = System.currentTimeMillis();
		r.playTicks = player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME));
		r.deaths = player.getStats().getValue(Stats.CUSTOM.get(Stats.DEATHS));
		r.lost = pr.lost;
		r.dragonKills = dragonKills(player);
		pr.run = r;
	}

	private static void countRun(ServerPlayer player, Progress pr, Packets.Challenge c, boolean passed) {
		if (pr.run().started == 0) {
			startRun(player, pr);
		}
		Progress.Run r = pr.run();
		r.asked++;
		if (passed) {
			r.right++;
		} else {
			r.missed++;
			if (c.kind().equals("word")) {
				r.misses.merge(c.subject(), 1, Integer::sum);
			}
		}
	}

	/** The dragon died since the run started (by this player's hand): the tally shows by itself. */
	private static void checkDragon(ServerPlayer player, State s) {
		Progress.Run r = s.progress.run();
		if (r.started == 0) {
			return;
		}
		int k = dragonKills(player);
		if (k > r.dragonKills) {
			r.dragonKills = k;
			tally(player, true);
			s.progress.save(server(player), player.getUUID());
		}
	}

	/** /sayit run: how this run went (also sent when the dragon dies). */
	public static int tally(ServerPlayer player, boolean dragonDead) {
		Progress pr = state(player).progress;
		Progress.Run r = pr.run();
		if (r.started == 0) {
			player.sendSystemMessage(Component.translatableWithFallback("sayitenglish.run.none",
					"No run yet: it starts with your next question. Tip: U › Questions › Difficulty › Challenge."));
			return 1;
		}
		int ticks = Math.max(0, player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) - r.playTicks);
		int minutes = ticks / 20 / 60;
		String time = minutes / 60 + " h " + (minutes % 60 < 10 ? "0" : "") + minutes % 60 + " min";
		int deaths = Math.max(0, player.getStats().getValue(Stats.CUSTOM.get(Stats.DEATHS)) - r.deaths);
		int lost = Math.max(0, pr.lost - r.lost);
		net.minecraft.ChatFormatting gold = net.minecraft.ChatFormatting.GOLD, gray = net.minecraft.ChatFormatting.GRAY;
		Component lang = Component.literal(Languages.of(pr.language == null ? "en" : pr.language).selfName());
		player.sendSystemMessage(Component.literal(""));
		player.sendSystemMessage(Component.translatableWithFallback(dragonDead ? "sayitenglish.run.dragon" : "sayitenglish.run.title",
				dragonDead ? "The Ender Dragon is dead! Your SayIt run in %s:" : "Your SayIt run in %s so far:", lang).withStyle(gold,
						net.minecraft.ChatFormatting.BOLD));
		player.sendSystemMessage(Component.translatableWithFallback("sayitenglish.run.time", "Time: %s", time));
		player.sendSystemMessage(Component.translatableWithFallback("sayitenglish.run.asked",
				"Asked: %1$s · Right: %2$s · Missed: %3$s", r.asked, r.right, r.missed));
		player.sendSystemMessage(Component.translatableWithFallback("sayitenglish.run.lost",
				"Items lost: %1$s · Deaths: %2$s", lost, deaths));
		// the hardest word: most misses, a word still not learned first ("never learned: warped nylium, 0 for 7")
		String worst = null;
		boolean never = false;
		int most = 0;
		for (Map.Entry<String, Integer> e : r.misses.entrySet()) {
			boolean n = !pr.words().containsKey(e.getKey());
			if (e.getValue() > most || (e.getValue() == most && n && !never)) {
				worst = e.getKey();
				most = e.getValue();
				never = n;
			}
		}
		Item item = worst == null ? null : item(worst);
		if (item != null) {
			Component name = new ItemStack(item).getHoverName();
			player.sendSystemMessage(never
					? Component.translatableWithFallback("sayitenglish.run.never", "Never learned: %1$s (0 for %2$s)", name, most)
					: Component.translatableWithFallback("sayitenglish.run.hardest", "Hardest: %1$s (%2$s misses)", name, most));
		}
		// 1.3.9: the next most missed words of the run too, not just the hardest one
		List<Map.Entry<String, Integer>> rest = new ArrayList<>(r.misses.entrySet());
		String skip = worst == null ? "" : worst;
		rest.removeIf(e -> e.getKey().equals(skip) || item(e.getKey()) == null);
		rest.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
		if (!rest.isEmpty()) {
			net.minecraft.network.chat.MutableComponent list = Component.empty();
			for (int i = 0; i < Math.min(4, rest.size()); i++) {
				if (i > 0) {
					list.append(", ");
				}
				list.append(new ItemStack(item(rest.get(i).getKey())).getHoverName()).append(" ×" + rest.get(i).getValue());
			}
			player.sendSystemMessage(Component.translatableWithFallback("sayitenglish.run.tricky", "Also hard: %s", list)
					.withStyle(gray));
		}
		player.sendSystemMessage(Component.translatableWithFallback("sayitenglish.run.reset",
				"A new run: /sayit run reset").withStyle(gray));
		return 1;
	}

	/** /sayit run reset: the next question starts a new run. */
	public static int resetRun(ServerPlayer player) {
		State s = state(player);
		s.progress.run = new Progress.Run();
		s.progress.save(server(player), player.getUUID());
		player.sendSystemMessage(Component.translatableWithFallback("sayitenglish.run.started",
				"A new run starts with your next question."));
		return 1;
	}

	public static Progress progress(ServerPlayer player) {
		return state(player).progress;
	}

	/**
	 * "Save my progress" / "Load progress" from Settings: the progress goes to the player as a file, or a file's
	 * words are added to theirs. Loading is for single player worlds and operators (on a server it would let anyone
	 * fill their list, and win the word races).
	 */
	private static void progressFile(Packets.ProgressRequest req, ServerPlayer player) {
		State s = state(player);
		if (!req.load()) {
			Platform.I.sendToPlayer(player, new Packets.ProgressReply(0, s.progress.packed()));
			return;
		}
		if (!isOp(player)) {
			Platform.I.sendToPlayer(player, new Packets.ProgressReply(2, new byte[0]));
			return;
		}
		Progress loaded = Progress.unpack(req.data());
		if (loaded == null) {
			Platform.I.sendToPlayer(player, new Packets.ProgressReply(3, new byte[0]));
			return;
		}
		int added = s.progress.merge(loaded);
		s.progress.save(server(player), player.getUUID());
		sync(player);
		Platform.I.sendToPlayer(player, new Packets.ProgressReply(1,
				String.valueOf(added).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
	}

	public static void requestPractice(ServerPlayer player) {
		practice(player, 0, "");
	}

	private static final int EXAM_SIZE = 10;

	/**
	 * 1.3.1: a short exam about the player's words: the ones the client says were missed lately (a comma list), then
	 * the newest learned, then others, ten at most, one after another. Never punished; right answers give XP.
	 *
	 * @return the number of questions, 0 when it cannot start now
	 */
	public static int startExam(ServerPlayer player, String missed) {
		State s = state(player);
		Map<String, Integer> words = s.progress.words();
		if (s.examOn || s.active != null || s.paused || s.progress.language == null || words.size() < 3) {
			if (words.size() < 3 && s.progress.language != null) {
				player.sendSystemMessage(Component.translatableWithFallback("sayitenglish.chat.exam_few",
						"Learn a few more words first: an exam needs at least 3."));
			}
			return 0;
		}
		java.util.LinkedHashSet<String> pick = new java.util.LinkedHashSet<>();
		if (missed != null) {
			for (String id : missed.split(",")) {
				if (words.containsKey(id.trim()) && pick.size() < EXAM_SIZE / 2) {
					pick.add(id.trim());
				}
			}
		}
		List<String> all = new ArrayList<>(words.keySet()); // learning order: the newest last
		for (int i = all.size() - 1; i >= 0 && pick.size() < EXAM_SIZE * 4 / 5; i--) {
			pick.add(all.get(i));
		}
		java.util.Collections.shuffle(all, RANDOM);
		for (String id : all) {
			if (pick.size() >= EXAM_SIZE) {
				break;
			}
			pick.add(id);
		}
		List<String> order = new ArrayList<>(pick);
		java.util.Collections.shuffle(order, RANDOM);
		s.exam.clear();
		s.exam.addAll(order);
		s.examOn = true;
		s.examTotal = s.examRight = 0;
		s.examMissed.clear();
		s.drill = null;
		s.examAt = server(player).getTickCount() + 40;
		player.sendSystemMessage(Component.translatableWithFallback("sayitenglish.chat.exam_start",
				"Exam time! %s questions about your words. Nothing is taken away.", order.size())
				.withStyle(net.minecraft.ChatFormatting.AQUA));
		return order.size();
	}

	/** The exam is over: the score, the words to practise, and a little XP for each right answer. */
	private static void endExam(ServerPlayer player, State s) {
		s.examOn = false;
		if (s.examTotal == 0) {
			return;
		}
		int pct = Math.round(s.examRight * 100f / s.examTotal);
		player.sendSystemMessage(Component.translatableWithFallback("sayitenglish.chat.exam_done",
				"Exam done: %1$s of %2$s right (%3$s%%).", s.examRight, s.examTotal, pct)
				.withStyle(pct >= 80 ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.GOLD));
		if (!s.examMissed.isEmpty()) {
			net.minecraft.network.chat.MutableComponent list = Component.empty();
			for (int i = 0; i < s.examMissed.size(); i++) {
				Item item = item(s.examMissed.get(i));
				if (i > 0) {
					list.append(", ");
				}
				list.append(item == null ? Component.literal(s.examMissed.get(i)) : new ItemStack(item).getHoverName());
			}
			player.sendSystemMessage(Component.translatableWithFallback("sayitenglish.chat.exam_missed",
					"To practise: %s", list).withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		player.giveExperiencePoints(s.examRight * Math.max(1, Config.get().sentenceXp / 2));
	}
}
