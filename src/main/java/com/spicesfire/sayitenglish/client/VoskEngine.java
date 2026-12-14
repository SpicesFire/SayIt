package com.spicesfire.sayitenglish.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.spicesfire.sayitenglish.Config;
import com.spicesfire.sayitenglish.Languages;
import com.spicesfire.sayitenglish.SayIt;
import com.spicesfire.sayitenglish.platform.Platform;
import com.sun.jna.Pointer;

/**
 * Offline recognition with Vosk. The small model of the learned language (30-50 MB) is downloaded once into
 * {@code config/sayitenglish/models/} the first time it is needed; after that no internet is used.
 */
public final class VoskEngine implements SpeechEngine {
	public static final VoskEngine INSTANCE = new VoskEngine();

	private enum Phase { IDLE, DOWNLOADING, LOADING, READY, FAILED }

	private volatile Phase phase = Phase.IDLE;
	private volatile int percent;
	private volatile Pointer model;
	private VoskRaw free;
	private VoskRaw restricted;
	private Consumer<Guess> sink;
	/** Stand-in character → the one it replaced in this grammar (Chinese only), so a pick reads as the real word. */
	private final Map<String, String> swapped = new HashMap<>();
	/** 1.3.10, Japanese: a grammar phrase as the model was given it ("セン リョク ガン") → the name it stands for. */
	private final Map<String, String> spelled = new HashMap<>();
	/** The language the player is learning right now (the model may still be another one while it loads). */
	private volatile String wanted = "";
	/** Why the last setup failed: the message shown while {@link Phase#FAILED}. */
	private volatile String failKey = "sayitenglish.hud.vosk_failed";
	/** A failed download is tried again after this time (a firewall may have been opened meanwhile). */
	private volatile long retryAt = Long.MAX_VALUE;
	private static final long RETRY_MS = 30_000;
	/** 1.3.4: waiting for the player to agree to the download (or to put the file in the folder). */
	private volatile boolean waiting;

	private VoskEngine() {
	}

	@Override
	public boolean ready() {
		return phase == Phase.READY && wanted.equals(modelLanguage);
	}

	@Override
	public String statusKey() {
		if (Languages.of(wanted).voskModel().isEmpty()) {
			return "sayitenglish.hud.no_offline_model";
		}
		return switch (phase) {
			case DOWNLOADING -> "sayitenglish.hud.downloading";
			case LOADING, IDLE -> "sayitenglish.hud.loading_model";
			case FAILED -> failKey;
			case READY -> "sayitenglish.hud.listening";
		};
	}

	@Override
	public String statusArg() {
		return phase == Phase.DOWNLOADING ? percent + "%" : "";
	}

	/** Language code of the model loaded (or being loaded); only one model is kept in memory. */
	private volatile String modelLanguage;

	@Override
	public void prepare(String language) {
		// Called every tick from the render thread. It must never wait for the lock: the microphone thread holds
		// it while decoding audio, and waiting here froze the game at every challenge. Only volatile reads here.
		wanted = language;
		if (Languages.of(language).voskModel().isEmpty()) {
			return; // no model to download; ready() stays false and the panel suggests Groq or typing
		}
		if (language.equals(modelLanguage)) {
			if (phase != Phase.FAILED || System.currentTimeMillis() < retryAt) {
				return; // loaded, loading, or failed for this language (a failure is not retried every tick)
			}
			retryAt = Long.MAX_VALUE;
			if (!waiting) {
				SayIt.LOGGER.info("Trying the speech model download again");
			}
		}
		if (phase == Phase.DOWNLOADING || phase == Phase.LOADING) {
			return; // one at a time; called every tick, so the switch happens as soon as this one finishes
		}
		modelLanguage = language;
		phase = Phase.LOADING;
		Thread t = new Thread(() -> load(language), "sayitenglish-vosk-setup");
		t.setDaemon(true);
		t.start();
	}

