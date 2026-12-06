package com.spicesfire.sayitenglish;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * How close what was heard is to the target, 0-100. Speech engines spell things their own way
 * ("holt spits haka"), so the comparison is done twice — on letters and on a rough sound key — and the
 * better one wins. Inside a longer phrase the best-matching run of words counts ("uh, wooden pickaxe I think").
 */
public final class Scorer {
	private Scorer() {
	}

	public static int score(String heard, String target) {
		return score(heard, target, true);
	}

	/** {@code english}: also compare English sound keys (other languages are compared on letters). */
	public static int score(String heard, String target, boolean english) {
		List<String> h = words(heard);
		List<String> t = words(target);
		if (h.isEmpty() || t.isEmpty()) {
			return 0;
		}
		String tj = String.join("", t);
		double best = 0;
		// every run of heard words whose length is near the target's word count
		for (int len = Math.max(1, t.size() - 1); len <= Math.min(h.size(), t.size() + 2); len++) {
			for (int i = 0; i + len <= h.size(); i++) {
				String hj = String.join("", h.subList(i, i + len));
				best = Math.max(best, english ? blended(hj, tj) : similarity(hj, tj));
			}
		}
		if (t.size() >= 3) {
			// sentences: also how many target words were heard (order-free, each fuzzy)
			best = Math.max(best, wordCoverage(h, t, english));
		}
		return (int) Math.round(Math.min(1.0, best) * 100);
	}

	/** Share of target words that were heard (each one at least 75% similar on letters or sound). */
	private static double wordCoverage(List<String> h, List<String> t, boolean english) {
		double sum = 0;
		// each heard word counts once: "橡 木" must not match both 木 of "橡木原木"
		boolean[] used = new boolean[h.size()];
		for (String tw : t) {
			double b = 0;
			int at = -1;
			for (int i = 0; i < h.size(); i++) {
				if (used[i]) {
					continue;
				}
				double v = english ? blended(h.get(i), tw) : similarity(h.get(i), tw);
				if (v > b) {
					b = v;
					at = i;
				}
			}
			if (at >= 0 && b >= 0.75) {
				used[at] = true;
			}
			sum += b >= 0.75 ? b : b * 0.5;
		}
		return sum / t.size();
	}

	public static List<String> words(String s) {
		List<String> out = new ArrayList<>();
		if (s == null) {
			return out;
		}
		// Turkish dotless i and German sharp s first, then accents off: "Işık"/"isik", "Straße"/"strasse" meet
		String n = s.replace("ı", "i").replace("İ", "i").replace("ß", "ss");
		n = Normalizer.normalize(n, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
		for (String w : n.split("[^\\p{L}\\p{N}]+")) {
			if (w.isEmpty()) {
				continue;
			}
			if (w.codePoints().anyMatch(Scorer::han)) {
				// Chinese has no spaces and speech engines space its characters freely ("木 镐" / "木镐"):
				// every Han character is its own word, so both line up
				StringBuilder rest = new StringBuilder();
				for (int cp : w.codePoints().toArray()) {
					if (han(cp)) {
						if (rest.length() > 0) {
							out.add(rest.toString());
							rest.setLength(0);
						}
						out.add(new String(Character.toChars(cp)));
					} else {
						rest.appendCodePoint(cp);
					}
				}
				if (rest.length() > 0) {
					out.add(rest.toString());
				}
			} else {
				out.add(w);
			}
		}
		return out;
	}

	/**
	 * Letters, or mostly sound with a little letters: sounding right is enough for a high score, but a word
	 * that merely sounds a bit like the target ("cola" for "coal") does not pass on sound alone.
	 */
	static double blended(String a, String b) {
		double letters = similarity(a, b);
		return Math.max(letters, 0.85 * similarity(sound(a), sound(b)) + 0.15 * letters);
	}

	/** A Chinese or Japanese character (Han, hiragana, katakana)? These are compared one by one. */
	static boolean han(int codePoint) {
		Character.UnicodeScript s = Character.UnicodeScript.of(codePoint);
		return s == Character.UnicodeScript.HAN || s == Character.UnicodeScript.HIRAGANA || s == Character.UnicodeScript.KATAKANA;
	}

	static double similarity(String a, String b) {
		if (a.isEmpty() && b.isEmpty()) {
			return 1;
		}
		int d = levenshtein(a, b);
		return 1.0 - (double) d / Math.max(a.length(), b.length());
	}

	static int levenshtein(String a, String b) {
		int[] prev = new int[b.length() + 1];
		int[] cur = new int[b.length() + 1];
		for (int j = 0; j <= b.length(); j++) {
			prev[j] = j;
		}
		for (int i = 1; i <= a.length(); i++) {
			cur[0] = i;
			for (int j = 1; j <= b.length(); j++) {
				int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
				cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
			}
			int[] x = prev;
			prev = cur;
			cur = x;
		}
		return prev[b.length()];
	}

	/**
	 * A rough English sound key: letters that sound alike collapse into one, vowels inside a word
	 * become one mark, doubled letters shrink. "Netherite" and "nether right" end up close.
	 */
	static String sound(String w) {
		String s = w.replace("ph", "f").replace("ck", "k").replace("qu", "kw").replace("wh", "w")
				.replace("tion", "xn").replace("th", "0").replace("sh", "x").replace("ch", "x").replace("gh", "");
		StringBuilder b = new StringBuilder();
		char last = 0;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			char k = switch (c) {
				case 'a', 'e', 'i', 'o', 'u', 'y' -> 'a';
				case 'c', 'k', 'q', 'g' -> 'k';
				case 's', 'z' -> 's';
				case 'b', 'p' -> 'p';
				case 'd', 't' -> 't';
				case 'v', 'f', 'w' -> 'f';
				case 'm', 'n' -> 'n';
				case 'h' -> 0;
				default -> c;
			};
			if (k != 0 && k != last) {
				b.append(k);
				last = k;
			}
		}
		return b.toString();
	}
}
