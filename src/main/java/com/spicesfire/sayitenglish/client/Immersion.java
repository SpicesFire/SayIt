package com.spicesfire.sayitenglish.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.spicesfire.sayitenglish.ChallengeManager;
import com.spicesfire.sayitenglish.Config;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Immersion mode: the game's language with the names of the learned items and blocks taken from the learned
 * language. Wherever the game shows such a name (inventory, tooltips, chat, advancements, the recipe book) it is
 * in the language being learned; everything not learned yet stays in the player's own language, so the game
 * slowly turns into the new language as words are learned.
 *
 * <p>It wraps whatever language the game loaded and is put in place with {@link Language#inject}, checked once a
 * second: a language reload puts the plain one back and it is simply wrapped again. A new wrapper is made when the
 * learned words change, so cached texts are worked out again.
 */
public final class Immersion extends Language {
	private final Language base;
	private final Map<String, String> names;
	private final String signature;

	private Immersion(Language base, Map<String, String> names, String signature) {
		this.base = base;
		this.names = names;
		this.signature = signature;
	}

	/** 1.3.7: the layer taken away while the "own language" key is held (put back when it is let go). */
	private static Immersion peeked;

	/**
	 * 1.3.7: while the key is held every name is in the player's own language (to check a word). The plain language
	 * is put in place, not a flag, so the game works its cached texts out again. The key is read from the keyboard
	 * itself, because key bindings do not see keys while the inventory or another screen is open. Game thread.
	 */
	public static void peek(net.minecraft.client.KeyMapping key) {
		boolean down = key != null && held(key);
		Language now = Language.getInstance();
		if (down && peeked == null && now instanceof Immersion i) {
			peeked = i;
			Language.inject(i.base);
		} else if (!down && peeked != null) {
			if (now == peeked.base) {
				Language.inject(peeked); // (a language reload meanwhile: update() wraps the new one)
			}
			peeked = null;
		}
	}

	private static boolean held(net.minecraft.client.KeyMapping key) {
		try {
			com.mojang.blaze3d.platform.InputConstants.Key k = com.mojang.blaze3d.platform.InputConstants.getKey(key.saveString());
			if (k.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE) {
				return key.isDown(); // a mouse button: the binding sees it outside screens
			}
			int code = k.getValue();
			if (code < 0) {
				return false; // not bound
			}
			return ClientCompat.keyHeld(code);
		} catch (RuntimeException e) {
			return false;
		}
	}

	/** The game's own language under the immersion layer, or null when immersion is not in place. */
	public static Language base() {
		return Language.getInstance() instanceof Immersion i ? i.base : null;
	}

	/** Puts the layer in place, renews it or takes it away, as the settings and learned words say (game thread). */
	public static void update() {
		Language now = Language.getInstance();
		Immersion current = now instanceof Immersion i ? i : null;
		if (ChallengeSession.randomizing() || peeked != null) {
			return; // a Randomize question in another language, or the own-language key held: names stay as they are
		}
		boolean wanted = Config.get().immersion && ChallengeSession.synced && !ChallengeSession.askLanguage
				&& !ChallengeSession.words.isEmpty() && !Words.gameIsTarget();
		if (!wanted) {
			if (current != null) {
				Language.inject(current.base);
			}
			return;
		}
		// the region is part of it: Spain → Latin America renames the learned items too
		String signature = ChallengeSession.language + "/" + Config.get().dialects.get(ChallengeSession.language)
				+ "|" + ChallengeSession.words.size() + "|" + ChallengeSession.words.hashCode();
		if (current != null && current.signature.equals(signature)) {
			return;
		}
		Language base = current != null ? current.base : now;
		Map<String, String> names = new HashMap<>();
		for (String id : List.copyOf(ChallengeSession.words)) {
			Item item = ChallengeManager.item(id);
			if (item == null) {
				continue;
			}
			if (new ItemStack(item).getHoverName().getContents() instanceof TranslatableContents t && t.getArgs().length == 0) {
				String learned = Words.targetText(t.getKey());
				if (learned != null && !learned.isBlank() && !learned.equals(base.getOrDefault(t.getKey(), t.getKey()))) {
					names.put(t.getKey(), learned);
				}
			}
		}
		Language.inject(new Immersion(base, names, signature));
	}

	/** Leaving the world: the game's own language comes back. */
	public static void off() {
		peeked = null;
		if (Language.getInstance() instanceof Immersion i) {
			Language.inject(i.base);
		}
	}

	@Override
	public String getOrDefault(String key, String fallback) {
		String learned = names.get(key);
		return learned != null ? learned : base.getOrDefault(key, fallback);
	}

	@Override
	public boolean has(String key) {
		return names.containsKey(key) || base.has(key);
	}

	@Override
	public boolean isDefaultRightToLeft() {
		return base.isDefaultRightToLeft();
	}

	@Override
	public FormattedCharSequence getVisualOrder(FormattedText text) {
		return base.getVisualOrder(text);
	}
}
