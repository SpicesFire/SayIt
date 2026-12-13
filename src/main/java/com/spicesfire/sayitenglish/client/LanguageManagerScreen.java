package com.spicesfire.sayitenglish.client;

import java.util.List;

import com.spicesfire.sayitenglish.Languages;

import net.minecraft.client.gui.components.Button;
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
 * 1.3.5: Language Manager. Every language with its speech model: how big it is, whether it is on this computer,
 * and Install / Remove. Nothing is downloaded until Install is pressed; Open folder is there for players who put
 * the files in themselves.
 */
public class LanguageManagerScreen extends Screen {
	private static final int W = 400;
	private final Screen previous;
	private final int page;
	private int perPage = 8;
	private String state = "";
	/** Installed or not, per language shown: read from disk when the screen is built, not every frame. */
	private final java.util.Map<String, Boolean> installed = new java.util.HashMap<>();
	private int ticks;

	public LanguageManagerScreen(Screen previous, int page) {
		super(Component.translatable("sayitenglish.manager.title"));
		this.previous = previous;
		this.page = page;
	}

	private List<Languages.Lang> shown() {
		int from = page * perPage;
		return Languages.ALL.subList(Math.min(from, Languages.ALL.size()), Math.min(from + perPage, Languages.ALL.size()));
	}

	private int pages() {
		return (Languages.ALL.size() + perPage - 1) / perPage;
	}

	private int top() {
		return Math.max(36, this.height / 2 - (perPage * 22) / 2 - 8);
	}

	@Override
	protected void init() {
		perPage = Math.max(4, Math.min(10, (this.height - 96) / 22));
		installed.clear();
		for (Languages.Lang l : shown()) {
			installed.put(l.code(), ModelStore.installed(l));
		}
		int x = this.width / 2 - W / 2;
		int y = top();
		for (Languages.Lang l : shown()) {
			Button b;
			if (installed.get(l.code())) {
				b = Button.builder(Component.translatable(ModelStore.removable(l) ? "sayitenglish.manager.remove" : "sayitenglish.manager.in_use"), btn -> {
					ModelStore.remove(l);
					reopen();
				}).bounds(x + W - 76, y, 76, 20).build();
				b.active = ModelStore.removable(l);
			} else {
				b = Button.builder(Component.translatable("sayitenglish.manager.install"), btn -> {
					ModelStore.install(l);
					btn.active = false;
				}).bounds(x + W - 76, y, 76, 20).build();
				Integer p = ModelStore.PROGRESS.get(l.code());
				b.active = p == null || p < 0;
			}
			this.addRenderableWidget(b);
			y += 22;
		}
		int by = Math.min(this.height - 26, top() + perPage * 22 + 8);
		Button prev = this.addRenderableWidget(Button.builder(Component.literal("<"), b -> open(page - 1)).bounds(x, by, 24, 20).build());
		prev.active = page > 0;
		Button next = this.addRenderableWidget(Button.builder(Component.literal(">"), b -> open(page + 1)).bounds(x + 28, by, 24, 20).build());
		next.active = page < pages() - 1;
		this.addRenderableWidget(Button.builder(Component.translatable("sayitenglish.manager.folder"), b -> {
			try {
				java.nio.file.Files.createDirectories(ModelStore.folder());
			} catch (java.io.IOException e) {
				com.spicesfire.sayitenglish.SayIt.LOGGER.warn("Could not make the model folder: {}", e.toString());
			}
			ClientCompat.openLink(ModelStore.folder().toUri().toString());
		}).bounds(x + 58, by, 130, 20).build());
		this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(x + W - 136, by, 136, 20).build());
		state = snapshot();
	}

	/** What the rows show; when it changes (a download finished or failed) the screen is built again. */
	private String snapshot() {
		StringBuilder s = new StringBuilder();
		for (Languages.Lang l : shown()) {
			Integer p = ModelStore.PROGRESS.get(l.code());
			s.append(ModelStore.installed(l) ? 'i' : '-').append(p == null ? "" : p < 0 ? "x" : "d").append(',');
		}
		return s.toString();
	}

	@Override
	public void tick() {
		super.tick();
		// the disk is looked at once a second, not every tick
		if (++ticks % 20 == 0 && !snapshot().equals(state)) {
			reopen();
		}
	}

	private void reopen() {
		open(page);
	}

	private void open(int p) {
		ClientCompat.openScreen(this.minecraft, new LanguageManagerScreen(previous, Math.max(0, Math.min(p, pages() - 1))));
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
		int cx = this.width / 2;
		int x = cx - W / 2;
		int y = top();
		ClientCompat.centered(g, this.font, this.title.getString() + "  (" + (page + 1) + "/" + pages() + ")", cx, y - 30, UiTheme.accent());
		ClientCompat.centered(g, this.font, I18n.get("sayitenglish.manager.hint"), cx, y - 16, 0xFF9A9AAA);
		for (Languages.Lang l : shown()) {
			boolean current = l.code().equals(ChallengeSession.language);
			String name = (current ? "» " : "") + l.selfName() + " · " + I18n.get("sayitenglish.lang." + l.code());
			while (name.length() > 4 && this.font.width(name) > 144) {
				name = name.substring(0, name.length() - 2) + "…";
			}
			ClientCompat.text(g, this.font, name, x, y + 6, current ? 0xFFFFE080 : 0xFFE0E0E8);
			Integer p = ModelStore.PROGRESS.get(l.code());
			boolean in = installed.getOrDefault(l.code(), false);
			int shared = ModelStore.sharedBy(l);
			String status = p != null ? (p < 0 ? I18n.get("sayitenglish.manager.failed") : I18n.get("sayitenglish.manager.downloading", p))
					: (in ? "✔ " + I18n.get("sayitenglish.manager.installed") + " · " : "") + ModelStore.size(l)
							+ (shared > 1 ? " · ×" + shared : "") + (in ? "" : " · " + ModelStore.host(l));
			while (status.length() > 4 && this.font.width(status) > W - 150 - 82) {
				status = status.substring(0, status.length() - 2) + "…";
			}
			int color = p != null && p < 0 ? 0xFFFF6060 : in ? 0xFF70E090 : 0xFF9A9AAA;
			ClientCompat.text(g, this.font, status, x + 150, y + 6, color);
			y += 22;
		}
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
		int cx = this.width / 2;
		UiTheme.panel(g, cx - W / 2 - 8, top() - 38, cx + W / 2 + 8, Math.min(this.height - 2, top() + perPage * 22 + 34));
		UiTheme.line(g, cx - W / 2, cx + W / 2, top() - 4);
	}
}
