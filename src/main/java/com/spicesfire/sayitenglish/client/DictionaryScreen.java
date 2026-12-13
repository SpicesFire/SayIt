package com.spicesfire.sayitenglish.client;

import java.util.HashMap;
import java.util.Map;

import com.spicesfire.sayitenglish.Packets;
import com.spicesfire.sayitenglish.platform.ClientPlatform;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/**
 * The Pocket Dictionary: every word you have unlocked, in English and in your language, with your best
 * score. "Practice" asks one of them again for a little XP.
 */
public class DictionaryScreen extends Screen {
	private static int lastSaid = -1;
	/** The word clicked last (items only): "Practice" asks that one until it is said right. */
	private static String picked;
	private static long lastSaidAt;
	private static final int ROW = 20, PANEL_W = 300;
	private int scroll;
	/** The bestiary: the creatures named so far instead of the items. */
	private static boolean creatures;

	/**
	 * Themed groups of the items page: all, food, tools and armour, blocks, everything else, and (1.3.1) the mistake
	 * book: the words missed lately, the most missed first.
	 */
	private static final String[] GROUPS = {"all", "food", "tools", "blocks", "other", "missed"};
	private static final int MISSED = 5;
	private static final String[] GEAR = {"pickaxe", "_axe", "shovel", "_hoe", "sword", "bow", "crossbow", "trident", "mace",
			"shield", "shears", "fishing_rod", "helmet", "chestplate", "leggings", "boots", "flint_and_steel", "brush", "spyglass"};
	private static int group;
	/** How many items each group has in the game (the "learned / total" of the group button). */
	private static int[] totals;

	/** The group of an item id (1..4), or 4 when it cannot be read. */
	static int groupOf(String id) {
		net.minecraft.world.item.Item item = com.spicesfire.sayitenglish.ChallengeManager.item(id);
		if (item == null) {
			return 4;
		}
		if (com.spicesfire.sayitenglish.Compat.edible(item)) {
			return 1;
		}
		String path = id.substring(id.indexOf(':') + 1);
		for (String g : GEAR) {
			if (path.endsWith(g) || path.equals(g.replace("_", ""))) {
				return 2;
			}
		}
		return item instanceof net.minecraft.world.item.BlockItem ? 3 : 4;
	}

	private static int[] totals() {
		if (totals == null) {
			int[] t = new int[GROUPS.length];
			for (net.minecraft.world.item.Item item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
				String id = com.spicesfire.sayitenglish.ChallengeManager.itemId(item);
				if (id.equals("minecraft:air")) {
					continue;
				}
				t[0]++;
				t[groupOf(id)]++;
			}
			totals = t;
		}
		return totals;
	}

	/** What the list shows: learned items (of the chosen group), or named creatures (translation keys). */
	private static java.util.List<String> list() {
		if (creatures) {
			return ChallengeSession.mobs;
		}
		if (group == 0) {
			return ChallengeSession.words;
		}
		if (group == MISSED) {
			return Mistakes.list(ChallengeSession.language);
		}
		if (filtered == null || filteredGroup != group || filteredSrc != ChallengeSession.words
				|| filteredFrom != ChallengeSession.words.size()) {
			filtered = ChallengeSession.words.stream().filter(id -> groupOf(id) == group).toList();
			filteredGroup = group;
			filteredFrom = ChallengeSession.words.size();
			filteredSrc = ChallengeSession.words;
		}
		return filtered;
	}

	private static java.util.List<String> filtered;
	private static int filteredGroup = -1, filteredFrom = -1;
	private static java.util.List<String> filteredSrc;

	private static Component groupLabel() {
		if (group == MISSED) {
			return Component.translatable("sayitenglish.group.missed").append(" " + list().size());
		}
		int learned = group == 0 ? ChallengeSession.words.size() : list().size();
		return Component.translatable("sayitenglish.group." + GROUPS[group]).append(" " + learned + "/" + totals()[group]);
	}

	/** A creature's entity type from its name key ("entity.minecraft.cow" → minecraft:cow), for its spawn egg. */
	private static String typeOf(String key) {
		String[] p = key.split("\\.");
		if (key.contains(".species.") && p.length >= 3) {
			return p[0] + ":" + p[2];
		}
		return p.length >= 3 ? p[1] + ":" + p[2] : key;
	}

	private Words.Prompt prompt(String id) {
		return cache.computeIfAbsent((creatures ? "mob|" : "") + id, k -> creatures ? Words.mob(id, typeOf(id)) : Words.word(id));
	}
	private final Map<String, Words.Prompt> cache = new HashMap<>();
	/** Pinyin / Latin reading per word ("" for Latin-script languages). */
	private final Map<String, String> readings = new HashMap<>();

