package com.spicesfire.sayitenglish.client;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import com.spicesfire.sayitenglish.SayIt;

/**
 * 1.3.13: German articles. A German noun is learned with its article (der, die, das), and the article of a compound
 * is the one of its last part (die Tür, so die Eichenholztür). assets/sayitenglish/german_articles.txt lists the last
 * parts of Minecraft's German names with their article; the longest matching ending wins. Only names the game gave
 * as item, block or creature names get an article, never sentences.
 */
public final class German {
	private German() {
	}

	/** Names seen as item, block or creature names in German (sentences never land here). */
	private static final Set<String> NAMES = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private static volatile Map<String, String> endings;

	/** Words that join a name's parts: the noun in front of them is the one that counts ("Trank der Unsterblichkeit"). */
	private static final Set<String> JOINS = Set.of("der", "des", "und", "mit", "von", "auf", "aus", "im", "am", "zum", "zur",
			"vom", "in", "an", "für", "ohne");

	/** Remembers a German name of an item, block or creature. */
	static void seen(String name) {
		if (name != null && !name.isBlank() && name.length() < 60) {
			NAMES.add(name);
		}
	}

	/** "der", "die", "das", "pl" (a plural name: die) or null when unknown or not a name. */
	static String article(String name) {
		if (name == null || !NAMES.contains(name)) {
			return null;
		}
		String head = head(name).toLowerCase(java.util.Locale.ROOT);
		Map<String, String> m = endings();
		for (int i = 0; i < head.length(); i++) {
			String a = m.get(head.substring(i));
			if (a != null) {
				return a.equals("-") ? null : a;
			}
		}
		return null;
	}

	/** The noun that decides the article: the last word, or the word before a joining word. */
	static String head(String name) {
		String[] w = name.replace('-', ' ').trim().split("\\s+");
		for (int i = 1; i < w.length; i++) {
			if (JOINS.contains(w[i].toLowerCase(java.util.Locale.ROOT))) {
				return w[i - 1];
			}
		}
		return w[w.length - 1];
	}

	/**
	 * The reading line of a German name: the noun with its article, coloured as in most German courses (der blue,
	 * die red, das green, plural purple), e.g. "der Eichenstamm", "die Eichenholzbretter (Pl.)". Null for anything
	 * else.
	 */
	static String line(String name) {
		String a = article(name);
		if (a == null) {
			return null;
		}
		String head = head(name);
		return switch (a) {
			case "der" -> "§9der§r " + head;
			case "die" -> "§cdie§r " + head;
			case "das" -> "§adas§r " + head;
			default -> "§ddie§r " + head + " (Pl.)";
		};
	}

	/**
	 * What the teacher voice reads: a one-word name with its article ("der Eichenstamm"), as the reading line shows
	 * it. Longer names stay as they are (their adjectives would need other endings after an article). Not when the
	 * reading line is turned off.
	 */
	static String forVoice(String text) {
		String a = com.spicesfire.sayitenglish.Config.get().readings ? article(text) : null;
		if (a == null || text.trim().contains(" ")) {
			return text;
		}
		return (a.equals("pl") ? "die" : a) + " " + text;
	}

	private static Map<String, String> endings() {
		Map<String, String> m = endings;
		if (m != null) {
			return m;
		}
		m = new HashMap<>();
		try (InputStream in = German.class.getResourceAsStream("/assets/" + SayIt.MOD_ID + "/german_articles.txt")) {
			if (in != null) {
				BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
				for (String l; (l = r.readLine()) != null;) {
					l = l.trim();
					int eq = l.indexOf('=');
					if (!l.isEmpty() && !l.startsWith("#") && eq > 0) {
						m.put(l.substring(0, eq).trim(), l.substring(eq + 1).trim());
					}
				}
			}
		} catch (java.io.IOException e) {
			SayIt.LOGGER.warn("German articles not read: {}", e.toString());
		}
		endings = m;
		return m;
	}
}