	private void load(String language) {
		try {
			VoskRaw.ensureLoaded(); // no point downloading 40 MB for a system Vosk cannot run on
			Path normal = Platform.I.configDir().resolve(SayIt.MOD_ID).resolve("models");
			Path dir = modelsDir(normal);
			Files.createDirectories(dir);
			String name = Languages.of(language).voskModel();
			Path modelDir = dir.resolve(name);
			if (!dir.equals(normal) && !Files.exists(modelDir) && Files.exists(normal.resolve(name).resolve(".sayitenglish-ok"))) {
				// downloaded by an older version into a folder Vosk cannot open: moved instead of downloaded again
				try {
					Files.move(normal.resolve(name), modelDir);
				} catch (IOException e) {
					SayIt.LOGGER.warn("Could not move the speech model, downloading it again: {}", e.toString());
				}
			}
			Path done = modelDir.resolve(".sayitenglish-ok");
			// 1.0.0 unpacked the English model without the marker: an existing "am" folder counts too
			if (!Files.exists(done) && !Files.isDirectory(modelDir.resolve("am"))) {
				String url = Config.get().voskModelBase + name + ".zip";
				Path manual = dir.resolve(name + ".zip");
				if (!Files.exists(manual) && Files.exists(normal.resolve(name + ".zip"))) {
					manual = normal.resolve(name + ".zip");
				}
				try {
					if (Files.exists(manual)) {
						// downloaded by the player and put in the folder ("I'll do it myself")
						SayIt.LOGGER.info("Unpacking the speech model the player put in the folder: {}", manual);
						unzipModel(manual, dir, name);
						Files.deleteIfExists(manual);
					} else if (!DownloadAsk.allowed()) {
						waiting = true;
						failKey = "sayitenglish.hud.model_ask";
						retryAt = System.currentTimeMillis() + 3000;
						phase = Phase.FAILED;
						DownloadAsk.need(new DownloadAsk.Request(language, url, "40-90 MB", dir, name + ".zip"));
						return;
					} else {
						download(url, dir);
					}
					waiting = false;
				} catch (IOException | InterruptedException e) {
					// offline, or a firewall (Little Snitch …) said no: say so, and try again in a while
					failKey = "sayitenglish.hud.download_failed";
					retryAt = System.currentTimeMillis() + RETRY_MS;
					phase = Phase.FAILED;
					SayIt.LOGGER.error("Could not download the speech model (retrying in 30 s): {}", e.toString());
					return;
				}
				Files.writeString(done, "ok");
			}
			phase = Phase.LOADING;
			Pointer fresh = VoskRaw.loadModel(modelDir.toString());
			synchronized (this) {
				end();
				if (model != null) {
					VoskRaw.freeModel(model);
				}
				model = fresh;
			}
			phase = Phase.READY;
			SayIt.LOGGER.info("Vosk model ready: {}", modelDir);
		} catch (Throwable e) { // UnsatisfiedLinkError on an unsupported system lands here too
			failKey = e instanceof LinkageError ? "sayitenglish.hud.vosk_unsupported" : "sayitenglish.hud.vosk_failed";
			phase = Phase.FAILED;
			SayIt.LOGGER.error("Vosk could not start (typing still works): {}", e.toString());
		}
	}

	/**
	 * Vosk on Windows cannot open a folder whose path has letters outside plain English (a profile called "Språk",
	 * a user called "Çağrı"): the model then goes into the first such folder that can be written to.
	 */
	static Path modelsDir(Path normal) {
		Path abs = normal.toAbsolutePath();
		if (plain(abs.toString()) || !System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows")) {
			return normal;
		}
		java.util.List<Path> candidates = new java.util.ArrayList<>();
		for (String env : new String[] {"PUBLIC", "ProgramData"}) {
			String v = System.getenv(env);
			if (v != null && !v.isBlank()) {
				candidates.add(Path.of(v, "SayIt", "models"));
			}
		}
		candidates.add(Path.of(System.getProperty("java.io.tmpdir"), "SayIt", "models"));
		if (abs.getRoot() != null) {
			candidates.add(abs.getRoot().resolve("SayIt").resolve("models"));
		}
		for (Path c : candidates) {
			if (!plain(c.toAbsolutePath().toString())) {
				continue;
			}
			try {
				Files.createDirectories(c);
				Path probe = Files.createTempFile(c, "probe", ".tmp");
				Files.delete(probe);
				SayIt.LOGGER.info("The speech model folder {} has letters Vosk cannot open, using {}", abs, c);
				return c;
			} catch (IOException | RuntimeException e) {
				// not writable: try the next one
			}
		}
		SayIt.LOGGER.warn("No folder without special letters found for the speech model, trying {}", abs);
		return normal;
	}

