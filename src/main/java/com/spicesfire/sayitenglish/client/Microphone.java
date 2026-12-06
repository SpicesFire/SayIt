package com.spicesfire.sayitenglish.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;

import com.spicesfire.sayitenglish.Config;
import com.spicesfire.sayitenglish.SayIt;

/**
 * The microphone is open ONLY while a challenge is running. Audio (16 kHz, 16-bit mono) is streamed in 100 ms
 * chunks to the speech engine and kept in memory only; nothing is written to disk.
 */
public final class Microphone {
	private Microphone() {
	}

	public static final AudioFormat FORMAT = new AudioFormat(16000f, 16, 1, true, false);

	private static volatile Source line;
	/**
	 * 1.3.6: the formats tried on Java's sound API, in order. Some audio interfaces (XLR microphones through a USB box)
	 * give nothing, or pure silence, at 16 kHz mono: then the next one is opened and turned into 16 kHz mono here.
	 */
	private static final AudioFormat[] FORMATS = {FORMAT, new AudioFormat(48000f, 16, 2, true, false),
			new AudioFormat(48000f, 16, 1, true, false), new AudioFormat(44100f, 16, 2, true, false),
			new AudioFormat(48000f, 24, 2, true, false)};
	/** The format that last worked (this game), tried first next time. */
	private static volatile int goodFormat = 0;
	private static Thread reader;
	/** Loudness of the last chunk (0..1), for the level meter. */
	public static volatile float level;
	/**
	 * The line opened but has sent nothing but exact zeros for 2 seconds. A real microphone always hisses a
	 * little; pure zeros mean it is muted, or (macOS) the launcher was never allowed to use the microphone —
	 * the system then hands over silence instead of an error.
	 */
	public static volatile boolean deadSilent;
	private static final int DEAD_CHUNKS = 20; // 20 × 100 ms

