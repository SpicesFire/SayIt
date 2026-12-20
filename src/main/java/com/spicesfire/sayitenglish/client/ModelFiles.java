package com.spicesfire.sayitenglish.client;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream;

/**
 * 1.3.11: the only place where a model archive is unpacked. Archives are data from the internet, so nothing in them
 * is trusted: a file is written only when its path is on the list of files that kind of model is made of. Anything
 * else (a program, a library, a script, a path that leaves the folder) is skipped, and a listed file that turns out
 * to hold a program stops the whole archive. The model is put together in a folder of its own and only moved into
 * place when it is complete. The mod's native libraries never come from an archive and are not kept in the models
 * folder (see {@link #nativeLibraries}).
 */
final class ModelFiles {
	private ModelFiles() {
	}

	private static final String DOCS = "README|README\\.md|COPYING|LICENSE|MODEL_CARD";

	/** Every file the Vosk models SayIt uses are made of (two old ones have no am/conf/graph folders). */
	private static final Pattern VOSK = Pattern.compile(DOCS
			+ "|(am/)?(final\\.mdl|tree)"
			+ "|(conf/)?(mfcc|model)\\.conf"
			+ "|(graph/)?(Gr\\.fst|HCLr\\.fst|HCLG\\.fst|disambig_tid\\.int|phones\\.txt|words\\.txt)"
			+ "|(graph/phones/)?word_boundary\\.(int|txt)"
			+ "|graph/phones/(align_lexicon|disambig|optional_silence|silence)\\.(int|txt|csl)"
			+ "|ivector/(final\\.(dubm|ie|mat)|global_cmvn\\.stats|online_cmvn\\.conf|splice\\.conf|splice_opts)");

	/** Every file the teacher's voices are made of. The espeak-ng data files have no extension at all, so no dots. */
	private static final Pattern VOICE = Pattern.compile(DOCS
			+ "|[A-Za-z]{2,3}_[A-Z]{2}-[A-Za-z0-9_]+-(x_low|low|medium|high)\\.onnx(\\.json)?"
			+ "|(duration_predictor|text_encoder|vector_estimator|vocoder)\\.int8\\.onnx"
			+ "|tts\\.json|unicode_indexer\\.bin|voice\\.bin|tokens\\.txt|lexicon\\.txt|(date|number|phone)\\.fst"
			+ "|espeak-ng-data(/[A-Za-z0-9_!+ -]+){1,3}");

	/** More than any model needs; stops an archive made to fill the disk. */
	private static final long MAX_BYTES = 600L << 20;
	private static final int MAX_ENTRIES = 5000;

	/** Unpacks a Vosk model zip into {@code dir/name}, whatever the zip's own top folder is called (or without one). */
	static void unpackVosk(Path zip, Path dir, String name) throws IOException {
		Path into = dir.resolve(name);
		Path tmp = fresh(into);
		try {
			try (ZipInputStream in = new ZipInputStream(new BufferedInputStream(Files.newInputStream(zip), 1 << 16))) {
				Writer w = new Writer(tmp, VOSK);
				ZipEntry e;
				while ((e = in.getNextEntry()) != null) {
					w.entry(e.getName(), !e.isDirectory(), in);
				}
				w.done(zip);
			}
			if (!Files.exists(tmp.resolve("am").resolve("final.mdl")) && !Files.exists(tmp.resolve("final.mdl"))) {
				throw new IOException("no speech model in " + zip.getFileName());
			}
			deleteTree(into);
			Files.move(tmp, into);
		} finally {
			deleteTree(tmp);
		}
	}

	/** Unpacks a voice's .tar.bz2 into a new folder next to {@code into}; the caller checks it and moves it. */
	static Path unpackVoice(Path archive, Path into) throws IOException {
		Path tmp = fresh(into);
		boolean ok = false;
		try (TarArchiveInputStream in = new TarArchiveInputStream(new BZip2CompressorInputStream(
				new BufferedInputStream(Files.newInputStream(archive), 1 << 16)))) {
			Writer w = new Writer(tmp, VOICE);
			TarArchiveEntry e;
			while ((e = (TarArchiveEntry) in.getNextEntry()) != null) { // commons-compress 1.21 (MC 1.20.1) returns ArchiveEntry
				// links and devices are no files: isFile() alone also says yes to some of them
				w.entry(e.getName(), e.isFile() && !e.isSymbolicLink() && !e.isLink(), in);
			}
			w.done(archive);
			ok = true;
			return tmp;
		} finally {
			if (!ok) {
				deleteTree(tmp);
			}
		}
	}

