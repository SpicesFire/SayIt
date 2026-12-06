package com.spicesfire.sayitenglish.client;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Korean particles depend on the word before them: 좀비를 but 스켈레톤을. The Korean texts write both forms, like
 * {@code %s(을)를}; once the name is filled in, this picks the right one, so the sentence the player is asked to say
 * is correct. Idea and rules from MayoneJY (GitHub pull request #7).
 */
public final class KoreanParticles {
	private KoreanParticles() {
	}

	private static final Pattern MARKER = Pattern.compile("\\(을\\)를|을\\(를\\)|이\\(가\\)|\\(이\\)가|\\(은\\)는|은\\(는\\)|\\(으\\)로|\\(과\\)와|과\\(와\\)|\\(와\\)과|\\(이\\)나|\\(아\\)야|\\(이\\)에요");

	public static String resolve(String text) {
		if (text == null || text.indexOf('(') < 0) {
			return text;
		}
		Matcher m = MARKER.matcher(text);
		if (!m.find()) {
			return text;
		}
		StringBuilder out = new StringBuilder();
		int last = 0;
		do {
			out.append(text, last, m.start());
			int final_ = finalConsonant(text, m.start());
			// a name that does not end in Hangul (rare: those are not asked) reads as if it ended in a vowel
			boolean closed = final_ > 0;
			String pick = switch (m.group()) {
				case "(을)를", "을(를)" -> closed ? "을" : "를";
				case "이(가)", "(이)가" -> closed ? "이" : "가";
				case "(은)는", "은(는)" -> closed ? "은" : "는";
				case "(으)로" -> closed && final_ != 8 ? "으로" : "로"; // ㄹ takes 로
				case "(과)와", "과(와)", "(와)과" -> closed ? "과" : "와";
				case "(이)나" -> closed ? "이나" : "나";
				case "(아)야" -> closed ? "아" : "야";
				case "(이)에요" -> closed ? "이에요" : "예요";
				default -> m.group();
			};
			out.append(pick);
			last = m.end();
		} while (m.find());
		out.append(text, last, text.length());
		return out.toString();
	}

	/** The final consonant (0 = none, 8 = ㄹ) of the last Hangul syllable before {@code end}, or -1 if it is not Hangul. */
	private static int finalConsonant(String text, int end) {
		for (int i = end - 1; i >= 0; i--) {
			char c = text.charAt(i);
			if (i > 0 && text.charAt(i - 1) == '§') {
				i--; // a colour code (§a, §r)
				continue;
			}
			if (Character.isWhitespace(c) || c == '§') {
				continue;
			}
			return c >= '가' && c <= '힣' ? (c - '가') % 28 : -1;
		}
		return -1;
	}
}
