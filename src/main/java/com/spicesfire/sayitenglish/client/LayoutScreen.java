package com.spicesfire.sayitenglish.client;

import java.util.Arrays;

import com.spicesfire.sayitenglish.Config;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/**
 * Where the challenge panel and the teacher go: a live preview you can drag with the mouse, or a preset (top left,
 * top middle…). The teacher stays next to the panel, or is dragged to a spot of its own; "next to the panel" locks
 * it back. Saved to config/sayitenglish.json.
 */
public class LayoutScreen extends Screen {
	/** Size of the preview panel (about a word challenge). */
	private static final int PW = 210, PH = 52;
	private static final int PANEL = 0xD0181A26, GOLD = 0xFFFFC94A, GRAY = 0xFFB8B8C8, DIM = 0xFF8A8A9A;
	private final Screen previous;
	private final Config draft = new Config();
	/** 0 nothing, 1 the panel, 2 the teacher. */
	private int dragging;
	private double offX, offY;
	private Button presetButton, teacherButton;

	public LayoutScreen(Screen previous) {
		super(Component.translatable("sayitenglish.layout.title"));
		this.previous = previous;
		Config c = Config.get();
		draft.hudPosition = c.hudPosition;
		draft.hudX = c.hudX;
		draft.hudY = c.hudY;
		draft.teacher = c.teacher;
		draft.teacherFree = c.teacherFree;
		draft.teacherX = c.teacherX;
		draft.teacherY = c.teacherY;
	}