	/** The file's place in the model folder, or null when it does not belong to a model. */
	private static String allowed(String entry, Pattern files) {
		String n = entry.replace('\\', '/');
		while (n.startsWith("./")) {
			n = n.substring(2);
		}
		if (files.matcher(n).matches()) {
			return n;
		}
		int slash = n.indexOf('/');
		String inner = slash < 0 ? "" : n.substring(slash + 1);
		return files.matcher(inner).matches() ? inner : null;
	}

	static boolean isVosk(String entry) {
		return allowed(entry, VOSK) != null;
	}

	static boolean isVoice(String entry) {
		return allowed(entry, VOICE) != null;
	}

	private static final class Writer {
		private final Path root;
		private final Pattern files;
		private long bytes;
		private int entries;
		private int skipped;

		Writer(Path root, Pattern files) {
			this.root = root.toAbsolutePath().normalize();
			this.files = files;
		}

		void entry(String name, boolean file, InputStream in) throws IOException {
			if (++entries > MAX_ENTRIES) {
				throw new IOException("too many files in the archive");
			}
			if (!file) {
				return; // folders are made for the files that are allowed
			}
			String inner = allowed(name, files);
			if (inner == null) {
				skipped++;
				return;
			}
			Path out = root.resolve(inner).normalize();
			if (!out.startsWith(root)) {
				throw new IOException("a file outside the model folder");
			}
			Files.createDirectories(out.getParent());
			byte[] buf = new byte[1 << 16];
			int n = in.readNBytes(buf, 0, buf.length);
			if (program(buf, n)) {
				throw new IOException("a program instead of the model file " + inner);
			}
			try (OutputStream o = Files.newOutputStream(out)) {
				while (n > 0) {
					bytes += n;
					if (bytes > MAX_BYTES) {
						throw new IOException("the archive is too big");
					}
					o.write(buf, 0, n);
					n = in.readNBytes(buf, 0, buf.length);
				}
			}
		}

		void done(Path archive) {
			if (skipped > 0) {
				com.spicesfire.sayitenglish.SayIt.LOGGER.warn("Skipped {} files in {} that are not part of a model", skipped, archive.getFileName());
			}
		}
	}

	/** Does it start like a Windows, Linux or macOS program or library? No model file does. */
	static boolean program(byte[] b, int n) {
		if (n >= 2 && b[0] == 'M' && b[1] == 'Z') {
			return true;
		}
		if (n < 4) {
			return false;
		}
		int magic = (b[0] & 255) << 24 | (b[1] & 255) << 16 | (b[2] & 255) << 8 | b[3] & 255;
		return magic == 0x7F454C46 || magic == 0xCAFEBABE || magic == 0xFEEDFACE || magic == 0xFEEDFACF
				|| magic == 0xCEFAEDFE || magic == 0xCFFAEDFE;
	}

	/** Is this downloaded file a whisper.cpp model ("ggml" at its start)? */
	static boolean whisper(Path file) throws IOException {
		try (InputStream in = Files.newInputStream(file)) {
			return Arrays.equals(in.readNBytes(4), new byte[] {'l', 'm', 'g', 'g'});
		}
	}

	/**
	 * Puts native libraries from the mod jar into {@code dir}, which holds nothing else: every file is compared byte
	 * for byte with the jar each time (and written again when it differs), and a file that is not ours is removed, so
	 * only what came with the mod can be loaded from there.
	 */
	static void nativeLibraries(Path dir, String resources, List<String> names) throws IOException {
		Files.createDirectories(dir);
		Set<String> ours = Set.copyOf(names);
		try (Stream<Path> s = Files.list(dir)) {
			for (Path p : s.toList()) {
				if (!ours.contains(p.getFileName().toString())) {
					deleteTree(p);
				}
			}
		}
		for (String name : names) {
			byte[] bytes;
			try (InputStream in = ModelFiles.class.getResourceAsStream(resources + name)) {
				if (in == null) {
					throw new IOException("missing " + resources + name + " in the mod jar");
				}
				bytes = in.readAllBytes();
			}
			Path out = dir.resolve(name);
			if (Files.isRegularFile(out) && Files.size(out) == bytes.length && Arrays.equals(Files.readAllBytes(out), bytes)) {
				continue;
			}
			Path part = dir.resolve(name + ".part");
			Files.write(part, bytes);
			Files.move(part, out, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private static Path fresh(Path into) throws IOException {
		Path tmp = into.resolveSibling(into.getFileName() + ".unpack");
		deleteTree(tmp);
		Files.createDirectories(tmp);
		return tmp;
	}

	static void deleteTree(Path p) throws IOException {
		if (!Files.exists(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
			return;
		}
		try (Stream<Path> s = Files.walk(p)) {
			for (Path q : s.sorted(Comparator.reverseOrder()).toList()) {
				Files.deleteIfExists(q);
			}
		}
	}
}