	private static Path modelsDir;

	/** Is this language's Vosk model already on this computer (no download needed)? Used by Randomize. */
	static boolean downloaded(String language) {
		String name = Languages.of(language).voskModel();
		if (name.isEmpty()) {
			return false;
		}
		Path normal = Platform.I.configDir().resolve(SayIt.MOD_ID).resolve("models");
		if (modelsDir == null) {
			modelsDir = modelsDir(normal);
		}
		Path d = modelsDir.resolve(name);
		return Files.exists(d.resolve(".sayitenglish-ok")) || Files.isDirectory(d.resolve("am"))
				|| Files.exists(normal.resolve(name).resolve(".sayitenglish-ok"));
	}

	private static boolean plain(String path) {
		for (int i = 0; i < path.length(); i++) {
			if (path.charAt(i) > 126) {
				return false;
			}
		}
		return true;
	}

	private void download(String url, Path dir) throws IOException, InterruptedException {
		phase = Phase.DOWNLOADING;
		percent = 0;
		SayIt.LOGGER.info("Downloading the speech model from {}", url);
		HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
				.connectTimeout(Duration.ofSeconds(20)).build();
		HttpResponse<InputStream> res = http.send(HttpRequest.newBuilder(URI.create(url)).GET().build(),
				HttpResponse.BodyHandlers.ofInputStream());
		if (res.statusCode() != 200) {
			throw new IOException("HTTP " + res.statusCode());
		}
		long total = res.headers().firstValueAsLong("Content-Length").orElse(-1);
		Path zip = dir.resolve("download.zip.part");
		try (InputStream in = res.body(); OutputStream out = Files.newOutputStream(zip)) {
			byte[] buf = new byte[65536];
			long done = 0;
			int n;
			while ((n = in.read(buf)) > 0) {
				out.write(buf, 0, n);
				done += n;
				if (total > 0) {
					percent = (int) (done * 100 / total);
				}
			}
		}
		unzipModel(zip, dir, Path.of(url.substring(url.lastIndexOf('/') + 1)).getFileName().toString().replaceAll("\\.zip$", ""));
		Files.deleteIfExists(zip);
	}

	/** Unpacks a model zip; entries must stay inside the models folder. */
	/**
	 * 1.3.5: unpacks a model zip so that the model ends up in dir/name, whatever the zip's own folder is called
	 * (or when its files sit at the top with no folder at all).
	 */
	static void unzipModel(Path zip, Path dir, String name) throws IOException {
		java.util.Set<String> tops = new java.util.HashSet<>();
		boolean loose = false;
		try (ZipInputStream z = new ZipInputStream(Files.newInputStream(zip))) {
			ZipEntry e;
			while ((e = z.getNextEntry()) != null) {
				String n = e.getName().replace('\\', '/');
				int slash = n.indexOf('/');
				if (slash > 0) {
					tops.add(n.substring(0, slash));
				} else if (!e.isDirectory()) {
					loose = true;
				}
			}
		}
		Path target = dir.resolve(name);
		if (loose || tops.isEmpty()) {
			Files.createDirectories(target);
			unzip(zip, target);
			return;
		}
		unzip(zip, dir);
		if (!Files.isDirectory(target) && tops.size() == 1) {
			Files.move(dir.resolve(tops.iterator().next()), target);
		}
	}

	private static void unzip(Path zip, Path dir) throws IOException {
		try (ZipInputStream z = new ZipInputStream(Files.newInputStream(zip))) {
			ZipEntry e;
			while ((e = z.getNextEntry()) != null) {
				Path target = dir.resolve(e.getName()).normalize();
				if (!target.startsWith(dir)) {
					continue;
				}
				if (e.isDirectory()) {
					Files.createDirectories(target);
				} else {
					Files.createDirectories(target.getParent());
					Files.copy(z, target, StandardCopyOption.REPLACE_EXISTING);
				}
			}
		}
		try (Stream<Path> s = Files.list(dir)) {
			SayIt.LOGGER.info("Speech model unpacked: {}", s.map(p -> p.getFileName().toString()).toList());
		}
	}

