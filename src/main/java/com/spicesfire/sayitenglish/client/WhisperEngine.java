package com.spicesfire.sayitenglish.client;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Consumer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.spicesfire.sayitenglish.Config;
import com.spicesfire.sayitenglish.SayIt;

/**
 * Groq Whisper (needs the player's own key). The microphone stream is cut into utterances with a simple
 * loudness gate; each utterance is sent to Whisper with the language fixed to the one being learned.
 */
public final class WhisperEngine implements SpeechEngine {
	public static final WhisperEngine INSTANCE = new WhisperEngine();

	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
	private Consumer<Guess> sink;
	private String language = "en";
	/** Cuts the stream into utterances (pre-roll, adaptive threshold); only finished ones are sent. */
	private UtteranceGate gate;
	private volatile String lastError = "";

	private WhisperEngine() {
	}

	@Override
	public boolean ready() {
		return !Config.get().effectiveGroqKey().isEmpty();
	}

	@Override
	public String statusKey() {
		return ready() ? (lastError.isEmpty() ? "sayitenglish.hud.listening" : "sayitenglish.hud.groq_error")
				: "sayitenglish.hud.no_key";
	}

	@Override
	public String statusArg() {
		return lastError;
	}

	@Override
	public synchronized void begin(Request request) {
		sink = request.sink();
		language = request.language();
		lastError = "";
		Consumer<Guess> to = sink;
		String lang = language;
		gate = new UtteranceGate((pcm, last) -> {
			if (last) {
				send(pcm, to, lang); // each request costs quota: no running snapshots here
			}
		});
	}

	@Override
	public synchronized void feed(byte[] pcm, int length) {
		if (sink != null && gate != null) {
			gate.feed(pcm, length);
		}
	}

	@Override
	public synchronized void end() {
		if (gate != null) {
			gate.flush();
		}
		gate = null;
		sink = null;
	}

	private void send(byte[] pcm, Consumer<Guess> to, String lang) {
		String bound = "----sayit" + UUID.randomUUID();
		ByteArrayOutputStream b = new ByteArrayOutputStream();
		field(b, bound, "model", Config.get().groqModel);
		field(b, bound, "language", lang);
		field(b, bound, "temperature", "0");
		field(b, bound, "response_format", "json");
		write(b, "--" + bound + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"say.wav\"\r\n"
				+ "Content-Type: audio/wav\r\n\r\n");
		b.writeBytes(wav(pcm));
		write(b, "\r\n--" + bound + "--\r\n");
		HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.groq.com/openai/v1/audio/transcriptions"))
				.timeout(Duration.ofSeconds(20))
				.header("Authorization", "Bearer " + Config.get().effectiveGroqKey())
				.header("Content-Type", "multipart/form-data; boundary=" + bound)
				.POST(HttpRequest.BodyPublishers.ofByteArray(b.toByteArray())).build();
		HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).whenComplete((res, err) -> {
			if (err != null) {
				lastError = err.getClass().getSimpleName();
				return;
			}
			if (res.statusCode() != 200) {
				lastError = "HTTP " + res.statusCode();
				SayIt.LOGGER.warn("Groq transcription failed: {} {}", res.statusCode(), res.body());
				return;
			}
			lastError = "";
			try {
				JsonObject o = JsonParser.parseString(res.body()).getAsJsonObject();
				String text = o.has("text") ? o.get("text").getAsString().trim() : "";
				if (!text.isEmpty()) {
					to.accept(new Guess(text, -1));
				}
			} catch (RuntimeException e) {
				SayIt.LOGGER.warn("Unreadable Groq reply: {}", e.toString());
			}
		});
	}

	private static void field(ByteArrayOutputStream b, String bound, String name, String value) {
		write(b, "--" + bound + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n");
	}

	private static void write(ByteArrayOutputStream b, String s) {
		b.writeBytes(s.getBytes(StandardCharsets.UTF_8));
	}

	private static byte[] wav(byte[] pcm) {
		ByteBuffer b = ByteBuffer.allocate(44 + pcm.length).order(ByteOrder.LITTLE_ENDIAN);
		b.put("RIFF".getBytes()).putInt(36 + pcm.length).put("WAVE".getBytes());
		b.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
				.putInt(16000).putInt(32000).putShort((short) 2).putShort((short) 16);
		b.put("data".getBytes()).putInt(pcm.length).put(pcm);
		return b.array();
	}
}
