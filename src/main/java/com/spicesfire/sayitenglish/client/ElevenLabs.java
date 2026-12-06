package com.spicesfire.sayitenglish.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import com.google.gson.JsonObject;
import com.spicesfire.sayitenglish.Config;
import com.spicesfire.sayitenglish.SayIt;
import com.spicesfire.sayitenglish.platform.Platform;

/**
 * Optional: words read by ElevenLabs with the player's own API key (never sent anywhere but ElevenLabs, never to
 * the game server). Every word is kept on this computer once it was made, so a word is paid for only once: the
 * free monthly characters last a long time.
 */
final class ElevenLabs {
	private ElevenLabs() {
	}

	private static final int RATE = 22050;
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

	static String key() {
		String k = Config.get().elevenKey;
		if (k != null && !k.isBlank()) {
			return k.trim();
		}
		String env = System.getenv("ELEVENLABS_API_KEY");
		return env == null ? "" : env.trim();
	}

	/** ElevenLabs' own premade voices for each voice type (a player's own voice id wins over these). */
	private static String premade(String type) {
		return switch (type) {
			case "man" -> Config.ELEVEN_DEFAULT_VOICE; // George
			case "elder" -> "pqHfZKP75CvOlQylNhV4"; // Bill
			case "child" -> "jBpfuIE2acCO8z3wKNLl"; // Gigi
			default -> "EXAVITQu4vr4xnSDxMaL"; // Sarah
		};
	}

	/** "" when read, "nokey" without a key, anything else on failure (then the next voice reads it). */
	static String say(String text, String language, boolean slow) throws Exception {
		String key = key();
		if (key.isEmpty()) {
			return "nokey";
		}
		Config c = Config.get();
		String voice = c.elevenVoice == null || c.elevenVoice.isBlank() ? premade(c.voiceType) : c.elevenVoice.trim();
		Path cache = Platform.I.configDir().resolve(SayIt.MOD_ID).resolve("voice-cache").resolve("elevenlabs");
		Files.createDirectories(cache);
		Path wav = cache.resolve(Piper.sha256(voice + "|" + language + "|" + slow + "|" + text).substring(0, 32) + ".wav");
		if (!Files.exists(wav)) {
			JsonObject body = new JsonObject();
			body.addProperty("text", text);
			body.addProperty("model_id", "eleven_flash_v2_5");
			body.addProperty("language_code", language.equals("no") ? "no" : language);
			JsonObject settings = new JsonObject();
			settings.addProperty("speed", slow ? 0.7 : 0.95);
			body.add("voice_settings", settings);
			HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.elevenlabs.io/v1/text-to-speech/"
					+ java.net.URLEncoder.encode(voice, StandardCharsets.UTF_8) + "?output_format=pcm_" + RATE))
					.timeout(Duration.ofSeconds(30))
					.header("xi-api-key", key)
					.header("Content-Type", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
			HttpResponse<byte[]> res = HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
			if (res.statusCode() != 200) {
				String msg = new String(res.body(), StandardCharsets.UTF_8);
				SayIt.LOGGER.warn("ElevenLabs answered {}: {}", res.statusCode(), msg.length() > 300 ? msg.substring(0, 300) : msg);
				return res.statusCode() == 401 ? "badkey" : res.statusCode() == 429 || msg.contains("quota") ? "quota" : "error";
			}
			Path part = Files.createTempFile(cache, "say", ".wav");
			Files.write(part, WavPlayer.wav(res.body(), RATE));
			Files.move(part, wav, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		}
		WavPlayer.play(wav);
		return "";
	}
}
