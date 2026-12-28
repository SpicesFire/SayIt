package com.spicesfire.sayitenglish.client;

import com.spicesfire.sayitenglish.Languages;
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
 * "Which language do you want to learn?" — shown on the first join (nothing is asked before a choice) and from
 * the settings. Each button shows the language in itself and, under it, in the player's own language.
 */
public class LanguageScreen extends Screen {
	private final Screen previous;

	public LanguageScreen(Screen previous) {
		super(Component.translatable("sayitenglish.language.title"));
		this.previous = previous;
	}

	@Override
	protected void init() {
		int n = Languages.ALL.size();
		// 1.3.5: 32 languages (33 since 1.3.13): four columns where the window is wide enough, otherwise three shorter rows
		int cols = n > 27 && this.width >= 440 ? 4 : n > 12 ? 3 : 2;
		int h = n > 27 && cols == 3 ? 18 : 20, gap = n > 18 ? 2 : n > 15 ? 4 : 6;
		// narrower buttons on small screens (GUI scale 5 on a Mac is only ~409 wide): a button that reaches past
		// the edge crashes 26.3, whose text clipping must stay inside the window
		int w = Math.max(60, Math.min(140, (this.width - 8 - (cols - 1) * gap) / cols));
		int x0 = this.width / 2 - (cols * w + (cols - 1) * gap) / 2;
		int rows = (n + cols - 1) / cols;
		// 1.3.13: the default 854x480 window (427x240 at GUI scale 2) had 11 rows of three and no room for the
		// cancel button: four narrower columns when three do not fit in height, then shorter buttons
		int room = this.height - (previous != null ? 34 : 4) - 4;
		if (rows * (h + gap) > room && cols == 3 && n > 12 && this.width >= 4 * 60 + 8 + 3 * gap) {
			cols = 4;
			w = Math.max(60, Math.min(140, (this.width - 8 - (cols - 1) * gap) / cols));
			x0 = this.width / 2 - (cols * w + (cols - 1) * gap) / 2;
			rows = (n + cols - 1) / cols;
		}
		if (rows * (h + gap) > room) {
			h = Math.max(14, room / rows - gap);
		}
		// keep the grid (and the cancel button under it) inside short windows too
		int y0 = Math.max(4, Math.min(top(), this.height - rows * (h + gap) - (previous != null ? 34 : 4)));
		gridY = y0;
		for (int i = 0; i < Languages.ALL.size(); i++) {
			Languages.Lang l = Languages.ALL.get(i);
			int x = x0 + (i % cols) * (w + gap);
			int y = y0 + (i / cols) * (h + gap);
			String label = l.selfName() + "  ·  " + I18n.get("sayitenglish.lang." + l.code());
			if (this.font.width(label) > w - 12) {
				// 1.3.5: narrow buttons (four columns): the shorter "own name · name", or the language's own name only
				label = l.selfName() + " · " + I18n.get("sayitenglish.lang." + l.code());
				if (this.font.width(label) > w - 12) {
					// still too wide: the name in the player's own language, or the language's own name
					String mine = I18n.get("sayitenglish.lang." + l.code());
					label = this.font.width(mine) <= w - 12 ? mine : l.selfName();
				}
			}
			Button b = Button.builder(Component.literal(l.code().equals(ChallengeSession.language) && previous != null
					? "» " + label + " «" : label), btn -> choose(l)).bounds(x, y, w, h).build();
			this.addRenderableWidget(b);
		}
		if (previous != null) {
			this.addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
					.bounds(this.width / 2 - 75, y0 + (Languages.ALL.size() + cols - 1) / cols * (h + gap) + 10, 150, 20).build());
		}
	}

	/** Top of the button grid: higher once there are six or seven rows. */
	/** Where init() put the grid; the title sits above it. */
	private int gridY = 48;

	private int top() {
		return Math.max(50, this.height / 2 - (Languages.ALL.size() > 27 ? 96 : Languages.ALL.size() > 18 ? 84 : Languages.ALL.size() > 15 ? 62 : 52));
	}

	private void choose(Languages.Lang l) {
		ChallengeSession.language = l.code();
		ChallengeSession.askLanguage = false;
		ChallengeSession.stop();
		Words.forget();
		com.spicesfire.sayitenglish.Config cfg = com.spicesfire.sayitenglish.Config.get();
		// 1.3.2: a new player is first asked whether there is a microphone at all; nothing is downloaded before that
		boolean askMic = previous == null && !cfg.micAsked && !cfg.guideSeen;
		if (!askMic) {
			SpeechEngine.forConfig(cfg.engine, l.code()).prepare(l.code());
		}
		if (previous == null) {
			// first join: the next step is picking the microphone (with its live level test), so nobody has to
			// find the setting on their own before the first item is asked
			// the server starts asking only when the language arrives, so it is sent once the microphone step is
			// done too: nothing is asked (or lost) while the player is still setting up
			Runnable micTest = () -> ClientCompat.openScreen(this.minecraft, new MicrophoneScreen(null,
					cfg.microphone, d -> {
					}) {
				@Override
				public void onClose() {
					super.onClose();
					ClientPlatform.I.sendToServer(new Packets.ChooseLanguage(l.code()));
				}
			});
			if (askMic) {
				ClientCompat.openScreen(this.minecraft, new MicAskScreen(hasMic -> {
					cfg.micAsked = true;
					if (!hasMic) {
						cfg.engine = "typing"; // answers are typed; no speech model is downloaded
					}
					com.spicesfire.sayitenglish.Config.save(cfg);
					if (hasMic) {
						SpeechEngine.forConfig(cfg.engine, l.code()).prepare(l.code());
						micTest.run();
					} else {
						ClientPlatform.I.sendToServer(new Packets.ChooseLanguage(l.code()));
						ClientCompat.openScreen(this.minecraft, null);
					}
				}));
			} else {
				micTest.run();
			}
		} else {
			ClientPlatform.I.sendToServer(new Packets.ChooseLanguage(l.code()));
			onClose();
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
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
		super.render(g, mouseX, mouseY, partialTick);
	*///?}
		int cx = this.width / 2, y0 = gridY;
		ClientCompat.push(g, cx, y0 - 44, 1.5f);
		ClientCompat.centered(g, this.font, this.title.getString(), 0, 0, 0xFFFFC94A);
		ClientCompat.pop(g);
		ClientCompat.centered(g, this.font, I18n.get("sayitenglish.language.hint"), cx, y0 - 22, 0xFF9A9AAA);
	}
}
