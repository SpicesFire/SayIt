package com.spicesfire.sayitenglish.client;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream;

import com.spicesfire.sayitenglish.Config;
import com.spicesfire.sayitenglish.SayIt;
import com.spicesfire.sayitenglish.platform.Platform;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * 1.3.7: the built-in teacher voice. Natural Piper voices run inside the game with sherpa-onnx (its classes and
 * native libraries are part of the mod jar), so there is no program to install and it works on Windows, Linux and
 * macOS. Only the voice of the learned language (about 20 MB of data: the voice model, its tokens and the
 * espeak-ng pronunciation data) is downloaded, once and only after the player agreed, from sherpa-onnx's GitHub
 * releases into {@code config/sayitenglish/models/voices/}. A player may also download the archive themselves and
 * put it in that folder. Each word is kept as a WAV once it was read, so it is not made again.
 *
 * <p>Japanese, Korean, Estonian, Filipino, Esperanto and Uzbek have no Piper voice: one shared Supertonic 3 model
 * (about 123 MB, OpenRAIL-M, 31 languages, also run by sherpa-onnx) reads them. Filipino is read as Indonesian,
 * Esperanto as Croatian and Uzbek as Turkish (Supertonic has no such language; these sound closest, checked with
 * Whisper). Cantonese has no built-in voice: the computer's own voices read it.
 */
final class Piper {
	private Piper() {
	}

	private static final String RELEASE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/";

	/**
	 * A voice: the archive name (without "vits-piper-" and ".tar.bz2"), its exact size, and whether it is a man's.
	 * A Supertonic voice has {@code speak}: the model's language the text is read in (null for a Piper voice).
	 */
	private record Voice(String name, long size, boolean male, String speak) {
		boolean supertonic() {
			return speak != null;
		}
	}

	/** 1.3.7: the one Supertonic 3 model shared by its languages. */
	private static final String ST_NAME = "supertonic-3";
	private static final String ST_ARCHIVE = "sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2";
	private static final long ST_SIZE = 128774318;
	/** Its voices: 0-4 are women's, 5-9 men's (measured by pitch); one clear voice of each is used. */
	private static final int ST_WOMAN = 1, ST_MAN = 7;

	private static final Map<String, Voice> VOICE = new HashMap<>();

	private static void v(String language, String name, long size, boolean male) {
		VOICE.put(language, new Voice(name, size, male, null));
	}

	private static void st(String language, String speak) {
		VOICE.put(language, new Voice(ST_NAME, ST_SIZE, false, speak));
	}

	static {
		v("en", "en_US-lessac-medium-int8", 20969179, false);
		v("tr", "tr_TR-dfki-medium-int8", 21135582, true);
		v("de", "de_DE-thorsten-medium-int8", 20949833, true);
		v("es", "es_ES-davefx-medium-int8", 21171632, true);
		v("fr", "fr_FR-siwis-medium-int8", 20914888, false);
		v("it", "it_IT-paola-medium-int8", 21143212, false);
		v("pt", "pt_BR-faber-medium-int8", 21336772, true);
		v("pl", "pl_PL-gosia-medium-int8", 21109262, false);
		v("ru", "ru_RU-irina-medium-int8", 21149417, false);
		v("uk", "uk_UA-ukrainian_tts-medium-int8", 22767075, false);
		v("zh", "zh_CN-xiao_ya-medium-int8", 14016124, false);
		v("zh-TW", "zh_CN-xiao_ya-medium-int8", 14016124, false);
		v("sv", "sv_SE-lisa-medium-int8", 21122674, false);
		v("fi", "fi_FI-harri-medium-int8", 20984753, true);
		v("hu", "hu_HU-anna-medium-int8", 21113090, false);
		v("no", "no_NO-talesyntese-medium-int8", 21072816, true);
		v("nl", "nl_NL-pim-medium-int8", 21127183, true);
		v("da", "da_DK-talesyntese-medium-int8", 21025554, true);
		v("el", "el_GR-rapunzelina-low-int8", 21090546, false);
		v("ar", "ar_JO-kareem-medium-int8", 20968771, true);
		v("kk", "kk_KZ-issai-high-int8", 35999225, false);
		v("cs", "cs_CZ-jirka-medium-int8", 21002417, true);
		v("vi", "vi_VN-vais1000-medium-int8", 21574925, false);
		v("ca", "ca_ES-upc_ona-medium-int8", 21037706, false);
		v("hi", "hi_IN-priyamvada-medium-int8", 21097319, false);
		st("ja", "ja");
		st("ko", "ko");
		st("et", "et");
		st("fil", "id");
		st("eo", "hr");
		st("uz", "tr");
	}

