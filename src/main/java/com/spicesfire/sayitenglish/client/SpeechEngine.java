package com.spicesfire.sayitenglish.client;

import java.util.List;
import java.util.function.Consumer;

import com.spicesfire.sayitenglish.Languages;

/**
 * A speech-to-text engine fed with microphone chunks. Guesses may arrive from any thread, as often as the
 * engine has a (partial or final) idea of what was said.
 */
public interface SpeechEngine {
	/**
	 * One guess. {@code confidence} is -1 for a free transcription (scored by comparing letters), or 0..1 when a
	 * restricted recognizer picked {@code text} out of the target and the alternatives.
	 */
	record Guess(String text, double confidence) {
	}

	/** What to listen for: the phrase to say, plausible wrong answers, and where guesses go. */
	record Request(String language, String target, List<String> alternatives, Consumer<Guess> sink) {
	}

	/** Can it listen right now (model loaded, key present…)? */
	boolean ready();

	/** Translation key of the current state, shown under the timer when not ready (downloading, no key…). */
	String statusKey();

	/** Extra value for the status line (e.g. download percent); may be empty. */
	default String statusArg() {
		return "";
	}

	/** Prepares for this language in the background (download/load). Safe to call often. */
	default void prepare(String language) {
	}

	void begin(Request request);

	void feed(byte[] pcm, int length);

	void end();

	/** The engine for the configured choice; "offline" means Vosk, or local Whisper where Vosk has no model. */
	static SpeechEngine forConfig(String engine, String language) {
		return switch (engine) {
			case "groq" -> WhisperEngine.INSTANCE;
			case "typing" -> TypingOnly.INSTANCE;
			default -> {
				Languages.Lang l = Languages.of(language);
				yield l.voskModel().isEmpty() && !l.whisperModel().isEmpty() ? LocalWhisperEngine.INSTANCE : VoskEngine.INSTANCE;
			}
		};
	}

	/** "Typing only": never listens. */
	final class TypingOnly implements SpeechEngine {
		static final TypingOnly INSTANCE = new TypingOnly();

		@Override
		public boolean ready() {
			return false;
		}

		@Override
		public String statusKey() {
			return "sayitenglish.hud.typing_only";
		}

		@Override
		public void begin(Request request) {
		}

		@Override
		public void feed(byte[] pcm, int length) {
		}

		@Override
		public void end() {
		}
	}
}
