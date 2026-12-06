package com.spicesfire.sayitenglish.client;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.spicesfire.sayitenglish.Config;
import com.spicesfire.sayitenglish.SayIt;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/**
 * 1.3.5: once per game, SayIt reads the list of releases on its website (a small JSON file) and says in chat when a
 * newer version is out, with a link to the download page. Nothing is downloaded or installed; Settings › Advanced
 * turns it off.
 */
final class UpdateNotice {
	private UpdateNotice() {
	}

	static final String FEED = "https://spicesfire.com/sayit/updates.json";
	static final String PAGE = "https://spicesfire.com/sayit/#download";
	private static boolean checked;

	/** This jar's version, written into it when it was built (templates/common). */
	static String version() {
		try (InputStream in = UpdateNotice.class.getResourceAsStream("/assets/sayitenglish/version.txt")) {
			return in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
		} catch (Exception e) {
			return "";
		}
	}

	/** Called once a world is joined; the check itself runs in the background. */
	static void check() {
		if (checked || !Config.get().updateNotice) {
			return;
		}
		checked = true;
		String mine = version();
		if (mine.isEmpty() || mine.contains("$")) {
			return; // a development build
		}
		Thread t = new Thread(() -> {
			try {
				HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
				HttpResponse<String> res = http.send(HttpRequest.newBuilder(URI.create(FEED)).timeout(Duration.ofSeconds(8))
						.header("User-Agent", "SayIt/" + mine).GET().build(), HttpResponse.BodyHandlers.ofString());
				if (res.statusCode() != 200) {
					return;
				}
				JsonArray all = JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonArray("updates");
				JsonObject last = all.get(all.size() - 1).getAsJsonObject();
				String newest = last.get("version").getAsString();
				if (newer(newest, mine)) {
					String title = last.has("title") ? last.get("title").getAsString() : "";
					Minecraft.getInstance().execute(() -> SayItClient.message(Component.translatable("sayitenglish.update.available", newest, title)
							.append(" ").append(Component.translatable("sayitenglish.update.link").withStyle(link())), false));
				}
			} catch (Exception e) {
				SayIt.LOGGER.debug("Update check skipped: {}", e.toString());
			}
		}, "sayitenglish-update-check");
		t.setDaemon(true);
		t.start();
	}

	private static Style link() {
		//? if >=1.21.5 {
		ClickEvent open = new ClickEvent.OpenUrl(URI.create(PAGE));
		//?} else {
		/*ClickEvent open = new ClickEvent(ClickEvent.Action.OPEN_URL, PAGE);
		*///?}
		return Style.EMPTY.withClickEvent(open).withUnderlined(true).withColor(ChatFormatting.AQUA);
	}

	/** Is version a newer than b? Numbers compared part by part (1.3.10 is newer than 1.3.9). */
	static boolean newer(String a, String b) {
		String[] x = a.split("[^0-9]+"), y = b.split("[^0-9]+");
		for (int i = 0; i < Math.max(x.length, y.length); i++) {
			int p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
			if (p != q) {
				return p > q;
			}
		}
		return false;
	}

	private static int num(String s) {
		try {
			return Integer.parseInt(s.replaceAll("\\D", ""));
		} catch (NumberFormatException e) {
			return 0;
		}
	}
}
