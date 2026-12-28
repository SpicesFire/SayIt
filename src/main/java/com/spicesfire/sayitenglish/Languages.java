package com.spicesfire.sayitenglish;

import java.util.List;

/**
 * The languages a player can learn. Each one has: a short code, the Minecraft language files the item names
 * come from, its name in itself, and the offline model that hears it — a small Vosk model, or for languages
 * Vosk has none for, a Whisper (ggml) model run locally with whisper.cpp.
 */
public final class Languages {
	private Languages() {
	}

	/**
	 * @param mcFiles Minecraft language files, later ones winning; a file the game version lacks is skipped
	 *                (kept as a list in case a language is renamed between versions)
	 * @param voskModel Vosk model name, or empty
	 * @param whisperModel URL of a local Whisper ggml model, or empty
	 */
	public record Lang(String code, List<String> mcFiles, String selfName, String voskModel, String whisperModel) {
		/** Only English gets the letter-alike sound key and "a/an" articles. */
		public boolean english() {
			return code.equals("en");
		}

		/** Can it be heard without internet? */
		public boolean offline() {
			return !voskModel.isEmpty() || !whisperModel.isEmpty();
		}

		/** The main Minecraft language file (the newest name). */
		public String mc() {
			return mcFiles.get(mcFiles.size() - 1);
		}
	}

	private static Lang vosk(String code, String mc, String selfName, String model) {
		return new Lang(code, List.of(mc), selfName, model, "");
	}

	public static final List<Lang> ALL = List.of(
			vosk("en", "en_us", "English", "vosk-model-small-en-us-0.15"),
			vosk("de", "de_de", "Deutsch", "vosk-model-small-de-0.15"),
			vosk("es", "es_es", "Español", "vosk-model-small-es-0.42"),
			vosk("fr", "fr_fr", "Français", "vosk-model-small-fr-0.22"),
			vosk("it", "it_it", "Italiano", "vosk-model-small-it-0.22"),
			vosk("pt", "pt_br", "Português", "vosk-model-small-pt-0.3"),
			vosk("ru", "ru_ru", "Русский", "vosk-model-small-ru-0.22"),
			vosk("tr", "tr_tr", "Türkçe", "vosk-model-small-tr-0.3"),
			// Mandarin: names come from zh_cn (Simplified); compared character by character (see Scorer)
			vosk("zh", "zh_cn", "中文", "vosk-model-small-cn-0.22"),
			// 1.2.0: Traditional Chinese (Taiwan), names from zh_tw, the same Mandarin model (answers are compared by
			// sound), read with Zhuyin (ㄅㄆㄇㄈ) or pinyin
			vosk("zh-TW", "zh_tw", "繁體中文", "vosk-model-small-cn-0.22"),
			// Japanese: kanji + kana names from ja_jp; compared character by character like Chinese
			vosk("ja", "ja_jp", "日本語", "vosk-model-small-ja-0.22"),
			// Korean: Hangul names from ko_kr, with a Revised Romanization reading line (see Romanizer)
			vosk("ko", "ko_kr", "한국어", "vosk-model-small-ko-0.22"),
			vosk("pl", "pl_pl", "Polski", "vosk-model-small-pl-0.22"),
			vosk("uk", "uk_ua", "Українська", "vosk-model-small-uk-v3-nano"),
			// Vosk has no Norwegian model: NB-Whisper base (National Library of Norway, Apache 2.0), quantized, ~55 MB
			new Lang("no", List.of("no_no"), "Norsk", "",
					"https://huggingface.co/NbAiLab/nb-whisper-base/resolve/main/ggml-model-q5_0.bin"),
			// nor a Hungarian one: multilingual Whisper small (OpenAI, MIT), quantized, ~190 MB — base hears
			// Hungarian too poorly
			new Lang("hu", List.of("hu_hu"), "Magyar", "",
					"https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin"),
			// Swedish (Vosk's model is ~290 MB) and Finnish (no Vosk model): the same Whisper small as Hungarian,
			// downloaded once and shared by all three
			new Lang("sv", List.of("sv_se"), "Svenska", "",
					"https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin"),
			new Lang("fi", List.of("fi_fi"), "Suomi", "",
					"https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin"),
			// 1.2.0: Dutch has a small Vosk model; Danish, Greek and Filipino use the shared Whisper small
			vosk("nl", "nl_nl", "Nederlands", "vosk-model-small-nl-0.22"),
			new Lang("da", List.of("da_dk"), "Dansk", "",
					"https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin"),
			new Lang("el", List.of("el_gr"), "Ελληνικά", "",
					"https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin"),
			// Filipino: Minecraft's fil_ph; Whisper knows it as Tagalog ("tl")
			new Lang("fil", List.of("fil_ph"), "Filipino", "",
					"https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin"),
			// Arabic: names from ar_sa, written right to left (drawn through Minecraft's own shaping), Whisper small
			new Lang("ar", List.of("ar_sa"), "العربية", "",
					"https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin"),
			// Cantonese: names from zh_hk (Traditional), Jyutping reading; Whisper small hears it as Chinese, so
			// speech is only a rough match here (typing and multiple choice work fully)
			new Lang("yue", List.of("zh_hk"), "粵語", "",
					"https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin"),
			// 1.3.5: eight more, each with a small Vosk model (Estonian: the shared Whisper small) and an almost
			// complete Minecraft translation. Hindi and Kazakh get a Latin reading line (see Romanizer).
			vosk("cs", "cs_cz", "Čeština", "vosk-model-small-cs-0.4-rhasspy"),
			vosk("vi", "vi_vn", "Tiếng Việt", "vosk-model-small-vn-0.4"),
			vosk("ca", "ca_es", "Català", "vosk-model-small-ca-0.4"),
			vosk("eo", "eo_uy", "Esperanto", "vosk-model-small-eo-0.42"),
			vosk("hi", "hi_in", "हिन्दी", "vosk-model-small-hi-0.22"),
			vosk("kk", "kk_kz", "Қазақша", "vosk-model-small-kz-0.42"),
			vosk("uz", "uz_uz", "Oʻzbekcha", "vosk-model-small-uz-0.22"),
			new Lang("et", List.of("et_ee"), "Eesti", "", "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin"),
			// 1.3.13: Slovak. Vosk has no Slovak model, so the shared Whisper small hears it; Minecraft's sk_sk is
			// almost complete (about 99% of item, block, creature and biome names)
			new Lang("sk", List.of("sk_sk"), "Slovenčina", "", "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin"));

