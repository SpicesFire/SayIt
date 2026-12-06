package com.spicesfire.sayitenglish.client;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.spicesfire.sayitenglish.Config;
import com.spicesfire.sayitenglish.SayIt;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/**
 * 1.3.4: nothing is downloaded before the player agrees. When a speech model is needed and the player has not
 * agreed yet, the engine leaves a request here and waits; the client tick shows the question as soon as no other
 * screen is open. "I'll do it myself" opens the download page and the folder: a file put there is picked up by
 * the engine without any download.
 */
public final class DownloadAsk {
	private DownloadAsk() {
	}

	/** What is needed: the language, where it comes from, about how big it is, the folder and the file name. */
	public record Request(String language, String url, String size, Path folder, String fileName, String kind) {
		/** A speech model (the microphone side). */
		public Request(String language, String url, String size, Path folder, String fileName) {
			this(language, url, size, folder, fileName, "speech");
		}

		/** 1.3.7: the built-in teacher voice of the language. */
		boolean voice() {
			return "voice".equals(kind);
		}
	}

	private static volatile Request pending;
	private static volatile boolean showing;
	/**
	 * "Not now" or "myself": not asked again until the next world (the engines keep looking for the file). Kept
	 * apart for speech models and the teacher's voice, so one answer does not silence the other question.
	 */
	private static volatile boolean quietSpeech, quietVoice;

	/** May speech models be downloaded? */
	public static boolean allowed() {
		return Config.get().modelConsent;
	}

	/** Called by an engine (any thread) when a model is missing and may not be downloaded yet. */
	public static void need(Request r) {
		if (!(r.voice() ? quietVoice : quietSpeech) && pending == null) {
			pending = r;
		}
	}

	/** Called on leaving a world: the question may come again in the next one. */
	public static void reset() {
		quietSpeech = false;
		quietVoice = false;
		pending = null;
		showing = false;
	}

	/** Client tick: opens the question when nothing else is on screen. */
	static void tick(Minecraft mc) {
		Request r = pending;
		if (r == null || showing || mc.player == null || ClientCompat.currentScreen(mc) != null) {
			return;
		}
		showing = true;
		String host = URI.create(r.url()).getHost();
		String key = r.voice() ? "sayitenglish.voice_ask." : "sayitenglish.download_ask.";
		String text = I18n.get(key + "text", I18n.get("sayitenglish.lang." + r.language()), r.size(), host);
		ClientCompat.openScreen(mc, new AskScreen(Component.translatable(key + "title"), text, List.of(
				new AskScreen.Choice(Component.translatable("sayitenglish.download_ask.yes"), () -> {
					if (r.voice()) {
						Piper.agreed(r.language());
					} else {
						Config c = Config.get();
						c.modelConsent = true;
						Config.save(c);
					}
					done(mc);
				}),
				new AskScreen.Choice(Component.translatable("sayitenglish.download_ask.self"), () -> {
					quiet(r);
					try {
						Files.createDirectories(r.folder());
					} catch (Exception e) {
						SayIt.LOGGER.warn("Could not make the model folder: {}", e.toString());
					}
					mc.keyboardHandler.setClipboard(r.url());
					ClientCompat.openLink(r.url());
					ClientCompat.openLink(r.folder().toUri().toString());
					done(mc);
					SayItClient.message(Component.translatable("sayitenglish.chat.model_self", r.fileName(),
							r.folder().toAbsolutePath().toString()), false);
				}),
				new AskScreen.Choice(Component.translatable("sayitenglish.download_ask.later"), () -> {
					quiet(r);
					done(mc);
					SayItClient.message(Component.translatable(r.voice() ? "sayitenglish.chat.voice_later" : "sayitenglish.chat.model_later"), false);
				}))));
	}

	private static void quiet(Request r) {
		if (r.voice()) {
			quietVoice = true;
		} else {
			quietSpeech = true;
		}
	}

	private static void done(Minecraft mc) {
		pending = null;
		showing = false;
		ClientCompat.openScreen(mc, null);
	}
}
