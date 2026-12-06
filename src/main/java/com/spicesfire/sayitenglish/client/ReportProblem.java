package com.spicesfire.sayitenglish.client;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.spicesfire.sayitenglish.SayIt;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * 1.3.2, Settings › Advanced › "Report a problem": uploads the game's latest.log to mclo.gs (the log-sharing site the
 * Minecraft community uses; it also hides IP addresses), with the player's name and the computer's user name taken
 * out first, then copies the link so it can be pasted on Discord or GitHub. Runs only when the player presses it.
 */
final class ReportProblem {
	private ReportProblem() {
	}

	static final String DISCORD = "https://discord.gg/TM4pNVUktW";
	private static final int MAX_BYTES = 8_000_000;
	private static volatile boolean busy;

	static void upload() {
		if (busy) {
			return;
		}
		busy = true;
		Minecraft mc = Minecraft.getInstance();
		Path log = mc.gameDirectory.toPath().resolve("logs").resolve("latest.log");
		String player = mc.getUser().getName();
		SayItClient.message(Component.translatable("sayitenglish.report.sending").withStyle(ChatFormatting.GRAY), false);
		Thread t = new Thread(() -> {
			String url = null;
			try {
				byte[] raw = Files.readAllBytes(log);
				String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPLACE)
						.onUnmappableCharacter(CodingErrorAction.REPLACE).decode(java.nio.ByteBuffer.wrap(raw)).toString();
				String home = System.getProperty("user.home", "");
				text = hide(text, home, "<home>");
				text = hide(text, home.replace('\\', '/'), "<home>");
				text = hide(text, player, "<player>");
				text = hide(text, System.getProperty("user.name", ""), "<user>");
				text = tail(text);
				HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
				HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.mclo.gs/1/log"))
						.timeout(Duration.ofSeconds(30))
						.header("Content-Type", "application/x-www-form-urlencoded")
						.POST(HttpRequest.BodyPublishers.ofString("content=" + URLEncoder.encode(text, StandardCharsets.UTF_8)))
						.build();
				HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
				JsonObject o = JsonParser.parseString(res.body()).getAsJsonObject();
				if (o.has("success") && o.get("success").getAsBoolean() && o.has("url")) {
					url = o.get("url").getAsString();
				} else {
					SayIt.LOGGER.warn("mclo.gs did not take the log: {}", res.body());
				}
			} catch (Exception e) {
				SayIt.LOGGER.warn("Could not upload the log: {}", e.toString());
			}
			String link = url;
			mc.execute(() -> {
				busy = false;
				if (link == null) {
					SayItClient.message(Component.translatable("sayitenglish.report.failed").withStyle(ChatFormatting.RED), false);
					return;
				}
				mc.keyboardHandler.setClipboard(link);
				SayItClient.message(Component.translatable("sayitenglish.report.done", link, DISCORD)
						.withStyle(ChatFormatting.GREEN), false);
			});
		}, "sayitenglish-report");
		t.setDaemon(true);
		t.start();
	}

	/** Every occurrence of a name, in any case (at least 3 letters, so "a" or "pc" never eats the log), replaced. */
	private static String hide(String text, String name, String with) {
		if (name == null || name.length() < 3) {
			return text;
		}
		return java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(name), java.util.regex.Pattern.CASE_INSENSITIVE)
				.matcher(text).replaceAll(java.util.regex.Matcher.quoteReplacement(with));
	}

	private static final int MAX_LINES = 20_000;

	/** The end of the log (where the trouble is) within mclo.gs' limits: lines and size. */
	private static String tail(String text) {
		String[] lines = text.split("\n", -1);
		int start = lines.length;
		int bytes = 0;
		for (int i = lines.length - 1; i >= Math.max(0, lines.length - MAX_LINES); i--) {
			bytes += lines[i].getBytes(StandardCharsets.UTF_8).length + 1;
			if (bytes > MAX_BYTES) {
				break;
			}
			start = i;
		}
		return String.join("\n", java.util.Arrays.asList(lines).subList(start, lines.length));
	}
}
