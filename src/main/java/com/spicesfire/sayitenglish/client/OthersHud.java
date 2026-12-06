package com.spicesfire.sayitenglish.client;

import java.util.List;
import java.util.Locale;

import com.spicesfire.sayitenglish.ChallengeManager;
import com.spicesfire.sayitenglish.Config;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/**
 * 1.3.6: on a server, a small list in the corner opposite the challenge panel: what each other player is asked
 * right now ("Alex (DE): Oak Log"), so friends can help each other or race to it. Settings › Display turns it off.
 */
public final class OthersHud {
	private OthersHud() {
	}

	/** "name|language|kind|thing" from the server ({@code Packets.Others}). */
	public static volatile List<String> entries = List.of();
	private static final int MAX = 4;

	//? if >=26.1 {
	static void draw(GuiGraphicsExtractor g, Minecraft mc, Font font) {
	//?} else {
	/*static void draw(GuiGraphics g, Minecraft mc, Font font) {
	*///?}
		List<String> list = entries;
		Config c = Config.get();
		if (list.isEmpty() || !c.showOthers || mc.player == null) {
			return;
		}
		String me = mc.player.getName().getString();
		boolean right = !c.hudPosition.endsWith("right");
		int sw = mc.getWindow().getGuiScaledWidth();
		int y = right || !c.paused ? 4 : 22;
		int shown = 0;
		for (String e : list) {
			String[] p = e.split("\\|", -1);
			if (p.length < 4 || p[0].equals(me)) {
				continue;
			}
			if (shown == MAX) {
				break;
			}
			String head = p[0] + " (" + p[1].toUpperCase(Locale.ROOT) + ")";
			String thing = thing(p[3]);
			String tail = thing.isEmpty() ? I18n.get("sayitenglish.others.speaking") : thing;
			int w = font.width(head + ": " + tail);
			if (w > 180) {
				while (tail.length() > 3 && font.width(head + ": " + tail) > 180) {
					tail = tail.substring(0, tail.length() - 2);
				}
				tail = tail + "…";
				w = font.width(head + ": " + tail);
			}
			int x = right ? sw - w - 8 : 8;
			ClientCompat.fill(g, x - 4, y, x + w + 4, y + 12, 0x90101018);
			ClientCompat.text(g, font, head + ":", x, y + 2, UiTheme.accent());
			ClientCompat.text(g, font, tail, x + font.width(head + ": "), y + 2, 0xFFE0E0E8);
			y += 13;
			shown++;
		}
	}

	/** The thing's name in the player's own game language. */
	private static String thing(String t) {
		int c = t.indexOf(':');
		if (c < 0) {
			return "";
		}
		String kind = t.substring(0, c), id = t.substring(c + 1);
		switch (kind) {
			case "item" -> {
				Item item = ChallengeManager.item(id);
				return item == null ? "" : new ItemStack(item).getHoverName().getString();
			}
			case "entity" -> {
				Identifier rl = Identifier.tryParse(id);
				if (rl == null) {
					return "";
				}
				//? if >=1.21.2 {
				EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(rl);
				//?} else {
				/*EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(rl);
				*///?}
				return type.getDescription().getString();
			}
			case "biome" -> {
				return I18n.get("biome." + id.replace(':', '.'));
			}
			default -> {
				return "";
			}
		}
	}
}
