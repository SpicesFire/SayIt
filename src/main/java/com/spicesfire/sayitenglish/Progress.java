package com.spicesfire.sayitenglish;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * One player's learning progress, stored as JSON in the world folder:
 * {@code <world>/sayitenglish/<uuid>.json}. Plain files instead of SavedData keep it identical on every
 * Minecraft version this mod supports. Words are kept per language, so switching language starts a fresh list
 * without losing the old one.
 */
public final class Progress {
	/** The language being learned ({@link Languages} code); null until the player has chosen. */
	public String language;
	/** Language code → (item id → best score 0-100). */
	public Map<String, Map<String, Integer>> byLanguage = new LinkedHashMap<>();
	/** Language code → (item id → when it is reviewed next). See {@link Reviews}. */
	public Map<String, Map<String, Review>> reviews = new LinkedHashMap<>();

	/** Where a learned word is in the spaced review: its step and when it is due (epoch milliseconds). */
	public static final class Review {
		public int step;
		public long due;
	}

	/** Before languages existed: English words. Moved into {@link #byLanguage} on load. */
	public Map<String, Integer> words;
	/** The player's name when last seen (for the leaderboard of players who are offline). */
	public String name;
	/** The player does not want to wear the crown of the best speaker. */
	public boolean hideCrown;
	/**
	 * What is asked besides item names: 0 beginner (only words), 1 intermediate (also places, biomes, numbers and
	 * colours), 2 advanced (everything, sentences too). Saves from before 1.1.6 have no level and stay advanced.
	 */
	public int level = 2;
	/** Days in a row with at least one correct answer, and the last such day (epoch day). */
	public int streak;
	/** Today's goals (1.2.0): the day they count for, new words, extra questions, reviews, and whether they paid out. */
	public long goalDay;
	public int goalWords, goalExtras, goalReviews;
	public boolean goalDone;
	public long lastDay;
	/** Language code → biomes already named correctly. */
	public Map<String, java.util.Set<String>> biomes = new LinkedHashMap<>();
	/** Language code → creatures (their name's translation key) already named correctly. */
	public Map<String, java.util.Set<String>> mobs = new LinkedHashMap<>();
	/** 1.3.0, "wipe" penalty: language code → items wiped and banned (taken again whenever they are picked up). */
	public Map<String, java.util.Set<String>> banned = new LinkedHashMap<>();
	/** Correctly said sentences. */
	public int sentences;
	/** 1.3.3: the current run, from its first question to the Ender Dragon (see {@link Run}). */
	public Run run = new Run();

	/**
	 * A run for the end tally ("8 h 17 min, 252 asked, 124 items lost, 19 deaths, never learned: warped nylium,
	 * 0 for 7"). It starts with the first question and keeps going across sessions; the game's own statistics
	 * are remembered at the start, so time and deaths are what happened since then.
	 */
	public static final class Run {
		/** When it started (ms), 0 = starts with the next question. */
		public long started;
		public int playTicks, deaths, lost, dragonKills;
		public int asked, right, missed;
		/** Item id → misses in this run. */
		public Map<String, Integer> misses = new LinkedHashMap<>();
	}

	public Run run() {
		if (run == null) {
			run = new Run();
		}
		if (run.misses == null) {
			run.misses = new LinkedHashMap<>();
		}
		return run;
	}
	/** Items lost to a failed challenge. */
	public int lost;
	/** Has the starting dictionary been given? */
	public boolean gotDictionary;
	/**
	 * The free dictionary given on the first join is not asked while the player still has it. Once it has left
	 * the inventory (dropped, stored), this turns false and picking a dictionary up again asks its name.
	 */
	public boolean starterDictionary;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** The words of the language being learned. */
	public Map<String, Integer> words() {
		return byLanguage.computeIfAbsent(language == null ? "en" : language, k -> new LinkedHashMap<>());
	}

	public java.util.Set<String> biomes() {
		return biomes.computeIfAbsent(language == null ? "en" : language, k -> new java.util.LinkedHashSet<>());
	}

	public java.util.Set<String> banned() {
		if (banned == null) {
			banned = new LinkedHashMap<>();
		}
		return banned.computeIfAbsent(language == null ? "en" : language, k -> new java.util.LinkedHashSet<>());
	}

	public java.util.Set<String> mobs() {
		return mobs.computeIfAbsent(language == null ? "en" : language, k -> new java.util.LinkedHashSet<>());
	}

	/** How many words of the language being learned are mastered (passed the month-long review). */
	public int mastered() {
		int n = 0;
		for (Review r : reviews().values()) {
			if (Reviews.mastered(r)) {
				n++;
			}
		}
		return n;
	}

	/** The review schedule of the language being learned. */
	public Map<String, Review> reviews() {
		return reviews.computeIfAbsent(language == null ? "en" : language, k -> new LinkedHashMap<>());
	}

	private static Path file(MinecraftServer server, UUID player) {
		return server.getWorldPath(LevelResource.ROOT).resolve(SayIt.MOD_ID).resolve(player + ".json");
	}

