package com.spicesfire.sayitenglish.client;

import java.nio.charset.StandardCharsets;
import java.util.Collections;

import org.vosk.LibVosk;

import com.sun.jna.Function;
import com.sun.jna.Library;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;

/**
 * Vosk called straight through JNA with UTF-8 text. Vosk's own Java class lets JNA turn strings into bytes with
 * the system's default code page, and Minecraft starts JNA long before any mod could change that: on a Turkish
 * Windows a Chinese result came back as "å…" and Chinese/Russian grammars were mangled on the way in. Here the
 * grammar goes in as UTF-8 bytes and results are read back as UTF-8.
 *
 * <p>Vosk's Java class also binds every function of the library at once, and the macOS library it ships has no
 * {@code vosk_recognizer_set_grm}: one missing function and nothing worked on a Mac. So only Windows lets that
 * class load the library (it unpacks the runtime DLLs libvosk needs); everywhere else it is never touched and each
 * function is looked up on its own when used.
 */
final class VoskRaw implements AutoCloseable {
	private static NativeLibrary library;
	private Pointer handle;

	/** @param grammar JSON list of allowed phrases, or null for free recognition */
	VoskRaw(Pointer model, String grammar) {
		handle = grammar == null
				? fn("vosk_recognizer_new").invokePointer(new Object[] {model, 16000f})
				: fn("vosk_recognizer_new_grm").invokePointer(new Object[] {model, 16000f, utf8(grammar)});
		if (handle == null) {
			throw new IllegalStateException("Vosk could not create a recognizer");
		}
	}

	/** Throws (a LinkageError) when Vosk has no library for this system — checked before any model download. */
	static void ensureLoaded() {
		fn("vosk_model_new");
	}

	/** Loads the model in this folder; throws if Vosk cannot read it. */
	static Pointer loadModel(String dir) {
		fn("vosk_set_log_level").invokeVoid(new Object[] {-1}); // warnings and errors only
		Pointer m = fn("vosk_model_new").invokePointer(new Object[] {utf8(dir)});
		if (m == null) {
			throw new IllegalStateException("Vosk could not load the model in " + dir);
		}
		return m;
	}

	static void freeModel(Pointer model) {
		fn("vosk_model_free").invokeVoid(new Object[] {model});
	}

	/** Is the word in the model's vocabulary? Grammar words that are not are silently dropped by Vosk. */
	static boolean known(Pointer model, String word) {
		return fn("vosk_model_find_word").invokeInt(new Object[] {model, utf8(word)}) >= 0;
	}

	void setWords(boolean on) {
		fn("vosk_recognizer_set_words").invokeVoid(new Object[] {handle, on ? 1 : 0});
	}

	/** True when a phrase ended (then {@link #result()} has it). */
	boolean accept(byte[] pcm, int length) {
		return fn("vosk_recognizer_accept_waveform").invokeInt(new Object[] {handle, pcm, length}) != 0;
	}

	String result() {
		return text(fn("vosk_recognizer_result").invokePointer(new Object[] {handle}));
	}

	String partialResult() {
		return text(fn("vosk_recognizer_partial_result").invokePointer(new Object[] {handle}));
	}

	@Override
	public void close() {
		if (handle != null) {
			fn("vosk_recognizer_free").invokeVoid(new Object[] {handle});
			handle = null;
		}
	}

	private static String text(Pointer p) {
		return p == null ? "" : p.getString(0, StandardCharsets.UTF_8.name());
	}

	private static byte[] utf8(String s) {
		byte[] b = s.getBytes(StandardCharsets.UTF_8);
		byte[] z = new byte[b.length + 1]; // C string: zero at the end
		System.arraycopy(b, 0, z, 0, b.length);
		return z;
	}

	private static synchronized Function fn(String name) {
		if (library == null) {
			if (Platform.isWindows()) {
				try {
					// its static block unpacks libgcc/libstdc++/libwinpthread next to libvosk.dll and loads it
					Class.forName(LibVosk.class.getName(), true, LibVosk.class.getClassLoader());
				} catch (ClassNotFoundException e) {
					throw new IllegalStateException(e);
				}
			}
			// the same name and class loader LibVosk uses, so JNA finds the library inside the Vosk jar (and on
			// Windows hands back the one already loaded)
			library = NativeLibrary.getInstance(Platform.isWindows() ? "libvosk" : "vosk",
					Collections.singletonMap(Library.OPTION_CLASSLOADER, LibVosk.class.getClassLoader()));
		}
		return library.getFunction(name);
	}
}
