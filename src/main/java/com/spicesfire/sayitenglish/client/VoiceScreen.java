package com.spicesfire.sayitenglish.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.spicesfire.sayitenglish.Config;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/**
 * Who reads the words aloud (Settings › Reading voice): the built-in Piper voice (natural, offline, the voice is downloaded once), the computer's
 * own voices (one can be picked) or ElevenLabs with the player's own key. "Try" reads a word with the choice.
 */
public class VoiceScreen extends Screen {
	private final Screen previous;
	private final String lang = ChallengeSession.language;
	private String engine;
	private String type = Config.get().voiceType;
	private String voice;
	/** Is the built-in voice of the language here (looked up once, not every frame)? */
	private final boolean voiceReady = Piper.ready(ChallengeSession.language);
	private EditBox keyBox, voiceIdBox;
	private Button voiceButton;
	/** Typed but not saved yet (kept when the engine button rebuilds the screen). */
	private String typedKey, typedVoice;

	public VoiceScreen(Screen previous) {
		super(Component.translatable("sayitenglish.voice.title"));
		this.previous = previous;
		Config c = Config.get();
		engine = c.ttsEngine;
		voice = c.voices.getOrDefault(lang, "");
		Speaker.lastProblem = null;
	}

	@Override
	protected void init() {
		int x = this.width / 2 - 150;
		int y = this.height / 2 - 50;
		this.addRenderableWidget(Button.builder(engineLabel(), b -> {
			int i = Arrays.asList(Config.TTS_ENGINES).indexOf(engine);
			engine = Config.TTS_ENGINES[(i + 1) % Config.TTS_ENGINES.length];
			ClientCompat.openScreen(this.minecraft, keep());
		}).bounds(x, y, 148, 20).build());
		// who speaks: the teacher next to the panel changes with it (a child voice, a child villager)
		this.addRenderableWidget(Button.builder(typeLabel(), b -> {
			int i = Arrays.asList(Config.VOICE_TYPES).indexOf(type);
			type = Config.VOICE_TYPES[(i + 1) % Config.VOICE_TYPES.length];
			b.setMessage(typeLabel());
		}).bounds(x + 152, y, 148, 20).build());

		if (engine.equals("system")) {
			voiceButton = this.addRenderableWidget(Button.builder(voiceLabel(), b -> {
				List<String> all = new ArrayList<>();
				all.add("");
				all.addAll(Speaker.voices(lang));
				voice = all.get((all.indexOf(voice) + 1) % all.size());
				b.setMessage(voiceLabel());
				Speaker.sayWith(Words.voiceSample(), lang, false, voice);
			}).bounds(x, y + 24, 300, 20).build());
			voiceButton.active = false;
			Speaker.loadVoices(lang, () -> voiceButton.active = !Speaker.voices(lang).isEmpty());
		} else if (engine.equals("elevenlabs")) {
			keyBox = new EditBox(this.font, x, y + 24, 300, 20, Component.translatable("sayitenglish.voice.key"));
			keyBox.setMaxLength(200);
			keyBox.setHint(Component.translatable("sayitenglish.voice.key"));
			keyBox.setValue(typedKey != null ? typedKey : Config.get().elevenKey);
			this.addRenderableWidget(keyBox);
			voiceIdBox = new EditBox(this.font, x, y + 48, 300, 20, Component.translatable("sayitenglish.voice.id"));
			voiceIdBox.setMaxLength(64);
			voiceIdBox.setHint(Component.translatable("sayitenglish.voice.id"));
			voiceIdBox.setValue(typedVoice != null ? typedVoice : Config.get().elevenVoice);
			this.addRenderableWidget(voiceIdBox);
		}

		int by = y + 96;
		this.addRenderableWidget(Button.builder(Component.translatable("sayitenglish.voice.try"), b -> {
			Config saved = snapshot();
			apply(Config.get());
			Speaker.say(Words.voiceSample(), lang);
			restoreLater(saved);
		}).bounds(x, by - 24, 300, 20).build());
		this.addRenderableWidget(Button.builder(Component.translatable("sayitenglish.settings.save"), b -> {
			save();
		}).bounds(x, by, 148, 20).build());
		this.addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose()).bounds(x + 152, by, 148, 20).build());
	}

	private void save() {
		store();
		onClose();
	}

	/** Saves the choice (and asks for / gets the built-in voice when chosen). */
	private void store() {
		Config c = Config.get();
		apply(c);
		Config.save(c);
		if (c.ttsEngine.equals("piper")) {
			Piper.prepare(lang);
		}
	}

	/** The same screen again (another engine shows other fields), keeping what was typed. */
	private VoiceScreen keep() {
		VoiceScreen s = new VoiceScreen(previous);
		s.engine = engine;
		s.voice = voice;
		s.type = type;
		s.typedKey = keyBox != null ? keyBox.getValue() : typedKey;
		s.typedVoice = voiceIdBox != null ? voiceIdBox.getValue() : typedVoice;
		return s;
	}

	private void apply(Config c) {
		c.ttsEngine = engine;
		c.voiceType = type;
		if (voice.isEmpty()) {
			c.voices.remove(lang);
		} else {
			c.voices.put(lang, voice);
		}
		if (keyBox != null) {
			c.elevenKey = keyBox.getValue().trim();
			c.elevenVoice = voiceIdBox.getValue().trim();
		}
	}

	private static Config snapshot() {
		Config c = Config.get(), s = new Config();
		s.ttsEngine = c.ttsEngine;
		s.voiceType = c.voiceType;
		s.voices = new java.util.HashMap<>(c.voices);
		s.elevenKey = c.elevenKey;
		s.elevenVoice = c.elevenVoice;
		return s;
	}

	/** "Try" uses the choice for one word only: the saved one comes back once the word started. */
	private void restoreLater(Config saved) {
		Thread t = new Thread(() -> {
			try {
				Thread.sleep(400);
			} catch (InterruptedException ignored) {
			}
			this.minecraft.execute(() -> {
				Config c = Config.get();
				c.ttsEngine = saved.ttsEngine;
				c.voiceType = saved.voiceType;
				c.voices = saved.voices;
				c.elevenKey = saved.elevenKey;
				c.elevenVoice = saved.elevenVoice;
			});
		}, "sayitenglish-voice-try");
		t.setDaemon(true);
		t.start();
	}

	private Component typeLabel() {
		return Component.translatable("sayitenglish.voice.type", Component.translatable("sayitenglish.voice.type." + type));
	}

	private Component engineLabel() {
		return Component.translatable("sayitenglish.voice.engine", Component.translatable("sayitenglish.voice.engine." + engine));
	}

	private Component voiceLabel() {
		Component name = voice.isEmpty() ? Component.translatable("sayitenglish.settings.voice.default")
				: Component.literal(voice.length() > 34 ? voice.substring(0, 33) + "…" : voice);
		return Component.translatable("sayitenglish.settings.voice", name);
	}

	/** The line under the engine button: what this choice means for the learned language. */
	private String hint() {
		return switch (engine) {
			case "piper" -> Piper.supports(lang) ? I18n.get(voiceReady ? "sayitenglish.voice.hint.builtin_ready" : "sayitenglish.voice.hint.builtin", Piper.size(lang))
					: I18n.get("sayitenglish.voice.hint.piper_none");
			case "elevenlabs" -> I18n.get("sayitenglish.voice.hint.elevenlabs");
			default -> I18n.get("sayitenglish.voice.hint.system");
		};
	}

	@Override
	public void onClose() {
		ClientCompat.openScreen(this.minecraft, previous);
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
		drawFrame(g);
		super.render(g, mouseX, mouseY, partialTick);
	*///?}
		int cx = this.width / 2, y = this.height / 2 - 50;
		ClientCompat.centered(g, this.font, this.title.getString(), cx, y - 40, UiTheme.accent());
		// the hint is wrapped to the panel (a long translation must not run past its edges)
		List<String> hint = wrap(hint(), 2);
		for (int line = 0; line < hint.size(); line++) {
			ClientCompat.centered(g, this.font, hint.get(line), cx, (hint.size() > 1 ? y - 28 : y - 22) + 11 * line, 0xFF9A9AAA);
		}
		// 1.3.7: why "Try" stayed silent (the chat message is hidden behind this screen), inside the grown panel
		List<String> problem = problemLines();
		for (int line = 0; line < problem.size(); line++) {
			ClientCompat.centered(g, this.font, problem.get(line), cx, y + 126 + 11 * line, 0xFFFF8A80);
		}
	}

	private List<String> problemLines() {
		Component problem = Speaker.lastProblem;
		return problem == null ? List.of() : wrap(problem.getString(), 4);
	}

	/** Splits a text into lines that fit the panel (300 wide), at most this many. */
	private List<String> wrap(String text, int most) {
		List<String> lines = new ArrayList<>();
		String rest = text.trim();
		while (!rest.isEmpty() && lines.size() < most) {
			String part = this.font.plainSubstrByWidth(rest, 300);
			int cut = part.length() < rest.length() && part.lastIndexOf(' ') > 0 ? part.lastIndexOf(' ') : part.length();
			lines.add(rest.substring(0, cut).trim());
			rest = rest.substring(cut).trim();
		}
		return lines;
	}

	// 1.3.6: the themed panel, drawn with the background so the buttons stay on top of it
	//? if >=26.4 {
	/*@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		super.extractBackground(g);
		drawFrame(g);
	}

	private void drawFrame(GuiGraphicsExtractor g) {
	*///?} elif >=26.1 {
	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractBackground(g, mouseX, mouseY, partialTick);
		drawFrame(g);
	}

	private void drawFrame(GuiGraphicsExtractor g) {
	//?} elif >=1.20.2 {
	/*@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(g, mouseX, mouseY, partialTick);
		drawFrame(g);
	}

	private void drawFrame(GuiGraphics g) {
	*///?} else {
	/*private void drawFrame(GuiGraphics g) {
	*///?}
		int cx = this.width / 2, y = this.height / 2 - 50;
		int lines = problemLines().size();
		UiTheme.panel(g, cx - 158, y - 48, cx + 158, y + 124 + (lines > 0 ? 11 * lines + 4 : 0));
	}
}
