package com.spicesfire.sayitenglish.client;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.spicesfire.sayitenglish.Config;
import com.spicesfire.sayitenglish.SayIt;
import com.spicesfire.sayitenglish.platform.Platform;

/**
 * How Japanese is read. Kanji have no reading of their own, so the Kuromoji analyzer (IPADIC dictionary,
 * Apache 2.0, about 13 MB) is built into the mod jar like any other library (1.3.3: no longer copied out and loaded
 * in a class loader of its own). Nothing is downloaded. With it every text becomes katakana: the game's "木のツルハシ" and the recognizer's
 * "木の鶴橋" both read キノツルハシ, so they match, and the panel can show furigana and romaji.
 * Until it is there, kana still work and kanji are left as they are.
 */
public final class Japanese {
	private Japanese() {
	}

	private static volatile boolean started;
	private static volatile Object tokenizer;
	private static Method tokenize;
	private static Method surface;
	private static Method reading;
	private static Method partOfSpeech;
	private static final Map<String, String> CACHE = new java.util.concurrent.ConcurrentHashMap<>();

	/** Starts the download/loading once, in the background. */
	public static void prepare() {
		if (started) {
			return;
		}
		started = true;
		Thread t = new Thread(Japanese::load, "sayitenglish-kuromoji");
		t.setDaemon(true);
		t.start();
	}

	private static void load() {
		try {
			// the dictionary is read when the tokenizer is made: a second or two, so off the game thread
			Class<?> tk = Class.forName("com.atilika.kuromoji.ipadic.Tokenizer", true, Japanese.class.getClassLoader());
			Class<?> token = Class.forName("com.atilika.kuromoji.ipadic.Token", true, Japanese.class.getClassLoader());
			Object instance = withOurWords(tk);
			tokenize = tk.getMethod("tokenize", String.class);
			surface = token.getMethod("getSurface");
			reading = token.getMethod("getReading");
			partOfSpeech = token.getMethod("getPartOfSpeechLevel1");
			tokenizer = instance;
			CACHE.clear();
			LINES.clear(); // kana-only lines were made without word breaks
			SayIt.LOGGER.info("Japanese readings ready (Kuromoji)");
			removeOldCopy();
		} catch (Throwable e) {
			SayIt.LOGGER.warn("Japanese readings unavailable: {}", e.toString());
		}
	}

	/**
	 * The tokenizer with our own word list (assets/sayitenglish/japanese_words.csv) on top of IPADIC, which does not
	 * know some Minecraft words (閃緑岩 came out as "閃 midori iwa": no reading line, and the right answer never passed)
	 * and reads others wrong. Without the list if it cannot be read.
	 */
	private static Object withOurWords(Class<?> tk) throws ReflectiveOperationException {
		try (java.io.InputStream in = Japanese.class.getResourceAsStream("/assets/" + SayIt.MOD_ID + "/japanese_words.csv")) {
			if (in != null) {
				Class<?> builder = Class.forName(tk.getName() + "$Builder", true, tk.getClassLoader());
				Object b = builder.getConstructor().newInstance();
				builder.getMethod("userDictionary", java.io.InputStream.class).invoke(b, in);
				return builder.getMethod("build").invoke(b);
			}
			SayIt.LOGGER.warn("Japanese word list missing");
		} catch (IOException | ReflectiveOperationException e) {
			SayIt.LOGGER.warn("Japanese word list not used: {}", e.toString());
		}
		return tk.getConstructor().newInstance();
	}

	/**
	 * Words of one character that are read wrong when they stand alone. They cannot go in the word list: there they
	 * would also be cut out of longer words (金 of 金塊, 土 of 粘土).
	 */
	private static final Map<String, String> ALONE = Map.of("金", "キン", "土", "ツチ", "的", "マト");

	/** A dictionary piece's reading, or null when it has none. */
	private static String readingOf(Object token) throws ReflectiveOperationException {
		String r = ALONE.get((String) surface.invoke(token));
		if (r == null) {
			r = (String) reading.invoke(token);
		}
		return r == null || r.equals("*") ? null : r;
	}

