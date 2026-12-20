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
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import com.spicesfire.sayitenglish.Config;
import com.spicesfire.sayitenglish.Languages;
import com.spicesfire.sayitenglish.SayIt;
import com.spicesfire.sayitenglish.platform.Platform;

/**
 * 1.3.5: the speech models on this computer, for the Language Manager (Settings › Language & voice). A model is
 * downloaded only when the player presses Install for it, and can be removed again; the engines keep finding the
 * same folders as before, so models from older versions count as installed.
 */
final class ModelStore {
	private ModelStore() {
	}

	/** Download size of each small Vosk model (alphacephei.com's list). */
	private static final Map<String, Integer> VOSK_MB = Map.ofEntries(
			Map.entry("vosk-model-small-en-us-0.15", 40), Map.entry("vosk-model-small-de-0.15", 45), Map.entry("vosk-model-small-es-0.42", 39),
			Map.entry("vosk-model-small-fr-0.22", 41), Map.entry("vosk-model-small-it-0.22", 48), Map.entry("vosk-model-small-pt-0.3", 31),
			Map.entry("vosk-model-small-ru-0.22", 45), Map.entry("vosk-model-small-tr-0.3", 35), Map.entry("vosk-model-small-cn-0.22", 42),
			Map.entry("vosk-model-small-ja-0.22", 48), Map.entry("vosk-model-small-ko-0.22", 82), Map.entry("vosk-model-small-pl-0.22", 50),
			Map.entry("vosk-model-small-uk-v3-nano", 73), Map.entry("vosk-model-small-nl-0.22", 39), Map.entry("vosk-model-small-cs-0.4-rhasspy", 44),
			Map.entry("vosk-model-small-vn-0.4", 32), Map.entry("vosk-model-small-ca-0.4", 42), Map.entry("vosk-model-small-eo-0.42", 42),
			Map.entry("vosk-model-small-hi-0.22", 42), Map.entry("vosk-model-small-kz-0.42", 58), Map.entry("vosk-model-small-uz-0.22", 49));

	/** Language code → download progress (0-100), or -1 after a failed download. */
	static final Map<String, Integer> PROGRESS = new ConcurrentHashMap<>();

	static String size(Languages.Lang l) {
		if (!l.voskModel().isEmpty()) {
			Integer mb = VOSK_MB.get(l.voskModel());
			return mb == null ? "~50 MB" : mb + " MB";
		}
		return l.whisperModel().contains("small") ? "190 MB" : "55 MB";
	}

	static String host(Languages.Lang l) {
		return URI.create(url(l)).getHost();
	}

	private static String url(Languages.Lang l) {
		return l.voskModel().isEmpty() ? l.whisperModel() : Config.get().voskModelBase + l.voskModel() + ".zip";
	}

	static boolean installed(Languages.Lang l) {
		return l.voskModel().isEmpty() ? LocalWhisperEngine.downloaded(l.code()) : VoskEngine.downloaded(l.code());
	}

	/** The folder the player can open (Whisper files and, normally, the Vosk folders). */
	static Path folder() {
		return Platform.I.configDir().resolve(SayIt.MOD_ID).resolve("models");
	}

	/**
	 * May this model be removed now? Not the one the current language is using (Windows keeps it locked), and not a
	 * Whisper file the current language shares.
	 */
	static boolean removable(Languages.Lang l) {
		if (!installed(l) || PROGRESS.containsKey(l.code())) {
			return false;
		}
		Languages.Lang now = Languages.of(ChallengeSession.language);
		if (l.voskModel().isEmpty()) {
			return !l.whisperModel().equals(now.whisperModel());
		}
		return !l.voskModel().equals(now.voskModel());
	}