	@Override
	protected void init() {
		int x = this.width / 2 - 150;
		int y = this.height - 52;
		presetButton = Button.builder(presetLabel(), b -> {
			int i = Arrays.asList(Config.HUD_POSITIONS).indexOf(draft.hudPosition);
			draft.hudPosition = Config.HUD_POSITIONS[(i + 1) % Config.HUD_POSITIONS.length];
			b.setMessage(presetLabel());
		}).bounds(x, y, 148, 20).build();
		this.addRenderableWidget(presetButton);
		teacherButton = Button.builder(teacherLabel(), b -> {
			draft.teacherFree = !draft.teacherFree;
			if (draft.teacherFree) {
				// unlocked: it starts where it was, next to the panel
				int[] p = HudLayout.panel(draft, this.width, this.height, PW, PH);
				setTeacherAt(p[0] + PW + 6, p[1] + 2);
			}
			b.setMessage(teacherLabel());
		}).bounds(x + 152, y, 148, 20).build();
		this.addRenderableWidget(teacherButton);
		this.addRenderableWidget(Button.builder(Component.translatable("sayitenglish.settings.save"), b -> {
			Config c = Config.get();
			c.hudPosition = draft.hudPosition;
			c.hudX = draft.hudX;
			c.hudY = draft.hudY;
			c.teacherFree = draft.teacherFree;
			c.teacherX = draft.teacherX;
			c.teacherY = draft.teacherY;
			Config.save(c);
			onClose();
		}).bounds(x, y + 24, 148, 20).build());
		this.addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
				.bounds(x + 152, y + 24, 148, 20).build());
	}

	private Component presetLabel() {
		return Component.translatable("sayitenglish.settings.panel", Component.translatable("sayitenglish.panel." + draft.hudPosition));
	}

	private Component teacherLabel() {
		return Component.translatable(draft.teacherFree ? "sayitenglish.layout.teacher_free" : "sayitenglish.layout.teacher_locked");
	}

	/** Stores where the teacher's face is (top-left corner on this screen) as a fraction of the free room. */
	private void setTeacherAt(double tx, double ty) {
		draft.teacherX = clamp((float) ((tx - 2) / Math.max(1, this.width - Teacher.WIDTH - 4)));
		draft.teacherY = clamp((float) ((ty - 2) / Math.max(1, this.height - Teacher.HEIGHT - 4)));
	}

	private static float clamp(float f) {
		return Math.max(0f, Math.min(1f, f));
	}

	private boolean onPanel(double mx, double my) {
		int[] p = HudLayout.panel(draft, this.width, this.height, PW, PH);
		return mx >= p[0] && mx < p[0] + PW && my >= p[1] && my < p[1] + PH;
	}

	private boolean onTeacher(double mx, double my) {
		int[] p = HudLayout.panel(draft, this.width, this.height, PW, PH);
		int[] t = HudLayout.teacher(draft, this.width, this.height, p[0], p[1], PW);
		return mx >= t[0] - 2 && mx < t[0] + Teacher.WIDTH + 2 && my >= t[1] - 2 && my < t[1] + Teacher.HEIGHT + 2;
	}

	/** Starts dragging what is under the mouse: the teacher first (it is smaller), then the panel. */
	private boolean press(double mx, double my) {
		int[] p = HudLayout.panel(draft, this.width, this.height, PW, PH);
		if (draft.teacher && onTeacher(mx, my)) {
			int[] t = HudLayout.teacher(draft, this.width, this.height, p[0], p[1], PW);
			if (!draft.teacherFree) {
				// grabbing the teacher unlocks it from the panel
				draft.teacherFree = true;
				teacherButton.setMessage(teacherLabel());
			}
			dragging = 2;
			offX = mx - t[0];
			offY = my - t[1];
			return true;
		}
		if (onPanel(mx, my)) {
			dragging = 1;
			offX = mx - p[0];
			offY = my - p[1];
			return true;
		}
		return false;
	}

	/** Follows the mouse while dragging (called every frame). */
	private void follow(int mx, int my) {
		if (dragging == 1) {
			draft.hudPosition = "custom";
			draft.hudX = clamp((float) ((mx - offX) / Math.max(1, this.width - PW)));
			draft.hudY = clamp((float) ((my - offY) / Math.max(1, this.height - PH)));
			presetButton.setMessage(presetLabel());
		} else if (dragging == 2) {
			setTeacherAt(mx - offX, my - offY);
		}
	}

	@Override
	//? if >=1.21.9 {
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		return event.button() == 0 && press(event.x(), event.y());
	}
	//?} else {
	/*public boolean mouseClicked(double mx, double my, int button) {
		if (super.mouseClicked(mx, my, button)) {
			return true;
		}
		return button == 0 && press(mx, my);
	}
	*///?}

	@Override
	//? if >=1.21.9 {
	public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
		dragging = 0;
		return super.mouseReleased(event);
	}
	//?} else {
	/*public boolean mouseReleased(double mx, double my, int button) {
		dragging = 0;
		return super.mouseReleased(mx, my, button);
	}
	*///?}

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
		follow(mouseX, mouseY);
		int cx = this.width / 2;
		ClientCompat.centered(g, this.font, I18n.get("sayitenglish.layout.hint"), cx, this.height - 68, DIM);
		// the preview: a word challenge as it would look
		int[] p = HudLayout.panel(draft, this.width, this.height, PW, PH);
		int x = p[0], y = p[1];
		ClientCompat.fill(g, x, y, x + PW, y + PH, PANEL);
		ClientCompat.fill(g, x, y, x + 2, y + PH, GOLD);
		if (dragging == 1) {
			ClientCompat.fill(g, x, y + PH - 1, x + PW, y + PH, GOLD);
		}
		ItemStack stone = new ItemStack(Items.STONE);
		ClientCompat.item(g, stone, x + 8, y + 14);
		String lang = I18n.get("sayitenglish.lang." + Words.learning().code());
		ClientCompat.text(g, this.font, I18n.get("sayitenglish.hud.say_word", lang), x + 30, y + 5, DIM);
		ClientCompat.push(g, x + 30, y + 16, 1.5f);
		ClientCompat.text(g, this.font, Words.inTarget(stone.getItem()), 0, 0, GOLD);
		ClientCompat.pop(g);
		ClientCompat.text(g, this.font, Words.local(stone.getHoverName()), x + 30, y + 32, GRAY);
		ClientCompat.fill(g, x + 30, y + 44, x + PW - 6, y + 46, GOLD);
		if (draft.teacher) {
			int[] t = HudLayout.teacher(draft, this.width, this.height, x, y, PW);
			Teacher.preview = true;
			try {
				Teacher.draw(g, t[0], t[1]);
			} finally {
				Teacher.preview = false;
			}
		}
	}
}