	/** Versions before 1.3.3 copied the two jars to config/sayitenglish/kuromoji: they are not needed any more. */
	private static void removeOldCopy() {
		Path dir = Platform.I.configDir().resolve(SayIt.MOD_ID).resolve("kuromoji");
		for (String name : new String[] {"kuromoji-core-0.9.0.jar", "kuromoji-ipadic-0.9.0.jar"}) {
			try {
				Files.deleteIfExists(dir.resolve(name));
			} catch (IOException ignored) {
				// still open on Windows from an older run: next time
			}
		}
		try {
			Files.deleteIfExists(dir);
		} catch (IOException ignored) {
			// not empty (something of the player's): left alone
		}
	}

	/** Does the text still have kanji (or other Han characters)? */
	static boolean hasKanji(String text) {
		return text.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN);
	}

	/** The whole text in katakana: kanji by their dictionary reading (once Kuromoji is loaded), hiragana converted. */
	public static String katakana(String text) {
		prepare();
		String fixed = fix(text);
		if (fixed != null) {
			return fixed;
		}
		Object tk = tokenizer;
		if (tk == null || !hasKanji(text)) {
			return toKatakana(text);
		}
		return CACHE.computeIfAbsent(text, s -> {
			StringBuilder b = new StringBuilder();
			try {
				for (Object t : (List<?>) tokenize.invoke(tk, s)) {
					String r = readingOf(t);
					b.append(r == null ? (String) surface.invoke(t) : r);
				}
			} catch (ReflectiveOperationException e) {
				return toKatakana(s);
			}
			return toKatakana(b.toString());
		});
	}

	/** Furigana: the reading in hiragana. */
	public static String hiragana(String text) {
		return toHiragana(katakana(text));
	}

	/**
	 * 1.3.13: the text as the built-in voice should get it. Supertonic guesses kanji and gets rarer words wrong (原木
	 * came out as "ie no ku" or "hare me", never "genboku"), so every word with kanji is given in hiragana by its
	 * dictionary reading, and the particles は and へ as they sound (わ, え); other kana and punctuation stay as written. Unchanged while Kuromoji is loading.
	 */
	static String forVoice(String text) {
		if (!hasKanji(text)) {
			return text;
		}
		prepare();
		String fixed = fix(text);
		if (fixed != null) {
			return toHiragana(fixed);
		}
		Object tk = tokenizer;
		if (tk == null) {
			return text;
		}
		StringBuilder b = new StringBuilder();
		try {
			for (Object t : (List<?>) tokenize.invoke(tk, text)) {
				String s = (String) surface.invoke(t);
				String r = hasKanji(s) ? readingOf(t) : null;
				if (r == null && "助詞".equals(partOfSpeech.invoke(t))) {
					// with no kanji around it the voice reads the particles as written: は "ha", へ "he"
					r = s.equals("は") ? "ワ" : s.equals("へ") ? "エ" : null;
				}
				b.append(r == null ? s : toHiragana(r));
			}
		} catch (ReflectiveOperationException e) {
			return text;
		}
		return b.toString();
	}

	/**
	 * The reading line under a Japanese word, as the player chose (Config.japaneseReading): romaji, with the
	 * hiragana in front when the word has kanji ("さるのこしかけ · sarunokoshikake"), only one of the two, or
	 * nothing (""). Words and particles may be spaced ("き の つるはし · ki no tsuruhashi"). Null while the kanji
	 * cannot be read yet.
	 */
	public static String line(String text) {
		String kana = katakana(text);
		if (hasKanji(kana)) {
			return null;
		}
		Config c = Config.get();
		// drawn every frame: kept per text and choice (a missing Kuromoji gives null above, so is never kept)
		// a corrected reading is one word: the dictionary's word breaks may be what was wrong
		boolean spaced = c.japaneseSpaces && fix(text) == null;
		return LINES.computeIfAbsent(c.japaneseReading + spaced + c.furiganaKanjiOnly + "|" + text, k -> line(text, kana, c, spaced));
	}

	private static final Map<String, String> LINES = new java.util.concurrent.ConcurrentHashMap<>();

	/**
	 * Reading corrections (assets/sayitenglish/reading_overrides.json: word → reading in hiragana or katakana). The
	 * dictionary sometimes reads a kanji word wrong; players report fixes on GitHub (language-data), and resource
	 * packs can add their own (every pack's table is read, later ones win).
	 */
	private static volatile Map<String, String> fixes;

	/** The corrected reading of the whole text in katakana, or null when there is none. */
	static String fix(String text) {
		Map<String, String> m = fixes;
		if (m == null) {
			m = loadFixes();
			fixes = m;
		}
		return m.get(text);
	}

	/** Resource packs changed: read the corrections again. */
	public static void forgetFixes() {
		fixes = null;
		LINES.clear();
		CACHE.clear();
	}

	private static Map<String, String> loadFixes() {
		Map<String, String> out = new HashMap<>();
		try {
			var resources = net.minecraft.client.Minecraft.getInstance().getResourceManager();
			for (var res : resources.getResourceStack(SayIt.id("reading_overrides.json"))) {
				try (java.io.Reader r = res.openAsReader()) {
					var json = com.google.gson.JsonParser.parseReader(r).getAsJsonObject();
					for (var e : json.entrySet()) {
						if (!e.getKey().startsWith("_") && e.getValue().isJsonPrimitive()) {
							out.put(e.getKey(), toKatakana(e.getValue().getAsString()));
						}
					}
				}
			}
		} catch (Exception e) {
			SayIt.LOGGER.warn("Could not read the Japanese reading corrections: {}", e.toString());
		}
		return out;
	}

	private static String line(String text, String kana, Config c, boolean spaced) {
		List<Word> words = spaced ? words(text) : List.of(new Word(kana, false));
		String romaji = String.join(" ", words.stream().map(Word::romaji).toList());
		String furigana = !hasKanji(text) ? ""
				: c.furiganaKanjiOnly ? kanjiOnly(text, spaced)
				: String.join(" ", words.stream().map(w -> toHiragana(w.kana())).toList());
		return switch (c.japaneseReading) {
			case "none" -> "";
			case "romaji" -> romaji;
			case "furigana" -> furigana; // kana-only words need none
			default -> furigana.isEmpty() ? romaji : furigana + " · " + romaji;
		};
	}

	/** One spaced word of a reading: katakana, and whether it is a particle (は reads "wa", へ "e" then). */
	record Word(String kana, boolean particle) {
		String romaji() {
			if (particle && kana.equals("ハ")) {
				return "wa";
			}
			return particle && kana.equals("ヘ") ? "e" : romajiOf(kana);
		}
	}

	/**
	 * The reading word by word (木のツルハシ → キ, ノ, ツルハシ); the whole text while Kuromoji is loading.
	 * Kuromoji splits finer than a learner wants, so pieces are joined back: katakana runs (ツル + ハシ),
	 * verb endings (釣っ + た) and punctuation go with the word before them.
	 */
	/**
	 * 1.3.6: furigana for the kanji parts only: a dictionary piece with kanji is read in hiragana, kana pieces are kept
	 * as written, so katakana stays katakana (木のツルハシ → きのツルハシ). A corrected reading has no pieces: all hiragana.
	 */
	private static String kanjiOnly(String text, boolean spaced) {
		Object tk = tokenizer;
		String fixed = fix(text);
		if (tk == null || fixed != null) {
			return toHiragana(fixed != null ? fixed : katakana(text));
		}
		StringBuilder b = new StringBuilder();
		try {
			for (Object t : (List<?>) tokenize.invoke(tk, text)) {
				String s = (String) surface.invoke(t);
				String r = readingOf(t);
				String piece = hasKanji(s) && r != null ? toHiragana(toKatakana(r)) : s;
				if (spaced && b.length() > 0 && !piece.isBlank()) {
					b.append(' ');
				}
				b.append(piece.trim());
			}
		} catch (ReflectiveOperationException e) {
			return toHiragana(katakana(text));
		}
		return b.toString();
	}

	/** One dictionary piece as written and its reading in katakana. */
	record Piece(String surface, String kana) {
	}

	/** The text cut into dictionary pieces (for the speech model, which knows words, not whole names); empty while loading. */
	static List<Piece> pieces(String text) {
		Object tk = tokenizer;
		List<Piece> out = new ArrayList<>();
		if (tk == null) {
			return out;
		}
		try {
			for (Object t : (List<?>) tokenize.invoke(tk, text)) {
				String s = ((String) surface.invoke(t)).trim();
				if (s.codePoints().anyMatch(Character::isLetterOrDigit)) {
					String r = readingOf(t);
					out.add(new Piece(s, toKatakana(r == null ? s : r)));
				}
			}
		} catch (ReflectiveOperationException e) {
			out.clear();
		}
		return out;
	}

	static List<Word> words(String text) {
		Object tk = tokenizer;
		if (tk == null) {
			return List.of(new Word(katakana(text), false));
		}
		List<Word> out = new ArrayList<>();
		boolean lastKatakana = false;
		try {
			for (Object t : (List<?>) tokenize.invoke(tk, text)) {
				String s = (String) surface.invoke(t);
				String r = readingOf(t);
				String w = toKatakana(r == null ? s : r).trim();
				if (w.isEmpty()) {
					continue;
				}
				String pos = (String) partOfSpeech.invoke(t);
				boolean katakanaWord = s.codePoints().allMatch(cp -> cp >= 0x30A1 && cp <= 0x30FC);
				boolean joins = !out.isEmpty() && (pos.equals("助動詞") || pos.equals("記号")
						|| (katakanaWord && lastKatakana) || out.get(out.size() - 1).kana().endsWith("ッ"));
				if (joins) {
					Word prev = out.remove(out.size() - 1);
					out.add(new Word(prev.kana() + w, false));
				} else {
					out.add(new Word(w, pos.equals("助詞")));
				}
				lastKatakana = katakanaWord;
			}
		} catch (ReflectiveOperationException e) {
			return List.of(new Word(katakana(text), false));
		}
		return out.isEmpty() ? List.of(new Word(katakana(text), false)) : out;
	}

	static String toHiragana(String katakana) {
		StringBuilder b = new StringBuilder();
		for (int cp : katakana.codePoints().toArray()) {
			b.appendCodePoint(cp >= 0x30A1 && cp <= 0x30F6 ? cp - 0x60 : cp);
		}
		return b.toString();
	}

	private static String toKatakana(String s) {
		StringBuilder b = new StringBuilder();
		for (int cp : s.codePoints().toArray()) {
			b.appendCodePoint(cp >= 0x3041 && cp <= 0x3096 ? cp + 0x60 : cp);
		}
		return b.toString();
	}

	// ------------------------------------------------------------------ romaji (Hepburn)

	private static final Map<String, String> KANA = new HashMap<>();

	static {
		String[] t = {
				"ア", "a", "イ", "i", "ウ", "u", "エ", "e", "オ", "o", "カ", "ka", "キ", "ki", "ク", "ku", "ケ", "ke", "コ", "ko",
				"サ", "sa", "シ", "shi", "ス", "su", "セ", "se", "ソ", "so", "タ", "ta", "チ", "chi", "ツ", "tsu", "テ", "te", "ト", "to",
				"ナ", "na", "ニ", "ni", "ヌ", "nu", "ネ", "ne", "ノ", "no", "ハ", "ha", "ヒ", "hi", "フ", "fu", "ヘ", "he", "ホ", "ho",
				"マ", "ma", "ミ", "mi", "ム", "mu", "メ", "me", "モ", "mo", "ヤ", "ya", "ユ", "yu", "ヨ", "yo",
				"ラ", "ra", "リ", "ri", "ル", "ru", "レ", "re", "ロ", "ro", "ワ", "wa", "ヰ", "i", "ヱ", "e", "ヲ", "o", "ン", "n",
				"ガ", "ga", "ギ", "gi", "グ", "gu", "ゲ", "ge", "ゴ", "go", "ザ", "za", "ジ", "ji", "ズ", "zu", "ゼ", "ze", "ゾ", "zo",
				"ダ", "da", "ヂ", "ji", "ヅ", "zu", "デ", "de", "ド", "do", "バ", "ba", "ビ", "bi", "ブ", "bu", "ベ", "be", "ボ", "bo",
				"パ", "pa", "ピ", "pi", "プ", "pu", "ペ", "pe", "ポ", "po", "ヴ", "vu",
				"ァ", "a", "ィ", "i", "ゥ", "u", "ェ", "e", "ォ", "o", "ャ", "ya", "ュ", "yu", "ョ", "yo", "ヮ", "wa",
				"キャ", "kya", "キュ", "kyu", "キョ", "kyo", "シャ", "sha", "シュ", "shu", "ショ", "sho", "シェ", "she",
				"チャ", "cha", "チュ", "chu", "チョ", "cho", "チェ", "che", "ニャ", "nya", "ニュ", "nyu", "ニョ", "nyo",
				"ヒャ", "hya", "ヒュ", "hyu", "ヒョ", "hyo", "ミャ", "mya", "ミュ", "myu", "ミョ", "myo",
				"リャ", "rya", "リュ", "ryu", "リョ", "ryo", "ギャ", "gya", "ギュ", "gyu", "ギョ", "gyo",
				"ジャ", "ja", "ジュ", "ju", "ジョ", "jo", "ジェ", "je", "ビャ", "bya", "ビュ", "byu", "ビョ", "byo",
				"ピャ", "pya", "ピュ", "pyu", "ピョ", "pyo", "ファ", "fa", "フィ", "fi", "フェ", "fe", "フォ", "fo",
				"ティ", "ti", "ディ", "di", "トゥ", "tu", "ドゥ", "du", "ウィ", "wi", "ウェ", "we", "ウォ", "wo",
				"ヴァ", "va", "ヴィ", "vi", "ヴェ", "ve", "ヴォ", "vo", "ツァ", "tsa"};
		for (int i = 0; i < t.length; i += 2) {
			KANA.put(t[i], t[i + 1]);
		}
	}

	/** Hepburn romaji of the reading; kanji that could not be read stay as they are. */
	public static String romaji(String text) {
		return romajiOf(katakana(text));
	}

	private static String romajiOf(String k) {
		StringBuilder b = new StringBuilder();
		boolean doubleNext = false;
		for (int i = 0; i < k.length(); i++) {
			char ch = k.charAt(i);
			if (ch == 'ッ') {
				doubleNext = true;
				continue;
			}
			if (ch == 'ー') {
				// long vowel: repeat the last one (ツルハシー → tsuruhashii)
				for (int j = b.length() - 1; j >= 0; j--) {
					if ("aeiou".indexOf(b.charAt(j)) >= 0) {
						b.append(b.charAt(j));
						break;
					}
				}
				continue;
			}
			String r = i + 1 < k.length() ? KANA.get(k.substring(i, i + 2)) : null;
			if (r != null) {
				i++;
			} else {
				r = KANA.get(String.valueOf(ch));
			}
			if (r == null) {
				r = switch (ch) {
					case '・', '　' -> " ";
					case '、' -> ",";
					case '。' -> ".";
					default -> String.valueOf(ch);
				};
			} else if (doubleNext) {
				r = (r.startsWith("ch") ? "t" : r.substring(0, 1)) + r;
			}
			doubleNext = false;
			b.append(r);
		}
		return b.toString();
	}
}
