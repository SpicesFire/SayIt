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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import com.spicesfire.sayitenglish.Languages;
import com.spicesfire.sayitenglish.SayIt;
import com.spicesfire.sayitenglish.platform.Platform;

import io.github.givimad.whisperjni.WhisperContext;
import io.github.givimad.whisperjni.WhisperFullParams;
import io.github.givimad.whisperjni.WhisperJNI;
import io.github.givimad.whisperjni.WhisperSamplingStrategy;

/**
 * Offline recognition with whisper.cpp for languages Vosk has no model for (Hungarian: multilingual Whisper small; Norwegian: NB-Whisper from the
 * National Library of Norway). The ggml model is downloaded once into {@code config/sayitenglish/models/}.
 * Like the Groq engine, the microphone stream is cut into utterances with a loudness gate; each utterance is
 * transcribed on a worker thread, so the game never waits for it.
 */
public final class LocalWhisperEngine implements SpeechEngine {
	public static final LocalWhisperEngine INSTANCE = new LocalWhisperEngine();

	private enum Phase { IDLE, DOWNLOADING, LOADING, READY, FAILED }

	private volatile Phase phase = Phase.IDLE;
	private volatile int percent;
	private volatile String modelLanguage;
	private volatile String wanted = "";
	/** 1.3.4: waiting for the player to agree to the download (or to put the file in the folder). */
	private volatile boolean waiting;
	private volatile long retryAt;
	/** Guards {@link #whisper} and {@link #context}: decoding takes ~1 s, so it must not share the engine lock. */
	private final Object decodeLock = new Object();
	private WhisperJNI whisper;
	private WhisperContext context;
	/** One transcription at a time; utterances queue up behind it. */
	private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "sayitenglish-whisper");
		t.setDaemon(true);
		return t;
	});

	private Consumer<Guess> sink;
	private String language = "no";
	private String target = "";
	private volatile java.util.List<String> hint = java.util.List.of();
	private UtteranceGate gate;
	/** True while the decoder has nothing to do (running snapshots only go in then). */
	private final java.util.concurrent.atomic.AtomicBoolean idle = new java.util.concurrent.atomic.AtomicBoolean(true);

	private LocalWhisperEngine() {
	}

	@Override
	public boolean ready() {
		return phase == Phase.READY && wanted.equals(modelLanguage);
	}

	@Override
	public String statusKey() {
		return switch (phase) {
			case DOWNLOADING -> "sayitenglish.hud.downloading";
			case LOADING, IDLE -> "sayitenglish.hud.loading_model";
			case FAILED -> waiting ? "sayitenglish.hud.model_ask" : "sayitenglish.hud.vosk_failed";
			case READY -> "sayitenglish.hud.listening";
		};
	}

	@Override
	public String statusArg() {
		return phase == Phase.DOWNLOADING ? percent + "%" : "";
	}

	@Override
	public void prepare(String lang) {
		// called every tick from the render thread: volatile reads only, never the lock (see VoskEngine.prepare)
		wanted = lang;
		String url = Languages.of(lang).whisperModel();
		boolean retry = waiting && phase == Phase.FAILED && System.currentTimeMillis() >= retryAt;
		if (url.isEmpty() || (lang.equals(modelLanguage) && !retry)) {
			return; // nothing to load, or loaded / loading / failed for this language (not retried every tick)
		}
		if (phase == Phase.DOWNLOADING || phase == Phase.LOADING) {
			return;
		}
		modelLanguage = lang;
		phase = Phase.LOADING;
		Thread t = new Thread(() -> load(lang, url), "sayitenglish-whisper-setup");
		t.setDaemon(true);
		t.start();
	}

	/** Is this language's Whisper model (or the same file, shared by another language) already here? Used by Randomize. */
	static boolean downloaded(String lang) {
		String url = Languages.of(lang).whisperModel();
		if (url.isEmpty()) {
			return false;
		}
		String name = url.substring(url.lastIndexOf('/') + 1);
		Path dir = Platform.I.configDir().resolve(SayIt.MOD_ID).resolve("models");
		if (!Files.isDirectory(dir)) {
			return false;
		}
		try (var files = Files.list(dir)) {
			return files.anyMatch(f -> f.getFileName().toString().startsWith("whisper-")
					&& f.getFileName().toString().endsWith("-" + name) && sameSource(f, url));
		} catch (IOException e) {
			return false;
		}
	}

	private void load(String lang, String url) {
		try {
			Path dir = Platform.I.configDir().resolve(SayIt.MOD_ID).resolve("models");
			Files.createDirectories(dir);
			String name = url.substring(url.lastIndexOf('/') + 1);
			Path file = dir.resolve("whisper-" + lang + "-" + name);
			if (!Files.exists(file)) {
				// the same model may already be here for another language (Hungarian, Swedish and Finnish share one)
				try (var others = Files.list(dir)) {
					Path same = others.filter(f -> f.getFileName().toString().startsWith("whisper-")
							&& f.getFileName().toString().endsWith("-" + name) && sameSource(f, url)).findFirst().orElse(null);
					if (same != null) {
						file = same;
					}
				}
			}
			if (!Files.exists(file)) {
				Path manual = dir.resolve(name);
				if (Files.exists(manual)) {
					// downloaded by the player and put in the folder ("I'll do it myself")
					Files.move(manual, file, StandardCopyOption.REPLACE_EXISTING);
				} else if (!DownloadAsk.allowed()) {
					waiting = true;
					retryAt = System.currentTimeMillis() + 3000;
					phase = Phase.FAILED;
					DownloadAsk.need(new DownloadAsk.Request(lang, url, url.contains("small") ? "190 MB" : "55 MB", dir, name));
					return;
				} else {
					download(url, file);
				}
				Files.writeString(file.resolveSibling(file.getFileName() + ".url"), url);
			}
			waiting = false;
			phase = Phase.LOADING;
			WhisperJNI.loadLibrary();
			WhisperJNI w = new WhisperJNI();
			WhisperContext ctx = w.init(file);
			synchronized (decodeLock) {
				if (context != null) {
					whisper.free(context);
				}
				whisper = w;
				context = ctx;
			}
			phase = Phase.READY;
			SayIt.LOGGER.info("Local Whisper model ready: {}", file);
		} catch (Throwable e) { // UnsatisfiedLinkError on an unsupported system lands here too
			phase = Phase.FAILED;
			SayIt.LOGGER.error("Local Whisper could not start (Groq and typing still work): {}", e.toString());
		}
	}

	/**
	 * Was this model file downloaded from the url? Files from before 1.1.5 have no note: then only the Whisper small
	 * of Hungarian counts (Norwegian's NB-Whisper has a generic file name and must not be mixed up with it).
	 */
	static boolean sameSource(Path model, String url) {
		Path note = model.resolveSibling(model.getFileName() + ".url");
		try {
			if (Files.exists(note)) {
				return Files.readString(note).trim().equals(url);
			}
		} catch (IOException e) {
			return false;
		}
		return model.getFileName().toString().equals("whisper-hu-ggml-small-q5_1.bin") && url.endsWith("/ggml-small-q5_1.bin");
	}

	private void download(String url, Path file) throws IOException, InterruptedException {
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
		Path part = file.resolveSibling(file.getFileName() + ".part");
		try (InputStream in = res.body(); OutputStream out = Files.newOutputStream(part)) {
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
		if (!ModelFiles.whisper(part)) {
			Files.deleteIfExists(part);
			throw new IOException("the download is not a Whisper model");
		}
		Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
	}

	@Override
	public synchronized void begin(Request request) {
		sink = request.sink();
		language = request.language();
		target = request.target();
		// a short vocabulary hint (the word to say hidden among wrong ones) helps Whisper spell short words
		java.util.List<String> words = new java.util.ArrayList<>(request.alternatives().subList(0,
				Math.min(12, request.alternatives().size())));
		words.add(request.target());
		java.util.Collections.shuffle(words);
		hint = words;
		Consumer<Guess> to = sink;
		// Whisper's own code for Filipino is Tagalog's
		// Whisper's own codes: Filipino is Tagalog; Cantonese is heard as Chinese by the small model
		String lang = language.equals("fil") ? "tl" : language.equals("yue") ? "zh" : language;
		gate = new UtteranceGate((pcm, last) -> transcribe(pcm, last, to, lang));
	}

	@Override
	public synchronized void feed(byte[] pcm, int length) {
		if (sink != null && gate != null) {
			gate.feed(pcm, length);
		}
	}

	@Override
	public synchronized void end() {
		if (gate != null) {
			gate.flush();
		}
		gate = null;
		sink = null;
	}

	/**
	 * Queues a clip. A running snapshot ({@code last == false}) is skipped when the decoder is still busy — it
	 * only gives an early answer; the finished utterance is always transcribed.
	 */
	private void transcribe(byte[] pcm, boolean last, Consumer<Guess> to, String lang) {
		if (!last && !idle.compareAndSet(true, false)) {
			return;
		}
		if (last) {
			idle.set(false);
		}
		java.util.List<String> words = hint;
		worker.execute(() -> {
			try {
				String text = decode(pcm, lang, words);
				// with a hint list, a muddled clip can come back as the list itself: that is not an answer
				if (!text.isEmpty() && words.stream().filter(w -> text.toLowerCase().contains(w.toLowerCase())).count() < 3) {
					to.accept(new Guess(text, -1));
				}
			} finally {
				idle.set(true);
			}
		});
	}

	private String decode(byte[] pcm, String lang, java.util.List<String> words) {
		// 200 ms of silence after the voice helps Whisper close the last word
		int pad = 3200;
		float[] samples = new float[pcm.length / 2 + pad];
		for (int i = 0; i < pcm.length / 2; i++) {
			samples[i] = (short) ((pcm[2 * i] & 0xFF) | (pcm[2 * i + 1] << 8)) / 32768f;
		}
		synchronized (decodeLock) {
			if (context == null) {
				return "";
			}
			WhisperFullParams params = new WhisperFullParams(WhisperSamplingStrategy.GREEDY);
			params.language = lang;
			params.translate = false;
			params.noTimestamps = true;
			params.singleSegment = true;
			params.noContext = true;
			params.printProgress = false;
			params.printRealtime = false;
			params.printTimestamps = false;
			params.printSpecial = false;
			params.suppressBlank = true;
			params.suppressNonSpeechTokens = true;
			params.initialPrompt = String.join(", ", words) + ".";
			// a short clip does not need the encoder's full 30 s window: about 3x faster for one word
			params.audioCtx = Math.min(1500, samples.length * 50 / 16000 + 128);
			params.nThreads = Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors() - 2));
			if (whisper.full(context, params, samples, samples.length) != 0) {
				return "";
			}
			StringBuilder b = new StringBuilder();
			for (int i = 0; i < whisper.fullNSegments(context); i++) {
				b.append(whisper.fullGetSegmentText(context, i));
			}
			return b.toString().trim();
		}
	}
}