	/** Every saved player of this world (uuid → progress), for the leaderboard. */
	public static Map<UUID, Progress> all(MinecraftServer server) {
		Map<UUID, Progress> out = new LinkedHashMap<>();
		Path dir = server.getWorldPath(LevelResource.ROOT).resolve(SayIt.MOD_ID);
		if (!Files.isDirectory(dir)) {
			return out;
		}
		try (var files = Files.list(dir)) {
			for (Path f : (Iterable<Path>) files::iterator) {
				String n = f.getFileName().toString();
				if (!n.endsWith(".json")) {
					continue;
				}
				try {
					UUID id = UUID.fromString(n.substring(0, n.length() - 5));
					out.put(id, load(server, id));
				} catch (IllegalArgumentException ignored) {
					// not a player file
				}
			}
		} catch (IOException e) {
			SayIt.LOGGER.warn("Could not list {}: {}", dir, e.getMessage());
		}
		return out;
	}

	public static Progress load(MinecraftServer server, UUID player) {
		Path f = file(server, player);
		Progress p = null;
		if (Files.exists(f)) {
			try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
				p = GSON.fromJson(r, Progress.class);
			} catch (IOException | RuntimeException e) {
				SayIt.LOGGER.warn("Could not read progress {}: {}", f, e.getMessage());
			}
		}
		if (p == null) {
			p = new Progress();
			p.level = 1; // a new player starts in the middle
		}
		p.level = Math.max(0, Math.min(2, p.level));
		if (p.byLanguage == null) {
			p.byLanguage = new LinkedHashMap<>();
		}
		if (p.biomes == null) {
			p.biomes = new LinkedHashMap<>();
		}
		if (p.mobs == null) {
			p.mobs = new LinkedHashMap<>();
		}
		if (p.reviews == null) {
			p.reviews = new LinkedHashMap<>();
		}
		if (p.words != null) {
			// saved by 1.0.0 (English only): keep those words and do not ask for a language again
			if (!p.words.isEmpty()) {
				p.byLanguage.computeIfAbsent("en", k -> new LinkedHashMap<>()).putAll(p.words);
				if (p.language == null) {
					p.language = "en";
				}
			}
			p.words = null;
		}
		if (p.language != null && !Languages.known(p.language)) {
			p.language = null;
		}
		return p;
	}

	/** This progress as gzip-packed JSON (the "save my progress" file, packed for the trip to the client). */
	public byte[] packed() {
		try {
			java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
			try (Writer w = new java.io.OutputStreamWriter(new java.util.zip.GZIPOutputStream(out), StandardCharsets.UTF_8)) {
				GSON.toJson(this, w);
			}
			return out.toByteArray();
		} catch (IOException e) {
			return new byte[0];
		}
	}

	/** A progress file sent by a player (gzip JSON); null when it is not one. */
	public static Progress unpack(byte[] data) {
		try (Reader r = new java.io.InputStreamReader(new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(data)),
				StandardCharsets.UTF_8)) {
			Progress p = GSON.fromJson(r, Progress.class);
			return p == null || p.byLanguage == null ? null : p;
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	/**
	 * Adds a loaded progress to this one: every word (the better score of the two), creatures, biomes and review
	 * plans not already here. Nothing is lost. Returns how many words were new.
	 */
	public int merge(Progress o) {
		int added = 0;
		for (var lang : o.byLanguage.entrySet()) {
			if (lang.getValue() == null || !Languages.known(lang.getKey())) {
				continue;
			}
			Map<String, Integer> mine = byLanguage.computeIfAbsent(lang.getKey(), k -> new LinkedHashMap<>());
			for (var w : lang.getValue().entrySet()) {
				if (w.getValue() == null) {
					continue;
				}
				if (!mine.containsKey(w.getKey())) {
					added++;
				}
				mine.merge(w.getKey(), Math.max(0, Math.min(100, w.getValue())), Math::max);
			}
		}
		if (o.mobs != null) {
			o.mobs.forEach((k, v) -> {
				if (v != null) {
					mobs.computeIfAbsent(k, x -> new java.util.LinkedHashSet<>()).addAll(v);
				}
			});
		}
		if (o.biomes != null) {
			o.biomes.forEach((k, v) -> {
				if (v != null) {
					biomes.computeIfAbsent(k, x -> new java.util.LinkedHashSet<>()).addAll(v);
				}
			});
		}
		if (o.reviews != null) {
			o.reviews.forEach((k, v) -> {
				if (v != null) {
					Map<String, Review> mine = reviews.computeIfAbsent(k, x -> new LinkedHashMap<>());
					v.forEach(mine::putIfAbsent);
				}
			});
		}
		sentences = Math.max(sentences, o.sentences);
		if (language == null && o.language != null && Languages.known(o.language)) {
			language = o.language;
		}
		return added;
	}

	public void save(MinecraftServer server, UUID player) {
		Path f = file(server, player);
		try {
			Files.createDirectories(f.getParent());
			try (Writer w = Files.newBufferedWriter(f, StandardCharsets.UTF_8)) {
				GSON.toJson(this, w);
			}
		} catch (IOException e) {
			SayIt.LOGGER.warn("Could not save progress {}: {}", f, e.getMessage());
		}
	}
}
