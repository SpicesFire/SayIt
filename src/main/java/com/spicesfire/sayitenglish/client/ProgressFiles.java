package com.spicesfire.sayitenglish.client;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import com.spicesfire.sayitenglish.Packets;
import com.spicesfire.sayitenglish.SayIt;
import com.spicesfire.sayitenglish.platform.ClientPlatform;

import net.minecraft.network.chat.Component;

/**
 * Settings › Advanced › "Save my progress" and "Load progress": the progress of this world as a JSON file in
 * config/sayitenglish/export, and such a file added to the progress of another world or server (nothing is lost:
 * every word keeps its better score).
 */
public final class ProgressFiles {
	private ProgressFiles() {
	}

	/** A client may send at most ~32 KB to a server in one packet. */
	private static final int MAX_UPLOAD = 30000;

	private static Path folder() {
		return Path.of("config", SayIt.MOD_ID, "export");
	}

	public static void save() {
		ClientPlatform.I.sendToServer(new Packets.ProgressRequest(false, new byte[0]));
	}

	/**
	 * The file to load: picked in the computer's file picker when Minecraft ships one (LWJGL tinyfd, looked up at
	 * run time since not every version has it), else the newest .json in config/sayitenglish/import.
	 */
	public static void load() {
		String chosen = null;
		boolean picker = false;
		try {
			Files.createDirectories(folder());
			Class<?> tinyfd = Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs");
			java.lang.reflect.Method open = tinyfd.getMethod("tinyfd_openFileDialog", CharSequence.class, CharSequence.class,
					org.lwjgl.PointerBuffer.class, CharSequence.class, boolean.class);
			picker = true;
			chosen = (String) open.invoke(null, Component.translatable("sayitenglish.settings.load_progress").getString(),
					folder().toAbsolutePath() + java.io.File.separator, null, null, false);
		} catch (Throwable e) {
			SayIt.LOGGER.info("No file picker, loading from the import folder: {}", e.toString());
		}
		if (picker && chosen == null) {
			return; // cancelled
		}
		if (!picker) {
			Path in = Path.of("config", SayIt.MOD_ID, "import");
			try {
				Files.createDirectories(in);
				try (var files = Files.list(in)) {
					chosen = files.filter(f -> f.toString().endsWith(".json"))
							.max(java.util.Comparator.comparingLong(f -> f.toFile().lastModified()))
							.map(Path::toString).orElse(null);
				}
			} catch (Exception e) {
				SayIt.LOGGER.warn("Could not read {}: {}", in, e.toString());
			}
			if (chosen == null) {
				openFolder(in);
				SayItClient.message(Component.translatable("sayitenglish.progress.put_here", in.toAbsolutePath().toString()), false);
				return;
			}
		}
		try {
			byte[] json = Files.readAllBytes(Path.of(chosen));
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
				gz.write(json);
			}
			byte[] packed = out.toByteArray();
			if (packed.length > MAX_UPLOAD) {
				SayItClient.message(Component.translatable("sayitenglish.progress.too_big"), false);
				return;
			}
			ClientPlatform.I.sendToServer(new Packets.ProgressRequest(true, packed));
		} catch (Exception e) {
			SayIt.LOGGER.warn("Could not read {}: {}", chosen, e.toString());
			SayItClient.message(Component.translatable("sayitenglish.progress.bad_file"), false);
		}
	}

	/** Shows the folder in the computer's file manager (Explorer, Finder, or xdg-open on Linux). */
	private static void openFolder(Path dir) {
		String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
		String abs = dir.toAbsolutePath().toString();
		try {
			new ProcessBuilder(os.contains("win") ? new String[] {"explorer", abs}
					: os.contains("mac") ? new String[] {"open", abs} : new String[] {"xdg-open", abs}).start();
		} catch (Exception e) {
			SayIt.LOGGER.info("Could not open {}: {}", abs, e.toString());
		}
	}

	public static void reply(Packets.ProgressReply r) {
		switch (r.status()) {
			case 0 -> {
				try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(r.data()))) {
					Files.createDirectories(folder());
					Path f = folder().resolve("sayit-progress-" + LocalDate.now() + ".json");
					Files.write(f, in.readAllBytes());
					SayItClient.message(Component.translatable("sayitenglish.progress.saved", f.toAbsolutePath().toString()), false);
				} catch (Exception e) {
					SayIt.LOGGER.warn("Could not save the progress file: {}", e.toString());
					SayItClient.message(Component.translatable("sayitenglish.progress.bad_file"), false);
				}
			}
			case 1 -> SayItClient.message(Component.translatable("sayitenglish.progress.loaded",
					new String(r.data(), StandardCharsets.UTF_8)), false);
			case 2 -> SayItClient.message(Component.translatable("sayitenglish.progress.op_only"), false);
			default -> SayItClient.message(Component.translatable("sayitenglish.progress.bad_file"), false);
		}
	}
}
