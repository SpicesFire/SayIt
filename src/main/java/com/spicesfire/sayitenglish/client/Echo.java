package com.spicesfire.sayitenglish.client;

import java.nio.file.Files;
import java.nio.file.Path;

import com.spicesfire.sayitenglish.SayIt;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * "Hear yourself": the microphone keeps the last few seconds, and after a spoken answer the player can play their own
 * voice and then the teacher's, one after the other, to hear the difference.
 */
public final class Echo {
	private Echo() {
	}

	private static final int RATE = 16000;
	private static final byte[] RING = new byte[RATE * 2 * 8]; // the last 8 seconds, 16-bit mono
	private static int ringPos;
	private static boolean ringFull;

	/** The last spoken answer (trimmed of silence), with its word and language; null before any. */
	private static volatile byte[] answer;
	private static volatile String word = "";
	private static volatile String language = "";
	/** Playing the player's own voice back: the microphone hears silence meanwhile (see Speaker.busy). */
	static volatile boolean playing;

	/** A new question: what was said before it is not this answer. */
	static synchronized void reset() {
		ringPos = 0;
		ringFull = false;
	}

	/** Called by the microphone thread with each chunk (silenced while the game itself speaks). */
	static synchronized void record(byte[] chunk, int n) {
		for (int i = 0; i < n; ) {
			int part = Math.min(n - i, RING.length - ringPos);
			System.arraycopy(chunk, i, RING, ringPos, part);
			ringPos = (ringPos + part) % RING.length;
			ringFull |= ringPos == 0;
			i += part;
		}
	}

	/** The answer just ended: keeps what was said (only when something was heard). */
	static void keep(String target, String lang) {
		byte[] all;
		synchronized (Echo.class) {
			if (!ringFull && ringPos == 0) {
				return;
			}
			all = new byte[ringFull ? RING.length : ringPos];
			if (ringFull) {
				System.arraycopy(RING, ringPos, all, 0, RING.length - ringPos);
				System.arraycopy(RING, 0, all, RING.length - ringPos, ringPos);
			} else {
				System.arraycopy(RING, 0, all, 0, ringPos);
			}
		}
		// trim the silence around the voice, in 0.1 s steps, keeping 0.15 s of air on each side
		int step = RATE * 2 / 10;
		int first = -1, last = -1;
		for (int at = 0; at + step <= all.length; at += step) {
			if (Microphone.rms(java.util.Arrays.copyOfRange(all, at, at + step), step) > 0.12f) {
				if (first < 0) {
					first = at;
				}
				last = at + step;
			}
		}
		if (first < 0) {
			return; // nothing loud enough: a typed answer or silence
		}
		int pad = RATE * 2 * 15 / 100;
		first = Math.max(0, first - pad) & ~1;
		last = Math.min(all.length, last + pad) & ~1;
		answer = java.util.Arrays.copyOfRange(all, first, last);
		word = target;
		language = lang;
	}

	/** The compare key: your voice, a short pause, then the teacher's. */
	public static void play() {
		byte[] a = answer;
		Minecraft mc = Minecraft.getInstance();
		if (a == null || playing || Speaker.busy()) {
			if (a == null) {
				SayItClient.message(Component.translatable("sayitenglish.echo.none"), true);
			}
			return;
		}
		SayItClient.message(Component.translatable("sayitenglish.echo.playing", word), true);
		playing = true;
		String w = word, lang = language;
		Thread t = new Thread(() -> {
			Path wav = null;
			try {
				wav = Files.createTempFile("sayit-echo", ".wav");
				Files.write(wav, WavPlayer.wav(a, RATE));
				WavPlayer.play(wav);
				Thread.sleep(500);
			} catch (Exception e) {
				SayIt.LOGGER.warn("Could not play the answer back: {}", e.toString());
			} finally {
				playing = false;
				if (wav != null) {
					try {
						Files.deleteIfExists(wav);
					} catch (Exception ignored) {
					}
				}
			}
			mc.execute(() -> Speaker.say(w, lang));
		}, "sayitenglish-echo");
		t.setDaemon(true);
		t.start();
	}
}