	/** Recording devices that can deliver 16 kHz mono (for the settings screen). */
	public static List<String> devices() {
		if (preferOpenAl()) {
			List<String> al = OpenAlMicrophone.devices();
			if (!al.isEmpty()) {
				return new ArrayList<>(al);
			}
		}
		List<String> names = new ArrayList<>();
		for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
			try {
				// 1.3.6: a device that can record in any of the formats SayIt can turn into 16 kHz mono
				Mixer mixer = AudioSystem.getMixer(mi);
				boolean ok = false;
				for (AudioFormat f : FORMATS) {
					ok |= mixer.isLineSupported(new DataLine.Info(TargetDataLine.class, f));
				}
				if (ok && !names.contains(mi.getName())) {
					names.add(mi.getName());
				}
			} catch (IllegalArgumentException | SecurityException e) {
				// a device that cannot be queried is simply not offered
			}
		}
		if (names.isEmpty()) {
			// no Java recording line (Java launchers on phones): the devices OpenAL can capture from
			names.addAll(OpenAlMicrophone.devices());
		}
		return names;
	}

	private static TargetDataLine openLine(String chosen, AudioFormat format) throws LineUnavailableException {
		DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
		if (chosen != null && !chosen.isBlank()) {
			boolean found = false;
			for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
				if (mi.getName().equals(chosen)) {
					found = true;
					try {
						Mixer mixer = AudioSystem.getMixer(mi);
						if (mixer.isLineSupported(info)) {
							return (TargetDataLine) mixer.getLine(info);
						}
					} catch (IllegalArgumentException | SecurityException e) {
						break;
					}
				}
			}
			if (found) {
				// 1.3.6: the chosen device is there but cannot record in this format: the next format is tried on it
				// (the system default is used only once none of them works, see openJava)
				throw new LineUnavailableException("format not supported by " + chosen);
			}
			SayIt.LOGGER.warn("Chosen microphone not found, using the system default: {}", chosen);
		}
		return (TargetDataLine) AudioSystem.getLine(info);
	}

	public static synchronized boolean isOpen() {
		return line != null;
	}

	/** Starts streaming chunks (pcm, length) to {@code sink} on a background thread. False if no microphone. */
	public static synchronized boolean start(BiConsumer<byte[], Integer> sink) {
		return start(Config.get().microphone, sink);
	}

	/** Like {@link #start(BiConsumer)} with a given device (empty = system default) — the microphone test uses it. */
	public static synchronized boolean start(String device, BiConsumer<byte[], Integer> sink) {
		stop();
		Source source;
		if (preferOpenAl()) {
			source = OpenAlMicrophone.open(device);
			if (source == null) {
				source = openJava(device);
			} else {
				SayIt.LOGGER.info("Microphone opened through OpenAL");
			}
		} else {
			source = openJava(device);
			if (source == null) {
				// no recording line in Java's sound API (Java launchers on phones): OpenAL, which Minecraft runs anyway
				source = OpenAlMicrophone.open(device);
				if (source != null) {
					SayIt.LOGGER.info("Microphone opened through OpenAL");
				}
			}
		}
		if (source == null) {
			return false;
		}
		line = source;
		Source[] cur = {source};
		deadSilent = false;
		reader = new Thread(() -> {
			try {
				byte[] chunk = new byte[3200];
				int zeroChunks = 0; // -1 once any sound came through
				while (cur[0].running()) {
					Source src = cur[0];
					int n = src.read(chunk);
					if (n > 0) {
						level = rms(chunk, n);
						if (zeroChunks >= 0) {
							zeroChunks = allZero(chunk, n) ? zeroChunks + 1 : -1;
							if (zeroChunks >= DEAD_CHUNKS && src.format() >= 0 && src.format() < FORMATS.length - 1) {
								// 1.3.6: two seconds of pure zeros from Java's API: another format may carry the sound
								Source next = openJava(device, src.format() + 1);
								if (next != null) {
									SayIt.LOGGER.info("Microphone sent only silence, trying {}", FORMATS[next.format()]);
									src.release();
									cur[0] = next;
									line = next;
									zeroChunks = 0;
									continue;
								}
							}
							if (zeroChunks < 0 && src.format() >= 0) {
								goodFormat = src.format();
							}
							deadSilent = zeroChunks >= DEAD_CHUNKS;
						}
						if (Speaker.busy()) {
							// the game is reading a word aloud through the speakers: the recognizer gets silence, so
							// the computer's own voice can never answer for the player (it would otherwise be kept
							// in the recognizer and come out as a "heard" answer once the reading ends)
							java.util.Arrays.fill(chunk, 0, n, (byte) 0);
						}
						Echo.record(chunk, n); // for "hear yourself" (the game's own voice is already silenced)
						try {
							sink.accept(chunk, n);
						} catch (RuntimeException e) {
							SayIt.LOGGER.warn("Speech engine failed on a chunk: {}", e.toString());
						}
					}
				}
			} finally {
				cur[0].release();
				level = 0;
			}
		}, "sayitenglish-mic");
		reader.setDaemon(true);
		reader.start();
		return true;
	}

	/**
	 * OpenAL capture first? On Linux, Java's sound API talks to ALSA hardware directly, and PipeWire / PulseAudio
	 * usually hold those devices: microphones then go missing or send pure silence. Minecraft's OpenAL goes through
	 * the sound server and sees every microphone by its real name, so Linux uses it whenever it lists one.
	 * -Dsayitenglish.openalMic=true forces OpenAL anywhere, -Dsayitenglish.javaMic=true keeps Java's API on Linux.
	 */
	private static boolean preferOpenAl() {
		if (Boolean.getBoolean("sayitenglish.openalMic")) {
			return true;
		}
		return LINUX && !Boolean.getBoolean("sayitenglish.javaMic") && !OpenAlMicrophone.devices().isEmpty();
	}

	private static final boolean LINUX = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("linux");

	/** Java's sound API line for this device (empty = system default); null if it has none. */
	private static Source openJava(String device) {
		// the format that worked before first, then all of them in order
		Source s = openJava(device, goodFormat);
		if (s == null && goodFormat != 0) {
			s = openJava(device, 0);
		}
		if (s == null && device != null && !device.isBlank()) {
			SayIt.LOGGER.warn("The chosen microphone could not be opened in any format, using the system default: {}", device);
			s = openJava("", 0);
		}
		return s;
	}

	/** Java's sound API line in FORMATS[from] or, if that cannot be opened, the next format that can; null if none. */
	private static Source openJava(String device, int from) {
		for (int i = from; i < FORMATS.length; i++) {
			Source s = openJava(device, FORMATS[i], i);
			if (s != null) {
				return s;
			}
		}
		return null;
	}

	private static Source openJava(String device, AudioFormat format, int index) {
		TargetDataLine h = null;
		try {
			h = openLine(device, format);
			h.open(format);
			h.start();
			TargetDataLine l = h;
			if (index > 0) {
				SayIt.LOGGER.info("Microphone opened as {}", format);
			}
			return new Source() {
				private byte[] buf = new byte[0];

				@Override
				public int read(byte[] chunk) {
					if (index == 0) {
						return l.read(chunk, 0, chunk.length);
					}
					return convert(l, format, chunk);
				}

				@Override
				public int format() {
					return index;
				}

				/** Reads the device's own format and writes 16 kHz mono 16-bit into chunk. */
				private int convert(TargetDataLine l, AudioFormat f, byte[] chunk) {
					int frameSize = f.getFrameSize();
					int channels = f.getChannels();
					int bytes = f.getSampleSizeInBits() / 8;
					double ratio = f.getSampleRate() / 16000.0;
					int outSamples = chunk.length / 2;
					int inFrames = (int) Math.ceil(outSamples * ratio);
					if (buf.length < inFrames * frameSize) {
						buf = new byte[inFrames * frameSize];
					}
					int got = l.read(buf, 0, inFrames * frameSize);
					int frames = got / frameSize;
					int produced = 0;
					for (int o = 0; o < outSamples; o++) {
						int start = (int) (o * ratio);
						int end = Math.min(Math.max((int) ((o + 1) * ratio), start + 1), frames);
						if (start >= frames) {
							break;
						}
						long acc = 0;
						for (int fr = start; fr < end; fr++) {
							// the loudest channel: an audio interface often has the microphone on input 1 only
							int best = 0;
							for (int c = 0; c < channels; c++) {
								int p = fr * frameSize + c * bytes;
								int v = bytes == 3 ? ((buf[p + 2] << 16) | ((buf[p + 1] & 0xFF) << 8) | (buf[p] & 0xFF)) >> 8
										: (short) ((buf[p] & 0xFF) | (buf[p + 1] << 8));
								if (Math.abs(v) > Math.abs(best)) {
									best = v;
								}
							}
							acc += best;
						}
						int v = (int) Math.max(-32768, Math.min(32767, acc / (end - start)));
						chunk[2 * o] = (byte) v;
						chunk[2 * o + 1] = (byte) (v >> 8);
						produced++;
					}
					return produced * 2;
				}

				@Override
				public boolean running() {
					return l.isOpen();
				}

				@Override
				public void stop() {
					l.stop();
					l.close(); // also wakes a read that is waiting
				}

				@Override
				public void release() {
					l.close();
				}
			};
		} catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
			SayIt.LOGGER.warn("Could not open the microphone: {}", e.getMessage());
			if (h != null) {
				h.close();
			}
			return null;
		}
	}

	/** Where the audio comes from: Java's sound API, or OpenAL capture where Java has none. */
	interface Source {
		/** Blocks until a chunk is there; bytes read, or -1 once stopped. */
		int read(byte[] chunk);

		/** 1.3.6: which of FORMATS a Java line uses (0 = 16 kHz mono as is), -1 for OpenAL. */
		default int format() {
			return -1;
		}

		boolean running();

		/** Asks the reader to finish (any thread). */
		void stop();

		/** Frees the device; called by the reader thread when it is done. */
		void release();
	}

	public static synchronized void stop() {
		if (line == null) {
			return;
		}
		line.stop();
		line = null;
		try {
			reader.join(300);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		reader = null;
		level = 0;
		deadSilent = false;
	}

	private static boolean allZero(byte[] pcm, int n) {
		for (int i = 0; i < n; i++) {
			if (pcm[i] != 0) {
				return false;
			}
		}
		return true;
	}

	/** The message key telling the player why the microphone sends only silence (macOS has its own fix). */
	public static String silentKey() {
		return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("mac")
				? "sayitenglish.mic.silent_mac" : "sayitenglish.mic.silent";
	}

	/** 0..1 loudness of a chunk (RMS against a speaking level of ~3000). */
	static float rms(byte[] pcm, int n) {
		double t = 0;
		int samples = n / 2;
		for (int i = 0; i < samples; i++) {
			short s = (short) ((pcm[2 * i] & 0xFF) | (pcm[2 * i + 1] << 8));
			t += (double) s * s;
		}
		return (float) Math.min(1.0, Math.sqrt(t / Math.max(1, samples)) / 3000.0);
	}
}
