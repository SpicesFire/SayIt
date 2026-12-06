package com.spicesfire.sayitenglish.client;

import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Cuts the microphone stream into utterances for engines that transcribe whole clips (Whisper). Three things
 * matter for short words:
 * <ul>
 * <li>a pre-roll: the 300 ms before the voice got loud is kept, or the first consonant ("J" of "Jord") is lost;</li>
 * <li>an adaptive threshold: speech is "louder than this room", not louder than a fixed number, so quiet
 * microphones are heard too;</li>
 * <li>partial clips every second while still speaking, so a slow engine can answer before the word is over.</li>
 * </ul>
 */
final class UtteranceGate {
	interface Sink {
		/** @param last true when the utterance ended; false for a running snapshot */
		void utterance(byte[] pcm, boolean last);
	}

	private static final int PRE_ROLL = 3, SILENCE_END = 5, MAX_CHUNKS = 60, PARTIAL_EVERY = 10;
	private static final float MIN_SPEAK = 0.025f, MIN_QUIET = 0.015f;

	private final Sink sink;
	private final Deque<byte[]> preRoll = new ArrayDeque<>();
	private ByteArrayOutputStream utterance;
	private int chunks, silent;
	/** Running estimate of the room's background level (only updated while nobody speaks). */
	private float floor = 0.01f;

	UtteranceGate(Sink sink) {
		this.sink = sink;
	}

	void feed(byte[] pcm, int length) {
		float level = Microphone.rms(pcm, length);
		byte[] copy = java.util.Arrays.copyOf(pcm, length);
		if (utterance == null) {
			if (level > Math.max(MIN_SPEAK, floor * 3f)) {
				utterance = new ByteArrayOutputStream();
				for (byte[] b : preRoll) {
					utterance.writeBytes(b);
				}
				preRoll.clear();
				chunks = 0;
				silent = 0;
			} else {
				floor = floor * 0.95f + level * 0.05f;
				preRoll.addLast(copy);
				if (preRoll.size() > PRE_ROLL) {
					preRoll.removeFirst();
				}
				return;
			}
		}
		utterance.writeBytes(copy);
		chunks++;
		silent = level < Math.max(MIN_QUIET, floor * 1.8f) ? silent + 1 : 0;
		if (silent >= SILENCE_END || chunks >= MAX_CHUNKS) {
			sink.utterance(utterance.toByteArray(), true);
			utterance = null;
		} else if (chunks % PARTIAL_EVERY == 0) {
			sink.utterance(utterance.toByteArray(), false);
		}
	}

	/** The microphone closed: whatever was being said counts as finished. */
	void flush() {
		if (utterance != null && chunks > 3) {
			sink.utterance(utterance.toByteArray(), true);
		}
		utterance = null;
		preRoll.clear();
	}
}