	/**
	 * How much higher (above 1) or lower the voice is played for the chosen voice type, from this language's own
	 * voice: a man's voice made a woman's, a child's, an old man's. Played faster by this much, so the reading is
	 * made slower by the same amount and keeps its pace.
	 */
	static float pitch(String language) {
		Voice v = VOICE.get(language);
		String type = Config.get().voiceType;
		// a Supertonic language has a woman's and a man's voice: the man's for a man or an old man
		boolean male = v != null && (v.supertonic() ? type.equals("man") || type.equals("elder") : v.male());
		return switch (Config.get().voiceType) {
			case "man" -> male ? 1.0f : 0.8f;
			case "child" -> male ? 1.45f : 1.25f;
			case "elder" -> male ? 0.92f : 0.82f;
			default -> male ? 1.25f : 1.0f; // woman
		};
	}

	/** sherpa-onnx's name for this computer ("win-x64", "linux-x64", "osx-aarch64"…), or "" when there is no build. */
	private static String platform() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
		boolean x64 = arch.equals("amd64") || arch.equals("x86_64");
		boolean arm = arch.equals("aarch64") || arch.equals("arm64");
		if (os.contains("win")) {
			return x64 ? "win-x64" : "";
		}
		if (os.contains("mac") || os.contains("darwin")) {
			return x64 ? "osx-x64" : arm ? "osx-aarch64" : "";
		}
		if (os.contains("linux")) {
			return x64 ? "linux-x64" : "";
		}
		return "";
	}

	/** Can the built-in voice run on this computer at all? */
	static boolean systemOk() {
		return !platform().isEmpty();
	}

	/** Is there a built-in voice for this language on this computer? */
	static boolean supports(String language) {
		return systemOk() && VOICE.containsKey(language);
	}

	/** About how big the language's voice is, for the question ("21 MB"). */
	static String size(String language) {
		Voice v = VOICE.get(language);
		return v == null ? "" : Math.round(v.size() / 1048576.0) + " MB";
	}

	// ---- files ----

	private static Path models() {
		// onnxruntime may fail on folders with special letters, like Vosk: the same ASCII fallback is used
		return VoskEngine.modelsDir(Platform.I.configDir().resolve(SayIt.MOD_ID).resolve("models"));
	}

	/** Where the voices are kept (and where a player puts an archive they downloaded themselves). */
	static Path folder() {
		return models().resolve("voices");
	}

	private static String archiveName(Voice v) {
		return v.supertonic() ? ST_ARCHIVE : "vits-piper-" + v.name() + ".tar.bz2";
	}

	private static Path voiceDir(Voice v) {
		return folder().resolve(v.name());
	}

	/** The voice model in the voice's folder (the one .onnx file), or null. */
	private static Path model(Path dir) {
		if (Files.exists(dir.resolve("tts.json"))) { // a Supertonic model
			for (String f : ST_FILES) {
				if (!Files.exists(dir.resolve(f))) {
					return null;
				}
			}
			return dir.resolve("text_encoder.int8.onnx");
		}
		if (!Files.isDirectory(dir) || !Files.exists(dir.resolve("tokens.txt")) || !Files.isDirectory(dir.resolve("espeak-ng-data"))) {
			return null;
		}
		try (Stream<Path> s = Files.list(dir)) {
			return s.filter(p -> p.getFileName().toString().endsWith(".onnx")).findFirst().orElse(null);
		} catch (IOException e) {
			return null;
		}
	}

	private static final String[] ST_FILES = {"duration_predictor.int8.onnx", "text_encoder.int8.onnx",
			"vector_estimator.int8.onnx", "vocoder.int8.onnx", "tts.json", "unicode_indexer.bin", "voice.bin"};

	/** Is the language's voice here and ready to read? */
	static boolean ready(String language) {
		Voice v = VOICE.get(language);
		return v != null && model(voiceDir(v)) != null;
	}

	// ---- native libraries ----

	private static volatile boolean loaded;
	private static volatile String loadError;

	/**
	 * Copies sherpa-onnx's native libraries out of the mod jar into SayIt's folder (once per version) and tells
	 * sherpa-onnx to load them from there, so it never depends on how the mod loader opens jars.
	 */
	private static synchronized boolean loadNative() {
		if (loaded) {
			return true;
		}
		if (loadError != null) {
			return false;
		}
		try {
			String plat = platform();
			Path dir = models().resolve("sherpa-onnx-" + SHERPA_VERSION).resolve(plat);
			Files.createDirectories(dir);
			for (String lib : new String[] {"onnxruntime", "sherpa-onnx-jni"}) {
				String file = System.mapLibraryName(lib);
				Path out = dir.resolve(file);
				try (InputStream in = Piper.class.getResourceAsStream("/sherpa-onnx/native/" + plat + "/" + file)) {
					if (in == null) {
						throw new IOException("missing " + file + " for " + plat + " in the mod jar");
					}
					byte[] bytes = in.readAllBytes();
					if (!Files.exists(out) || Files.size(out) != bytes.length) {
						Path part = dir.resolve(file + ".part");
						Files.write(part, bytes);
						Files.move(part, out, StandardCopyOption.REPLACE_EXISTING);
					}
				}
			}
			System.setProperty("sherpa_onnx.native.path", dir.toAbsolutePath().toString());
			com.k2fsa.sherpa.onnx.LibraryUtils.load();
			loaded = true;
			return true;
		} catch (Throwable t) {
			loadError = t.toString();
			SayIt.LOGGER.warn("The built-in voice could not start (the computer's voice reads instead): {}", loadError);
			return false;
		}
	}

	private static final String SHERPA_VERSION = "1.13.8";

	// ---- reading ----

	/** The voice that is open (one at a time: the learned language's). */
	private static com.k2fsa.sherpa.onnx.OfflineTts tts;
	private static String ttsName = "";

	/** Voices whose model could not be opened this game (not tried again on every word). */
	private static final java.util.Set<String> openFailed = java.util.concurrent.ConcurrentHashMap.newKeySet();

	private static synchronized com.k2fsa.sherpa.onnx.OfflineTts open(Voice v) {
		if (tts != null && ttsName.equals(v.name())) {
			return tts;
		}
		if (openFailed.contains(v.name())) {
			return null;
		}
		if (tts != null) {
			tts.release();
			tts = null;
			ttsName = "";
		}
		Path dir = voiceDir(v);
		Path model = model(dir);
		if (model == null) {
			return null;
		}
		var builder = new com.k2fsa.sherpa.onnx.OfflineTtsModelConfig.Builder();
		if (v.supertonic()) {
			builder.setSupertonic(com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig.builder()
					.setDurationPredictor(file(dir, "duration_predictor.int8.onnx"))
					.setTextEncoder(file(dir, "text_encoder.int8.onnx"))
					.setVectorEstimator(file(dir, "vector_estimator.int8.onnx"))
					.setVocoder(file(dir, "vocoder.int8.onnx"))
					.setTtsJson(file(dir, "tts.json"))
					.setUnicodeIndexer(file(dir, "unicode_indexer.bin"))
					.setVoiceStyle(file(dir, "voice.bin"))
					.build());
		} else {
			builder.setVits(new com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig.Builder()
					.setModel(model.toAbsolutePath().toString())
					.setTokens(file(dir, "tokens.txt"))
					.setDataDir(file(dir, "espeak-ng-data"))
					.build());
		}
		var config = builder
				.setNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2))).setDebug(false).build();
		try {
			tts = new com.k2fsa.sherpa.onnx.OfflineTts(new com.k2fsa.sherpa.onnx.OfflineTtsConfig.Builder().setModel(config).build());
		} catch (RuntimeException e) {
			openFailed.add(v.name());
			SayIt.LOGGER.warn("The built-in voice {} could not be opened (the computer's voice reads instead): {}", v.name(), e.toString());
			return null;
		}
		ttsName = v.name();
		return tts;
	}

	private static String file(Path dir, String name) {
		return dir.resolve(name).toAbsolutePath().toString();
	}

	/**
	 * Closes the open voice (leaving a world): its memory is given back. On its own thread, because a word being made
	 * holds the lock for a few seconds and the game must not freeze while leaving.
	 */
	static void close() {
		Thread t = new Thread(Piper::closeNow, "sayitenglish-voice-close");
		t.setDaemon(true);
		t.start();
	}

	private static synchronized void closeNow() {
		if (tts != null) {
			tts.release();
			tts = null;
			ttsName = "";
		}
	}

	/**
	 * Reads the text aloud: "" when it was read, "notready" while the voice is missing (it is asked for or
	 * downloaded then), anything else on failure. Runs on the speaker's background thread.
	 */
	static String say(String text, String language, boolean slow) throws Exception {
		Voice v = VOICE.get(language);
		if (v == null || !systemOk()) {
			return "error";
		}
		if (!ready(language)) {
			prepare(language);
			return "notready";
		}
		Path cache = models().resolve("voice-cache").resolve(v.name());
		Files.createDirectories(cache);
		float pitch = pitch(language);
		boolean elder = Config.get().voiceType.equals("elder");
		float length = (slow ? 1.6f : 1.05f) * pitch * (elder ? 1.12f : 1f);
		int sid = v.supertonic() && pitchMale(language) ? ST_MAN : v.supertonic() ? ST_WOMAN : 0;
		Path wav = cache.resolve(sha256(v.name() + "|" + v.speak() + "|" + sid + "|" + length + "|" + text).substring(0, 32) + ".wav");
		if (!Files.exists(wav)) {
			if (!loadNative()) {
				return "error";
			}
			var audio = generate(v, spoken(text.replace('\n', ' '), language), 1f / length, sid);
			if (audio == null || audio.getSamples().length < 100) {
				SayIt.LOGGER.warn("The built-in voice made no sound for: {}", text);
				return "error";
			}
			Path part = Files.createTempFile(cache, "say", ".wav");
			Files.write(part, WavPlayer.wav(pcm(audio.getSamples()), audio.getSampleRate()));
			Files.move(part, wav, StandardCopyOption.REPLACE_EXISTING);
		}
		WavPlayer.play(wav, pitch);
		return "";
	}

	private static synchronized com.k2fsa.sherpa.onnx.GeneratedAudio generate(Voice v, String text, float speed, int sid) {
		var t = open(v);
		if (t == null) {
			return null;
		}
		if (!v.supertonic()) {
			return t.generate(text, 0, speed);
		}
		var g = new com.k2fsa.sherpa.onnx.GenerationConfig();
		g.setSid(sid);
		g.setSpeed(speed);
		g.setNumSteps(5);
		g.setExtra(new java.util.HashMap<>(Map.of("lang", v.speak())));
		return t.generateWithConfigAndCallback(text, g, (java.util.function.Consumer<float[]>) samples -> {
		});
	}

	/** Is the Supertonic man's voice used for this voice type? */
	private static boolean pitchMale(String language) {
		String type = Config.get().voiceType;
		return type.equals("man") || type.equals("elder");
	}

	/**
	 * The text as the borrowed language reads it best: Esperanto's letters as Croatian ones, Filipino's short
	 * words spelled out, Uzbek's apostrophe letters plain.
	 */
	static String spoken(String text, String language) {
		return switch (language) {
			case "eo" -> text.replace("ŝ", "š").replace("Ŝ", "Š").replace("ĉ", "č").replace("Ĉ", "Č")
					.replace("ĝ", "dž").replace("Ĝ", "Dž").replace("ĵ", "ž").replace("Ĵ", "Ž")
					.replace("ĥ", "h").replace("Ĥ", "H").replace("ŭ", "u").replace("Ŭ", "U");
			case "fil" -> text.replaceAll("(?i)\\bng\\b", "nang").replaceAll("(?i)\\bmga\\b", "manga");
			case "uz" -> text.replaceAll("([oOgG])['ʻ‘’`]", "$1").replace("ʼ", "")
					.replace("SH", "Ş").replace("Sh", "Ş").replace("sh", "ş").replace("CH", "Ç").replace("Ch", "Ç").replace("ch", "ç")
					.replace("x", "h").replace("X", "H").replace("q", "k").replace("Q", "K").replace("j", "c").replace("J", "C");
			default -> text;
		};
	}

	/** Float samples (-1…1) as 16-bit little-endian PCM. */
	private static byte[] pcm(float[] samples) {
		byte[] out = new byte[samples.length * 2];
		for (int i = 0; i < samples.length; i++) {
			int s = Math.round(Math.max(-1f, Math.min(1f, samples[i])) * 32767f);
			out[2 * i] = (byte) s;
			out[2 * i + 1] = (byte) (s >> 8);
		}
		return out;
	}

	// ---- getting the voice ----

	/** Something is being downloaded or unpacked (one thing at a time). */
	private static volatile boolean busy;
	/** A failed download is tried again only after this time. */
	private static volatile long retryAt;
	/** Failed downloads this game; after two (or a wrong file) the voice is not downloaded again until restart. */
	private static volatile int failures;
	private static volatile boolean gaveUp;

	/**
	 * Makes sure the language's voice comes: unpacks an archive the player put in the folder, downloads it when the
	 * player agreed, or asks (once per world) whether it may be downloaded. Any thread.
	 */
	static void prepare(String language) {
		// its own lock (not the class's): the game thread must not wait while a word is being made
		synchronized (PREPARE) {
			Voice v = VOICE.get(language);
			if (v == null || !systemOk() || busy || gaveUp || System.currentTimeMillis() < retryAt || ready(language)) {
				return;
			}
			Path archive = folder().resolve(archiveName(v));
			// players who set up the old Piper program already agreed to a (small) Piper voice download; the larger
			// Supertonic model is always asked for
			if (Files.exists(archive) || Config.get().voiceConsent || (Config.get().piperConsent && !v.supertonic())) {
				start(language, v);
			} else {
				DownloadAsk.need(request(language, v));
			}
		}
	}

	private static final Object PREPARE = new Object();

	/** The question for this language's voice (the answer "Download" also switches the reading voice to this one). */
	private static DownloadAsk.Request request(String language, Voice v) {
		return new DownloadAsk.Request(language, RELEASE + archiveName(v), size(language), folder(), archiveName(v), "voice");
	}

	/**
	 * The computer has no voice for this language: the built-in one is offered (once per world). Returns true when
	 * it was offered or is already on its way, so no "add a voice in Settings" note is needed.
	 */
	static boolean offer(String language) {
		Voice v = VOICE.get(language);
		if (v == null || !systemOk()) {
			return false;
		}
		if (!ready(language) && !busy && !gaveUp) {
			if (Config.get().voiceConsent) {
				prepare(language); // already agreed: no need to ask again
			} else {
				DownloadAsk.need(request(language, v));
			}
		}
		return true;
	}

	/** The player agreed: the voice is downloaded and the teacher reads with it from now on. */
	static void agreed(String language) {
		Config c = Config.get();
		c.voiceConsent = true;
		c.ttsEngine = "piper";
		Config.save(c);
		retryAt = 0;
		failures = 0;
		gaveUp = false;
		prepare(language);
	}

	/** Called with the PREPARE lock held (from {@link #prepare}), so only one download starts. */
	private static void start(String language, Voice v) {
		busy = true;
		Thread t = new Thread(() -> {
			try {
				Path archive = folder().resolve(archiveName(v));
				Files.createDirectories(folder());
				boolean own = Files.exists(archive);
				if (!own) {
					Minecraft.getInstance().execute(() -> SayItClient.message(Component.translatable("sayitenglish.tts.voice_downloading",
							Component.translatable("sayitenglish.lang." + language), size(language)), false));
					fetch(RELEASE + archiveName(v), archive);
				}
				if (Files.size(archive) != v.size()) {
					Files.deleteIfExists(archive);
					gaveUp = true; // the file on the server changed: downloading it again would give the same
					throw new IOException("the voice archive " + archive.getFileName() + " is not the expected file");
				}
				unpack(archive, voiceDir(v));
				Files.deleteIfExists(archive);
				SayIt.LOGGER.info("Built-in voice ready for {}", language);
				Minecraft.getInstance().execute(() -> SayItClient.message(Component.translatable("sayitenglish.tts.voice_ready",
						Component.translatable("sayitenglish.lang." + language)), false));
			} catch (Throwable e) {
				retryAt = System.currentTimeMillis() + 120_000;
				if (++failures >= 2) {
					gaveUp = true;
				}
				SayIt.LOGGER.warn("Could not get the built-in voice (the computer's voice reads meanwhile): {}", e.toString());
			} finally {
				busy = false;
			}
		}, "sayitenglish-voice-download");
		t.setDaemon(true);
		t.start();
	}

	/** Unpacks the .tar.bz2 into the voice's folder (its top folder dropped), into a new folder first. */
	private static void unpack(Path archive, Path into) throws IOException {
		Path tmp = into.resolveSibling(into.getFileName() + ".unpack");
		deleteTree(tmp);
		Files.createDirectories(tmp);
		Path root = tmp.toAbsolutePath().normalize();
		try (TarArchiveInputStream in = new TarArchiveInputStream(new BZip2CompressorInputStream(
				new java.io.BufferedInputStream(Files.newInputStream(archive), 1 << 16)))) {
			TarArchiveEntry e;
			while ((e = (TarArchiveEntry) in.getNextEntry()) != null) { // commons-compress 1.21 (MC 1.20.1) returns ArchiveEntry
				String name = e.getName();
				int slash = name.indexOf('/');
				if (slash < 0 || slash == name.length() - 1) {
					continue; // the top folder itself
				}
				Path out = root.resolve(name.substring(slash + 1)).normalize();
				if (!out.startsWith(root)) {
					throw new IOException("bad entry " + name);
				}
				if (e.isDirectory()) {
					Files.createDirectories(out);
				} else if (e.isFile()) {
					Files.createDirectories(out.getParent());
					Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
				}
			}
		}
		if (model(tmp) == null) {
			deleteTree(tmp);
			throw new IOException("no voice model in " + archive.getFileName());
		}
		deleteTree(into);
		Files.move(tmp, into);
	}

	private static void deleteTree(Path p) throws IOException {
		if (!Files.exists(p)) {
			return;
		}
		try (Stream<Path> s = Files.walk(p)) {
			for (Path q : s.sorted(java.util.Comparator.reverseOrder()).toList()) {
				Files.deleteIfExists(q);
			}
		}
	}

	/** Downloads to a .part file and only then puts it in place. */
	private static void fetch(String url, Path file) throws Exception {
		HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
				.connectTimeout(Duration.ofSeconds(20)).build();
		HttpRequest req = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", "SayIt-mod")
				.timeout(Duration.ofSeconds(60)).GET().build();
		HttpResponse<InputStream> res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
		if (res.statusCode() != 200) {
			res.body().close();
			throw new IOException("HTTP " + res.statusCode() + " for " + url);
		}
		Path part = Path.of(file + ".part");
		// a download that stops sending (the connection stays open) is cut after 60 s without data, so it never
		// blocks the voice for the rest of the game
		java.util.concurrent.atomic.AtomicLong last = new java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis());
		InputStream body = res.body();
		Thread watch = new Thread(() -> {
			try {
				while (!Thread.currentThread().isInterrupted()) {
					Thread.sleep(5_000);
					if (System.currentTimeMillis() - last.get() > 60_000) {
						body.close();
						return;
					}
				}
			} catch (Exception ignored) {
			}
		}, "sayitenglish-voice-download-watch");
		watch.setDaemon(true);
		watch.start();
		try (InputStream in = body; java.io.OutputStream out = Files.newOutputStream(part)) {
			byte[] buf = new byte[1 << 16];
			int n;
			while ((n = in.read(buf)) > 0) {
				out.write(buf, 0, n);
				last.set(System.currentTimeMillis());
			}
		} finally {
			watch.interrupt();
		}
		Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
	}

	static String sha256(String s) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
		} catch (java.security.NoSuchAlgorithmException e) {
			return Integer.toHexString(s.hashCode());
		}
	}
}