	/**
	 * Two recognizers hear the same audio. The free one writes down whatever it hears (scored by letters). The
	 * restricted one may only choose between the target, some wrong answers and "[unk]" (unknown) — small models
	 * often mishear a free word but pick the right phrase from a short list, and its confidence tells how sure it is.
	 * Garbage still lands on "[unk]" or a wrong answer, so it cannot be fooled into the target.
	 */
	@Override
	public synchronized void begin(Request request) {
		end();
		if (model == null || !request.language().equals(modelLanguage)) {
			return;
		}
		try {
			free = new VoskRaw(model, null);
			JsonArray grammar = new JsonArray();
			Locale locale = Locale.forLanguageTag(request.language());
			String target = sayable(phrase(request.target(), locale));
			if (!target.isEmpty()) {
				grammar.add(target);
			}
			for (String alt : request.alternatives()) {
				String p = sayable(phrase(alt, locale));
				if (!p.isEmpty() && !p.equals(target)) {
					grammar.add(p);
				}
			}
			grammar.add("[unk]");
			restricted = new VoskRaw(model, grammar.toString());
			restricted.setWords(true);
			sink = request.sink();
		} catch (RuntimeException e) {
			SayIt.LOGGER.warn("Vosk recognizer failed: {}", e.toString());
			end();
		}
	}

	@Override
	public synchronized void feed(byte[] pcm, int length) {
		if (free == null || sink == null) {
			return;
		}
		boolean full = free.accept(pcm, length);
		String text = field(full ? free.result() : free.partialResult(), full ? "text" : "partial");
		if (!text.isEmpty()) {
			// -2 = still being said (a partial result), -1 = a finished utterance
			sink.accept(new Guess(text, full ? -1 : -2));
		}
		if (restricted != null && restricted.accept(pcm, length)) {
			Guess g = withConfidence(restricted.result(), swapped, "ja".equals(modelLanguage) ? spelled : null);
			if (g != null) {
				sink.accept(g);
			}
		}
	}

	@Override
	public synchronized void end() {
		if (restricted != null) {
			restricted.close();
			restricted = null;
		}
		if (free != null) {
			free.close();
			free = null;
		}
		sink = null;
		swapped.clear();
		spelled.clear();
	}

	/** The restricted recognizer's pick with its mean word confidence; null for nothing / "[unk]". */
	private static Guess withConfidence(String json, Map<String, String> swapped, Map<String, String> spelled) {
		try {
			JsonObject o = JsonParser.parseString(json).getAsJsonObject();
			String text = o.has("text") ? o.get("text").getAsString().trim() : "";
			if (text.isEmpty() || text.contains("[unk]") || !o.has("result")) {
				return null;
			}
			double sum = 0;
			int n = 0;
			for (JsonElement w : o.getAsJsonArray("result")) {
				sum += w.getAsJsonObject().get("conf").getAsDouble();
				n++;
			}
			if (!swapped.isEmpty()) {
				StringBuilder b = new StringBuilder();
				for (String w : text.split(" ")) {
					b.append(b.length() > 0 ? " " : "").append(swapped.getOrDefault(w, w));
				}
				text = b.toString();
			}
			if (spelled != null) {
				// Japanese: only a whole name counts. The recognizer may also pick some pieces of one ("石 の"), and
				// those must not pass as "the target with words the model does not know missing"
				text = spelled.get(text);
				if (text == null) {
					return null;
				}
			}
			return n == 0 ? null : new Guess(text, sum / n);
		} catch (RuntimeException e) {
			return null;
		}
	}

	/**
	 * The form Vosk grammars use: lower case (in the language's own rules — Turkish "I" is "ı"), accents kept
	 * (the model's word list has them), punctuation turned into spaces except the apostrophe ("d'or").
	 */
	private static String phrase(String s, Locale locale) {
		String p = s.toLowerCase(locale).replaceAll("[^\\p{L}\\p{N}']+", " ");
		// Chinese: the model's word list has single characters, not every compound ("木镐"), so each Han
		// character becomes a grammar word
		// (the Japanese model's list has whole words, so Japanese stays as it is)
		if ("zh".equals(locale.getLanguage())) {
			p = p.replaceAll("(\\p{IsHan})", " $1 ");
		}
		return p.replaceAll("\\s+", " ").trim();
	}

