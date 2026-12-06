package com.spicesfire.sayitenglish.client;

import java.util.ArrayList;
import java.util.List;

/**
 * A word cut into syllables for the teacher to say slowly, with a small pause after each one ("Weizen-körner" →
 * "Wei, zen, kör, ner"). Latin, Cyrillic and Greek letters by their vowels (one consonant goes to the next syllable,
 * of two or more the first stays: "ham-mer", "Kör-ner"); Chinese and Korean one character at a time; Japanese one
 * kana sound at a time from its reading. Good enough to hear each part, not a dictionary hyphenation.
 */
public final class Syllables {
	private Syllables() {
	}

	private static final String VOWELS = "aeiouyäöüåæøéèêëáàâãíìîïóòôõúùûąęœαεηιουωάέήίόύώаеёиоуыэюяіїєaeiouy";

	private static boolean vowel(char c) {
		return VOWELS.indexOf(Character.toLowerCase(c)) >= 0;
	}

	/** The text with ", " between its syllables (the speech voices pause there). */
	public static String split(String text, String language) {
		if (text == null || text.isBlank()) {
			return text;
		}
		if (language.equals("ja")) {
			return kana(Japanese.katakana(text));
		}
		if (com.spicesfire.sayitenglish.Languages.chinese(language) || language.equals("ko")) {
			List<String> parts = new ArrayList<>();
			text.codePoints().filter(cp -> !Character.isWhitespace(cp)).forEach(cp -> parts.add(new String(Character.toChars(cp))));
			return String.join(language.equals("ko") ? ", " : "，", parts);
		}
		List<String> out = new ArrayList<>();
		for (String word : text.split("[\\s\\-]+")) {
			List<String> parts = word(word);
			// a short word (one or two syllables) is said whole: cut in two it only sounds broken
			if (parts.size() <= 2) {
				out.add(word);
			} else {
				out.addAll(parts);
			}
		}
		return String.join(", ", out);
	}

	/** Letters read as one sound: never cut between them. */
	private static final String[] TOGETHER = {"sch", "ch", "sh", "th", "ph", "ck", "ng", "qu", "gh", "sz", "cz",
			"rz", "dz", "dzs", "cs", "zs", "gy", "ly", "ny", "ty", "ij", "kh", "zh", "ts", "щ"};
	/** Pairs that can start a syllable together ("ta-bla", "Ka-pri"): the cut goes before both. */
	private static final String[] ONSETS = {"bl", "br", "cl", "cr", "dr", "fl", "fr", "gl", "gr", "kl", "kr", "pl", "pr",
			"tr", "bр", "бр", "бл", "вр", "гр", "гл", "др", "кр", "кл", "пр", "пл", "тр", "фр", "хр", "ст", "st", "sp", "sk"};
	/** Cyrillic signs that belong to the sound before them. */
	private static final String SOFT = "ьъй";

	/** Where to cut in the consonants between two vowels (an index into the word). */
	private static int cutPoint(String w, int from, int to) {
		String cluster = w.substring(from, to).toLowerCase(java.util.Locale.ROOT);
		int n = cluster.length();
		if (n <= 1) {
			return from; // V-CV
		}
		// the whole cluster is one sound (sch, ch, sh…): it starts the next syllable
		for (String t : TOGETHER) {
			if (cluster.equals(t)) {
				return from;
			}
		}
		// soft sign / й right after the vowel stays with it
		int start = 0;
		while (start < n && SOFT.indexOf(cluster.charAt(start)) >= 0) {
			start++;
		}
		if (n - start <= 1) {
			return from + start;
		}
		String rest = cluster.substring(start);
		// "sch" (and what follows it) starts the next syllable: Diamant-schwert, Fla-sche
		int sch = rest.indexOf("sch");
		if (sch >= 0) {
			return from + start + sch;
		}
		// a pair that can start a syllable goes to the next one
		for (String o : ONSETS) {
			if (rest.endsWith(o) && rest.length() >= o.length()) {
				int cut = from + start + rest.length() - o.length();
				return keepTogether(cluster, from, cut);
			}
		}
		// otherwise the first consonant stays (ham-mer, Kör-ner), unless it begins a letter group
		return keepTogether(cluster, from, from + start + 1);
	}

	/** Moves a cut out of the middle of a letter group (s|ch → |sch). */
	private static int keepTogether(String cluster, int from, int cut) {
		for (String t : TOGETHER) {
			int at = cluster.indexOf(t);
			while (at >= 0) {
				int a = from + at, b = a + t.length();
				if (cut > a && cut < b) {
					return a; // the group starts the next syllable
				}
				at = cluster.indexOf(t, at + 1);
			}
		}
		return cut;
	}

	/** One word's syllables. */
	private static List<String> word(String w) {
		List<String> out = new ArrayList<>();
		// where each vowel group starts and ends
		List<int[]> nuclei = new ArrayList<>();
		for (int i = 0; i < w.length(); i++) {
			if (vowel(w.charAt(i))) {
				int j = i;
				while (j + 1 < w.length() && vowel(w.charAt(j + 1))) {
					j++;
				}
				nuclei.add(new int[] {i, j});
				i = j;
			}
		}
		if (nuclei.size() <= 1) {
			out.add(w);
			return out;
		}
		int start = 0;
		for (int k = 0; k < nuclei.size() - 1; k++) {
			int afterVowel = nuclei.get(k)[1] + 1;
			int nextVowel = nuclei.get(k + 1)[0];
			int cut = cutPoint(w, afterVowel, nextVowel);
			if (cut <= start) {
				continue;
			}
			out.add(w.substring(start, cut));
			start = cut;
		}
		out.add(w.substring(start));
		return out;
	}

	/** Japanese: one sound (mora) at a time; small kana, the long mark and ッ go with the sound before. */
	private static String kana(String katakana) {
		List<String> out = new ArrayList<>();
		String attach = "ァィゥェォャュョヮーぁぃぅぇぉゃゅょ";
		for (int i = 0; i < katakana.length(); i++) {
			char c = katakana.charAt(i);
			if (Character.isWhitespace(c)) {
				continue;
			}
			if (!out.isEmpty() && attach.indexOf(c) >= 0) {
				out.set(out.size() - 1, out.get(out.size() - 1) + c);
			} else {
				out.add(String.valueOf(c));
			}
		}
		return String.join("、", out);
	}
}