	/** Downloads the model in the background; {@link #PROGRESS} shows how far it is. Only on the player's click. */
	static void install(Languages.Lang l) {
		Integer p = PROGRESS.get(l.code());
		if (p != null && p >= 0) {
			return;
		}
		PROGRESS.put(l.code(), 0);
		Thread t = new Thread(() -> {
			try {
				String url = url(l);
				if (!l.voskModel().isEmpty()) {
					Path dir = VoskEngine.modelsDir(folder());
					Files.createDirectories(dir);
					Path zip = dir.resolve(l.voskModel() + ".zip.part");
					fetch(url, zip, l.code());
					ModelFiles.unpackVosk(zip, dir, l.voskModel());
					Files.deleteIfExists(zip);
					Files.writeString(dir.resolve(l.voskModel()).resolve(".sayitenglish-ok"), "ok");
				} else {
					Path dir = folder();
					Files.createDirectories(dir);
					String name = url.substring(url.lastIndexOf('/') + 1);
					Path file = dir.resolve("whisper-" + l.code() + "-" + name);
					Path part = file.resolveSibling(file.getFileName() + ".part");
					fetch(url, part, l.code());
					if (!ModelFiles.whisper(part)) {
						throw new IOException("the download is not a Whisper model");
					}
					Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
					Files.writeString(file.resolveSibling(file.getFileName() + ".url"), url);
				}
				PROGRESS.remove(l.code());
				SayIt.LOGGER.info("Speech model installed for {}", l.code());
			} catch (Exception e) {
				cleanUp(l);
				PROGRESS.put(l.code(), -1);
				SayIt.LOGGER.warn("Could not install the speech model for {}: {}", l.code(), e.toString());
			}
		}, "sayitenglish-model-install");
		t.setDaemon(true);
		t.start();
	}

	/** Deletes the model's files (only when {@link #removable}). */
	static void remove(Languages.Lang l) {
		if (!removable(l)) {
			return;
		}
		try {
			if (!l.voskModel().isEmpty()) {
				// renamed first: if a file is locked, nothing changes and the model stays whole (no half-deleted "installed")
				for (Path d : new Path[] {VoskEngine.modelsDir(folder()).resolve(l.voskModel()), folder().resolve(l.voskModel())}) {
					if (Files.exists(d)) {
						Path gone = d.resolveSibling(d.getFileName() + ".removing");
						deleteTree(gone);
						Files.move(d, gone);
						deleteTree(gone);
					}
				}
			} else {
				String url = l.whisperModel();
				String name = url.substring(url.lastIndexOf('/') + 1);
				try (Stream<Path> files = Files.list(folder())) {
					for (Path f : files.toList()) {
						String n = f.getFileName().toString();
						if (n.startsWith("whisper-") && n.endsWith("-" + name) && LocalWhisperEngine.sameSource(f, url)) {
							Files.deleteIfExists(f);
							Files.deleteIfExists(f.resolveSibling(n + ".url"));
						}
					}
				}
			}
			SayIt.LOGGER.info("Speech model removed for {}", l.code());
		} catch (IOException e) {
			SayIt.LOGGER.warn("Could not remove the speech model for {}: {}", l.code(), e.toString());
		}
	}

	/** After a failed download: no half file or half folder is left to look installed. */
	private static void cleanUp(Languages.Lang l) {
		try {
			if (!l.voskModel().isEmpty()) {
				Path dir = VoskEngine.modelsDir(folder());
				Files.deleteIfExists(dir.resolve(l.voskModel() + ".zip.part"));
				if (!Files.exists(dir.resolve(l.voskModel()).resolve(".sayitenglish-ok"))) {
					deleteTree(dir.resolve(l.voskModel()));
				}
			} else {
				String url = l.whisperModel();
				Path file = folder().resolve("whisper-" + l.code() + "-" + url.substring(url.lastIndexOf('/') + 1));
				Files.deleteIfExists(file.resolveSibling(file.getFileName() + ".part"));
			}
		} catch (IOException e) {
			SayIt.LOGGER.warn("Could not clean up after the failed download: {}", e.toString());
		}
	}

	/** How many languages use this same Whisper file (removing it removes it for all of them). */
	static int sharedBy(Languages.Lang l) {
		if (l.whisperModel().isEmpty()) {
			return 1;
		}
		return (int) Languages.ALL.stream().filter(o -> o.whisperModel().equals(l.whisperModel())).count();
	}

	private static void deleteTree(Path p) throws IOException {
		if (!Files.exists(p)) {
			return;
		}
		try (Stream<Path> s = Files.walk(p)) {
			for (Path f : s.sorted(Comparator.reverseOrder()).toList()) {
				Files.deleteIfExists(f);
			}
		}
	}

	private static void fetch(String url, Path to, String code) throws IOException, InterruptedException {
		HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(20)).build();
		HttpResponse<InputStream> res = http.send(HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
		if (res.statusCode() != 200) {
			throw new IOException("HTTP " + res.statusCode());
		}
		long total = res.headers().firstValueAsLong("Content-Length").orElse(-1);
		try (InputStream in = res.body(); OutputStream out = Files.newOutputStream(to)) {
			byte[] buf = new byte[65536];
			long done = 0;
			int n;
			while ((n = in.read(buf)) > 0) {
				out.write(buf, 0, n);
				done += n;
				if (total > 0) {
					PROGRESS.put(code, (int) (done * 100 / total));
				}
			}
		}
	}
}