	public DictionaryScreen() {
		super(Component.translatable("sayitenglish.dictionary.title"));
	}

	private int rows() {
		return Math.max(3, (this.height - 128) / ROW);
	}

	@Override
	protected void init() {
		int x = this.width / 2 - PANEL_W / 2;
		int y = this.height - 30;
		// a picked word (clicked in the list) is practised until it is said right; none picked = a random one
		this.addRenderableWidget(Button.builder(Component.translatable("sayitenglish.dictionary.practice"), b -> {
			ClientPlatform.I.sendToServer(new Packets.Practice(0, creatures || picked == null ? "" : picked));
			onClose();
		}).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("sayitenglish.dictionary.practice_tip")))
				.bounds(x, y, 72, 20).build());
		// items ⇄ creatures (the bestiary)
		this.addRenderableWidget(Button.builder(Component.translatable(creatures ? "sayitenglish.dictionary.items"
				: "sayitenglish.dictionary.creatures"), b -> {
			creatures = !creatures;
			scroll = 0;
			this.clearWidgets();
			this.init();
		}).bounds(x + 76, y, 72, 20).build());
		this.addRenderableWidget(Button.builder(Component.translatable("sayitenglish.dictionary.settings"),
				b -> ClientCompat.openScreen(this.minecraft, new SettingsScreen(this))).bounds(x + 152, y, 72, 20).build());
		this.addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
				.bounds(x + 228, y, 72, 20).build());
		// themed groups: one button that steps through All / Food / Tools & armour / Blocks / Other
		if (!creatures) {
			this.addRenderableWidget(Button.builder(groupLabel(), b -> {
				group = (group + 1) % GROUPS.length;
				scroll = 0;
				this.clearWidgets();
				this.init();
			}).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("sayitenglish.group.tip")))
					.bounds(x, 8, 100, 16).build());
		}
		// 1.3.6: a few lines of grammar for the learned language (Learn or Die has grammar notes in its dictionary)
		this.addRenderableWidget(Button.builder(Component.translatable("sayitenglish.grammar.button"), b -> {
			String code = Words.learning().code();
			String name = net.minecraft.client.resources.language.I18n.get("sayitenglish.lang." + code);
			ClientCompat.openScreen(this.minecraft, new AskScreen(Component.translatable("sayitenglish.grammar.title", name),
					net.minecraft.client.resources.language.I18n.get("sayitenglish.grammar." + code),
					java.util.List.of(new AskScreen.Choice(Component.translatable("gui.done"), () -> ClientCompat.openScreen(this.minecraft, this)))));
		}).bounds(this.width / 2 - 50, this.height - 54, 100, 18).build());
		// all learned words (and named creatures) as an Anki deck: a tab-separated file Anki imports as it is
		this.addRenderableWidget(Button.builder(Component.translatable("sayitenglish.dictionary.export").append(" ⤓"), b -> exportAnki())
				.tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("sayitenglish.dictionary.export_tip")))
				.bounds(x + PANEL_W - 76, 8, 76, 16).build());
	}

	@Override
	//? if >=1.20.2 {
	public boolean mouseScrolled(double mx, double my, double dx, double dy) {
	//?} else {
	/*public boolean mouseScrolled(double mx, double my, double dy) {
	*///?}
		int max = Math.max(0, list().size() - rows());
		scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(dy)));
		return true;
	}

	/** A click on a word reads it aloud. */
	@Override
	//? if >=1.21.9 {
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
	//?} else {
	/*public boolean mouseClicked(double mx, double my, int button) {
		if (super.mouseClicked(mx, my, button)) {
			return true;
		}
	*///?}
		int x = this.width / 2 - PANEL_W / 2;
		int top = 64;
		if (mx >= x && mx <= x + PANEL_W && my >= top && my < top + rows() * ROW) {
			int idx = scroll + (int) ((my - top) / ROW);
			if (idx >= 0 && idx < list().size()) {
				Words.Prompt p = prompt(list().get(idx));
				// the same word again within 3 seconds: read slowly
				long now = System.currentTimeMillis();
				boolean slow = idx == lastSaid && now - lastSaidAt < 3000;
				lastSaid = slow ? -1 : idx;
				if (!creatures) {
					picked = list().get(idx);
				}
				lastSaidAt = now;
				Speaker.say(p.target(), ChallengeSession.language, slow);
				return true;
			}
		}
		return false;
	}

	/**
	 * Writes config/sayitenglish/export/sayit-<language>-<date>.txt: one card per learned word and named creature,
	 * front = the word in the language being learned, then its reading, back = the player's own word. Anki reads the
	 * header lines and imports it with File › Import.
	 */
	private void exportAnki() {
		String lang = ChallengeSession.language;
		StringBuilder b = new StringBuilder("#separator:tab\n#html:false\n#columns:Front\tReading\tBack\n#tags column:4\n");
		int n = 0;
		for (String id : ChallengeSession.words) {
			n += card(b, Words.word(id), "sayit item");
		}
		for (String key : ChallengeSession.mobs) {
			n += card(b, Words.mob(key, typeOf(key)), "sayit creature");
		}
		try {
			java.nio.file.Path dir = com.spicesfire.sayitenglish.platform.Platform.I.configDir()
					.resolve(com.spicesfire.sayitenglish.SayIt.MOD_ID).resolve("export");
			java.nio.file.Files.createDirectories(dir);
			java.nio.file.Path file = dir.resolve("sayit-" + lang + "-" + java.time.LocalDate.now() + ".txt");
			java.nio.file.Files.writeString(file, b.toString(), java.nio.charset.StandardCharsets.UTF_8);
			SayItClient.message(Component.translatable("sayitenglish.dictionary.exported", n, file.toAbsolutePath().toString())
					.withStyle(net.minecraft.ChatFormatting.GREEN), false);
		} catch (java.io.IOException e) {
			SayItClient.message(Component.literal("Export failed: " + e.getMessage()), false);
		}
		onClose();
	}

	/** One tab-separated card line; tabs and line breaks inside a field become spaces. */
	private static int card(StringBuilder b, Words.Prompt p, String tag) {
		String front = clean(p.target());
		if (front.isBlank()) {
			return 0;
		}
		String reading = Romanizer.of(p.target(), ChallengeSession.language);
		b.append(front).append('\t').append(reading == null ? "" : clean(reading)).append('\t')
				.append(clean(p.nativeText())).append('\t').append(tag).append('\n');
		return 1;
	}

	private static String clean(String s) {
		return s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		ClientCompat.openScreen(this.minecraft, null);
	}

	@Override
	//? if >=26.4 {
	/*public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
		int mouseX = g.mouseX(), mouseY = g.mouseY();
		float partialTick = g.partialTicks();
	*///?} elif >=26.1 {
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(g, mouseX, mouseY, partialTick);
	//?} elif >=1.20.2 {
	/*public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
	*///?} else {
	/*public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		this.renderBackground(g);
		super.render(g, mouseX, mouseY, partialTick);
	*///?}
		int cx = this.width / 2;
		int x = cx - PANEL_W / 2;
		ClientCompat.centered(g, this.font, this.title.getString(), cx, 14, 0xFFFFC94A);
		ClientCompat.centered(g, this.font, I18n.get("sayitenglish.dictionary.stats", ChallengeSession.words.size(),
				ChallengeSession.sentences, ChallengeSession.lost), cx, 28, 0xFFB8B8C8);
		// the spaced review at a glance: mastered words, words due now, the daily streak
		long now = System.currentTimeMillis();
		int mastered = 0, dueNow = 0;
		for (long d : ChallengeSession.due) {
			if (d < 0) {
				mastered++;
			} else if (d > 0 && d <= now) {
				dueNow++;
			}
		}
		ClientCompat.centered(g, this.font, I18n.get("sayitenglish.dictionary.progress", mastered, dueNow,
				ChallengeSession.streak), cx, 40, 0xFF8FD3FF);
		// today's goals, green once each is done
		var goals = ChallengeSession.goals;
		if (goals.get(0) >= 0 && !creatures) {
			int[] need = {com.spicesfire.sayitenglish.ChallengeManager.GOAL_WORDS, com.spicesfire.sayitenglish.ChallengeManager.GOAL_EXTRAS,
					com.spicesfire.sayitenglish.ChallengeManager.GOAL_REVIEWS};
			boolean all = true;
			for (int i = 0; i < 3; i++) {
				all &= goals.get(i) >= need[i];
			}
			String line = I18n.get("sayitenglish.dictionary.goals", Math.min(goals.get(0), need[0]), need[0],
					Math.min(goals.get(1), need[1]), need[1], Math.min(goals.get(2), need[2]), need[2]);
			ClientCompat.centered(g, this.font, line, cx, 50, all ? 0xFF5BE37D : 0xFFB8B8C8);
		}
		int top = 64;
		ClientCompat.fill(g, x - 4, top - 4, x + PANEL_W + 4, top + rows() * ROW + 2, 0xB0101018);
		if (creatures) {
			ClientCompat.centered(g, this.font, I18n.get("sayitenglish.dictionary.creature_count", list().size()), cx, top - 12, 0xFFFFC94A);
		}
		if (list().isEmpty()) {
			ClientCompat.centered(g, this.font, I18n.get(creatures ? "sayitenglish.dictionary.no_creatures"
					: "sayitenglish.dictionary.empty"), cx, top + 20, 0xFF8A8A9A);
			return;
		}
		boolean sameLanguage = Words.gameIsTarget();
		for (int i = 0; i < rows(); i++) {
			int idx = scroll + i;
			if (idx >= list().size()) {
				break;
			}
			String id = list().get(idx);
			Words.Prompt p = prompt(id);
			int y = top + i * ROW;
			if (!creatures && id.equals(picked)) {
				ClientCompat.fill(g, x - 2, y - 2, x + PANEL_W + 2, y + ROW - 2, 0x40FFC845); // the picked word
			}
			if (!p.icon().isEmpty()) {
				ClientCompat.item(g, p.icon(), x, y);
			}
			String reading = readings.get(id);
			if (reading == null) {
				// not cached while missing: Japanese kanji get their reading once the dictionary has loaded
				reading = Romanizer.of(p.target(), Words.learning().code());
				if (reading != null) {
					readings.put(id, reading);
				} else {
					reading = "";
				}
			}
			if (reading.isEmpty()) {
				ClientCompat.text(g, this.font, p.target(), x + 22, y + 4, 0xFFFFFFFF);
			} else {
				// word on top, how it is read just under it
				ClientCompat.text(g, this.font, p.target(), x + 22, y, 0xFFFFFFFF);
				ClientCompat.push(g, x + 22, y + 10, 0.75f);
				ClientCompat.text(g, this.font, reading, 0, 0, 0xFF8FD3FF);
				ClientCompat.pop(g);
			}
			if (!sameLanguage) {
				ClientCompat.text(g, this.font, p.nativeText(), x + 150, y, 0xFF9A9AAA);
			}
			if (creatures) {
				continue; // creatures have no reviews or scores
			}
			if (group == MISSED) {
				String m = I18n.get("sayitenglish.dictionary.missed_n", Mistakes.count(ChallengeSession.language, id));
				ClientCompat.text(g, this.font, m, x + PANEL_W - this.font.width(m), y, 0xFFFF8A5A);
			}
			// the word's place in the synced lists (a group shows only some of them, so not the row number);
			// a missed word that was never learned has none
			int wi = ChallengeSession.words.indexOf(id);
			if (wi < 0) {
				continue;
			}
			// when the word comes back for a review
			long d = wi < ChallengeSession.due.size() ? ChallengeSession.due.get(wi) : 0L;
			String when = d < 0 ? I18n.get("sayitenglish.dictionary.mastered")
					: d == 0 ? "" : d <= now ? I18n.get("sayitenglish.dictionary.due_now")
					: I18n.get("sayitenglish.dictionary.due_in", Math.max(1, (d - now + 86_399_999L) / 86_400_000L));
			if (!when.isEmpty()) {
				ClientCompat.push(g, x + 150, y + 10, 0.75f);
				ClientCompat.text(g, this.font, when, 0, 0, d < 0 ? 0xFFFFC94A : d <= now ? 0xFF5BE37D : 0xFF7A7A8A);
				ClientCompat.pop(g);
			}
			if (group != MISSED && wi < ChallengeSession.scores.size()) {
				int score = ChallengeSession.scores.get(wi);
				String s = score + "%";
				ClientCompat.text(g, this.font, s, x + PANEL_W - this.font.width(s), y,
						score >= 90 ? 0xFF5BE37D : score >= 75 ? 0xFFFFC94A : 0xFFFF8A5A);
			}
			// how well it is known: New, Familiar, Known, Master
			int level = ChallengeSession.mastery(id);
			if (level >= 0) {
				String badge = (level == 3 ? "★ " : "") + I18n.get("sayitenglish.mastery." + level);
				int[] colors = {0xFF9A9AAA, 0xFF7CB8FF, 0xFF5BE37D, 0xFFFFC94A};
				ClientCompat.push(g, x + PANEL_W - this.font.width(badge) * 0.75f, y + 10, 0.75f);
				ClientCompat.text(g, this.font, badge, 0, 0, colors[level]);
				ClientCompat.pop(g);
			}
		}
	}
}