	/**
	 * 1.3.0: regional variants, picked by the player (client only). The same speech model hears both; the item
	 * names come from the region's Minecraft file laid over the main one. Language code → its Minecraft files, the
	 * main one first.
	 */
	public static final java.util.Map<String, List<String>> DIALECTS = java.util.Map.of(
			"es", List.of("es_es", "es_mx"),
			"fr", List.of("fr_fr", "fr_ca"),
			"pt", List.of("pt_br", "pt_pt"));

	/** A dialect's name in its own language (not translated: it is how its speakers call it). */
	public static String dialectName(String mcFile) {
		return switch (mcFile) {
			case "es_es" -> "España";
			case "es_mx" -> "Latinoamérica";
			case "fr_fr" -> "France";
			case "fr_ca" -> "Québec";
			case "pt_br" -> "Brasil";
			case "pt_pt" -> "Portugal";
			default -> mcFile;
		};
	}

	/** The language with this code; English for anything unknown. */
	public static Lang of(String code) {
		for (Lang l : ALL) {
			if (l.code().equals(code)) {
				return l;
			}
		}
		return ALL.get(0);
	}

	/** Mandarin, Simplified or Traditional: compared by sound, one character at a time. */
	public static boolean chinese(String code) {
		return "zh".equals(code) || "zh-TW".equals(code) || "yue".equals(code);
	}

	public static boolean known(String code) {
		return ALL.stream().anyMatch(l -> l.code().equals(code));
	}
}
