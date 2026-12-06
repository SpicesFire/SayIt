package com.spicesfire.sayitenglish.client;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.spicesfire.sayitenglish.SayIt;
import com.spicesfire.sayitenglish.platform.Platform;

/**
 * 1.3.1: the mistake book. Every item word missed (a new word, a review, a practice or exam question, a multiple-choice
 * answer) is counted here per language; each right answer later takes one off, and at zero the word leaves the book.
 * Kept on this computer only, in config/sayitenglish/mistakes.json: the server's progress stays as it was.
 */
final class Mistakes {
	private Mistakes() {
	}

	/** Question kinds whose subject is an item id. */
	private static final List<String> ITEM_KINDS = List.of("word", "review", "practice", "quiz", "block", "trade", "race", "barter");

	private static final Gson GSON = new Gson();
	private static final Type TYPE = new TypeToken<Map<String, LinkedHashMap<String, Integer>>>() {
	}.getType();
	private static Map<String, LinkedHashMap<String, Integer>> data;

	private static Path file() {
		return Platform.I.configDir().resolve(SayIt.MOD_ID).resolve("mistakes.json");
	}

	private static Map<String, LinkedHashMap<String, Integer>> data() {
		if (data == null) {
			data = new LinkedHashMap<>();
			Path f = file();
			if (Files.exists(f)) {
				try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
					Map<String, LinkedHashMap<String, Integer>> read = GSON.fromJson(r, TYPE);
					if (read != null) {
						data = read;
					}
				} catch (IOException | RuntimeException e) {
					SayIt.LOGGER.warn("Could not read the mistake book: {}", e.toString());
				}
			}
		}
		return data;
	}

	/** A question ended: a miss is counted, a right answer takes one miss off. */
	static void record(String language, String kind, String subject, boolean right) {
		if (!ITEM_KINDS.contains(kind) || subject == null || subject.isEmpty()) {
			return;
		}
		LinkedHashMap<String, Integer> book = data().computeIfAbsent(language, k -> new LinkedHashMap<>());
		Integer n = book.get(subject);
		if (right) {
			if (n == null) {
				return;
			}
			if (n <= 1) {
				book.remove(subject);
			} else {
				book.put(subject, n - 1);
			}
		} else {
			book.put(subject, n == null ? 1 : n + 1);
		}
		sorted = null;
		save();
	}

	/** The sorted list last handed out (the dictionary asks for it many times a frame), and for which language. */
	private static List<String> sorted;
	private static String sortedFor;

	/** The missed words of a language, the most missed first. */
	static List<String> list(String language) {
		if (sorted != null && language.equals(sortedFor)) {
			return sorted;
		}
		LinkedHashMap<String, Integer> book = data().get(language);
		List<String> ids = new ArrayList<>(book == null ? List.of() : book.keySet());
		if (book != null) {
			ids.sort((a, b) -> Integer.compare(book.get(b), book.get(a)));
		}
		sorted = List.copyOf(ids);
		sortedFor = language;
		return sorted;
	}

	static int count(String language, String id) {
		LinkedHashMap<String, Integer> book = data().get(language);
		return book == null ? 0 : book.getOrDefault(id, 0);
	}

	private static void save() {
		Path f = file();
		try {
			Files.createDirectories(f.getParent());
			try (Writer w = Files.newBufferedWriter(f, StandardCharsets.UTF_8)) {
				GSON.toJson(data, TYPE, w);
			}
		} catch (IOException e) {
			SayIt.LOGGER.warn("Could not write the mistake book: {}", e.toString());
		}
	}
}
