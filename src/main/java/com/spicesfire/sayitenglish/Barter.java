package com.spicesfire.sayitenglish;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 1.3.6 (Discord idea by Macceroni): tell a piglin what you want. Look at a piglin, press the look key, pick an item
 * from its barter list and say its name in the learned language. Said right, that piglin remembers the wish for
 * five minutes: when it next finishes bartering it also throws the wished item, with a chance that grows the more
 * common the item is (vanilla barter weights: ender pearls +10 %, common blocks +60 %). No mixin: the end of the
 * barter is seen when the gold leaves the piglin's off hand. Never punished.
 */
public final class Barter {
	private Barter() {
	}

	/** Barter items that can be wished for → {vanilla weight (of 459), smallest count, largest count}. */
	public static final Map<String, int[]> ITEMS = new LinkedHashMap<>();
	static {
		ITEMS.put("minecraft:ender_pearl", new int[] {10, 2, 4});
		ITEMS.put("minecraft:iron_nugget", new int[] {10, 10, 36});
		ITEMS.put("minecraft:string", new int[] {20, 3, 9});
		ITEMS.put("minecraft:quartz", new int[] {20, 5, 12});
		ITEMS.put("minecraft:obsidian", new int[] {40, 1, 1});
		ITEMS.put("minecraft:crying_obsidian", new int[] {40, 1, 3});
		ITEMS.put("minecraft:fire_charge", new int[] {40, 1, 1});
		ITEMS.put("minecraft:leather", new int[] {40, 2, 4});
		ITEMS.put("minecraft:soul_sand", new int[] {40, 2, 8});
		ITEMS.put("minecraft:nether_brick", new int[] {40, 2, 8});
		ITEMS.put("minecraft:spectral_arrow", new int[] {40, 6, 12});
		ITEMS.put("minecraft:gravel", new int[] {40, 8, 16});
		ITEMS.put("minecraft:blackstone", new int[] {40, 8, 16});
	}

	/** The extra chance in percent: rarer items get less (weight 10 → 10 %, 20 → 30 %, 40 → 60 %). */
	public static int bonus(String item) {
		int[] w = ITEMS.get(item);
		return w == null ? 0 : w[0] >= 40 ? 60 : w[0] >= 20 ? 30 : 10;
	}

	private record Wish(UUID player, String item, long until, boolean[] admiring) {
	}

	/** Piglin → its wish. */
	private static final Map<UUID, Wish> WISHES = new HashMap<>();
	private static final Random RANDOM = new Random();

	public static boolean isPiglin(Entity e) {
		return e != null && "minecraft:piglin".equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString())
				&& e instanceof Mob m && !m.isBaby();
	}

	/** The wish was said right: this piglin remembers it. */
	static void wish(ServerPlayer player, UUID piglin, String item, long now) {
		WISHES.put(piglin, new Wish(player.getUUID(), item, now + 20L * 60 * 5, new boolean[1]));
		Item it = ChallengeManager.item(item);
		player.sendSystemMessage(Component.translatable("sayitenglish.chat.barter_wish",
				it == null ? Component.literal(item) : new ItemStack(it).getHoverName(), bonus(item))
				.withStyle(net.minecraft.ChatFormatting.GOLD));
	}

	/** Every quarter second: a piglin that held gold and no longer does has finished bartering. */
	static void tick(MinecraftServer server, long now) {
		if (WISHES.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<UUID, Wish>> it = WISHES.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Wish> e = it.next();
			Wish w = e.getValue();
			if (now > w.until()) {
				it.remove();
				continue;
			}
			Entity piglin = null;
			for (ServerLevel level : server.getAllLevels()) {
				piglin = level.getEntity(e.getKey());
				if (piglin != null) {
					break;
				}
			}
			if (!(piglin instanceof Mob mob) || !piglin.isAlive()) {
				it.remove();
				continue;
			}
			boolean gold = mob.getOffhandItem().is(Items.GOLD_INGOT);
			if (gold) {
				w.admiring()[0] = true;
			} else if (w.admiring()[0]) {
				it.remove();
				if (RANDOM.nextInt(100) < bonus(w.item())) {
					throwWish(mob, w);
				}
			}
		}
	}

	private static void throwWish(Mob piglin, Wish w) {
		Item item = ChallengeManager.item(w.item());
		int[] c = ITEMS.get(w.item());
		if (item == null || c == null) {
			return;
		}
		ItemStack stack = new ItemStack(item, c[1] + RANDOM.nextInt(c[2] - c[1] + 1));
		ItemEntity drop = new ItemEntity(piglin.level(), piglin.getX(), piglin.getEyeY() - 0.3, piglin.getZ(), stack);
		var server = piglin.level().getServer();
		ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(w.player());
		if (player != null) {
			// tossed toward the player, like the piglin's own barter
			var dir = player.position().subtract(piglin.position()).normalize().scale(0.3);
			drop.setDeltaMovement(dir.x, 0.25, dir.z);
			player.sendSystemMessage(Component.translatable("sayitenglish.chat.barter_granted", stack.getHoverName())
					.withStyle(net.minecraft.ChatFormatting.GREEN));
		}
		drop.setPickUpDelay(10);
		piglin.level().addFreshEntity(drop);
	}
}