	/**
	 * Chinese characters the small model does not know (镐 of 木镐, 橡 of 橡木) are swapped for one it knows that
	 * sounds the same (搞, 象): otherwise Vosk drops them and the word can never be heard whole. When no character
	 * shares the tone too (哞, 傀), one with the same syllable in another tone stands in. A pick is turned back
	 * into the real characters ({@link #swapped}); the target is swapped first, so its characters win.
	 */
	private String sayable(String p) {
		if ("ja".equals(modelLanguage) && model != null) {
			String s = spell(p);
			if (!s.isEmpty()) {
				spelled.putIfAbsent(s, p);
			}
			return s;
		}
		if (!com.spicesfire.sayitenglish.Languages.chinese(modelLanguage) || model == null) {
			return p;
		}
		StringBuilder b = new StringBuilder();
		for (String w : p.split(" ")) {
			String use = w;
			if (w.codePoints().count() == 1 && Character.UnicodeScript.of(w.codePointAt(0)) == Character.UnicodeScript.HAN
					&& !VoskRaw.known(model, w)) {
				use = standIn(Romanizer.homophones(w));
				if (use == null) {
					use = standIn(Romanizer.soundalikes(w));
				}
				if (use == null) {
					use = w;
				} else {
					swapped.putIfAbsent(use, w);
				}
			}
			b.append(b.length() > 0 ? " " : "").append(use);
		}
		return b.toString();
	}

	/**
	 * 1.3.10: Japanese has no spaces, so a whole name ("石の階段") was one word the model does not know, and the
	 * restricted recognizer heard nothing. Names are cut into dictionary pieces, and a piece the model does not know
	 * is written with kana words that sound the same (閃緑岩 → "セン リョク ガン"). "" when that is not possible.
	 */
	private String spell(String p) {
		List<String> out = new ArrayList<>();
		for (Japanese.Piece piece : Japanese.pieces(p)) {
			if (VoskRaw.known(model, piece.surface())) {
				out.add(piece.surface());
				continue;
			}
			List<String> kana = kanaWords(piece.kana());
			if (kana == null) {
				return "";
			}
			out.addAll(kana);
		}
		return String.join(" ", out);
	}

	/** The reading cut into as few kana words the model knows as possible (one-letter ones last); null if it cannot be. */
	private List<String> kanaWords(String kana) {
		int n = kana.length();
		int[] cost = new int[n + 1];
		int[] from = new int[n + 1];
		String[] word = new String[n + 1];
		java.util.Arrays.fill(cost, Integer.MAX_VALUE);
		cost[0] = 0;
		for (int i = 0; i < n; i++) {
			if (cost[i] == Integer.MAX_VALUE) {
				continue;
			}
			for (int j = i + 1; j <= n; j++) {
				int c = cost[i] + (j - i == 1 ? 3 : 1);
				if (c >= cost[j]) {
					continue;
				}
				String k = kana.substring(i, j);
				String w = VoskRaw.known(model, k) ? k : Japanese.toHiragana(k);
				if (w.equals(k) || VoskRaw.known(model, w)) {
					cost[j] = c;
					from[j] = i;
					word[j] = w;
				}
			}
		}
		if (cost[n] == Integer.MAX_VALUE) {
			return null;
		}
		List<String> out = new ArrayList<>();
		for (int j = n; j > 0; j = from[j]) {
			out.add(0, word[j]);
		}
		return out;
	}

	private String standIn(Iterable<String> candidates) {
		for (String h : candidates) {
			if (VoskRaw.known(model, h)) {
				return h;
			}
		}
		return null;
	}

	private static String field(String json, String name) {
		try {
			JsonObject o = JsonParser.parseString(json).getAsJsonObject();
			return o.has(name) ? o.get(name).getAsString().trim() : "";
		} catch (RuntimeException e) {
			return "";
		}
	}
}
