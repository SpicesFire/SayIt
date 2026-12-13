package com.spicesfire.sayitenglish;

import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * Version differences whose call SHAPE changed (pure renames go in stonecutter.gradle.kts instead).
 * Add a helper here when a vanilla call differs between the supported Minecraft versions.
 */
public final class Compat {
	private Compat() {
	}

	//? if >=1.21.11 {
	/** The villager (or wandering trader) this player is trading with right now, or null. */
	public static net.minecraft.world.entity.npc.villager.AbstractVillager tradingWith(ServerPlayer player) {
		for (var v : player.level().getEntitiesOfClass(net.minecraft.world.entity.npc.villager.AbstractVillager.class,
				player.getBoundingBox().inflate(10))) {
			if (v.getTradingPlayer() == player) {
				return v;
			}
		}
		return null;
	}

	/** The villager's level (1-5) as the trade screen shows it; 0 for wandering traders. */
	public static int traderLevel(net.minecraft.world.entity.npc.villager.AbstractVillager v) {
		return v instanceof net.minecraft.world.entity.npc.villager.Villager villager ? villager.getVillagerData().level() : 0;
	}
	//?} else {
	/*public static net.minecraft.world.entity.npc.AbstractVillager tradingWith(ServerPlayer player) {
		for (var v : player.level().getEntitiesOfClass(net.minecraft.world.entity.npc.AbstractVillager.class,
				player.getBoundingBox().inflate(10))) {
			if (v.getTradingPlayer() == player) {
				return v;
			}
		}
		return null;
	}

	public static int traderLevel(net.minecraft.world.entity.npc.AbstractVillager v) {
		//? if >=1.21.5 {
		return v instanceof net.minecraft.world.entity.npc.Villager villager ? villager.getVillagerData().level() : 0;
		//?} else {
		/^return v instanceof net.minecraft.world.entity.npc.Villager villager ? villager.getVillagerData().getLevel() : 0;
		^///?}
	}
	*///?}

	/** Something to eat or drink (the Pocket Dictionary's Food group). */
	public static boolean edible(net.minecraft.world.item.Item item) {
		//? if >=1.20.5 {
		return new net.minecraft.world.item.ItemStack(item).has(net.minecraft.core.component.DataComponents.FOOD);
		//?} else {
		/*return item.isEdible();
		*///?}
	}

	/** A {@code minecraft:} id. */
	public static Identifier mc(String path) {
		//? if >=1.21 {
		return Identifier.withDefaultNamespace(path);
		//?} else {
		/*return new Identifier("minecraft", path);
		*///?}
	}

	/** 1.21.2+: properties must carry the item's id. */
	public static Item.Properties itemProperties(ResourceKey<Item> key) {
		//? if >=1.21.2 {
		return new Item.Properties().setId(key);
		//?} else {
		/*return new Item.Properties();
		*///?}
	}

	/** A block's item: 1.21.2+ also needs the "block." translation key. */
	public static Item.Properties blockItemProperties(ResourceKey<Item> key) {
		//? if >=1.21.2 {
		return itemProperties(key).useBlockDescriptionPrefix();
		//?} else {
		/*return itemProperties(key);
		*///?}
	}

	/** 1.21.2+: properties must carry the block's id. */
	public static BlockBehaviour.Properties blockProperties(ResourceKey<Block> key) {
		//? if >=1.21.2 {
		return BlockBehaviour.Properties.of().setId(key);
		//?} else {
		/*return BlockBehaviour.Properties.of();
		*///?}
	}

	/**
	 * A short random effect: a reward for a right answer (speed, jump, haste, luck, regeneration) or a penalty for
	 * a wrong one (slowness, mining fatigue, weakness, hunger, a moment of blindness, glowing).
	 */
	public static void randomEffect(ServerPlayer player, boolean good, java.util.Random random) {
		int pick = random.nextInt(good ? 5 : 6);
		int seconds = good ? 20 + random.nextInt(21) : 12 + random.nextInt(9);
		MobEffectInstance e;
		//? if >=1.21.5 {
		e = switch (good ? pick : pick + 5) {
			case 0 -> new MobEffectInstance(MobEffects.SPEED, seconds * 20, 1);
			case 1 -> new MobEffectInstance(MobEffects.JUMP_BOOST, seconds * 20, 1);
			case 2 -> new MobEffectInstance(MobEffects.HASTE, seconds * 20, 1);
			case 3 -> new MobEffectInstance(MobEffects.LUCK, seconds * 20, 0);
			case 4 -> new MobEffectInstance(MobEffects.REGENERATION, 8 * 20, 0);
			case 5 -> new MobEffectInstance(MobEffects.SLOWNESS, seconds * 20, 1);
			case 6 -> new MobEffectInstance(MobEffects.MINING_FATIGUE, seconds * 20, 1);
			case 7 -> new MobEffectInstance(MobEffects.WEAKNESS, seconds * 20, 0);
			case 8 -> new MobEffectInstance(MobEffects.HUNGER, seconds * 20, 1);
			case 9 -> new MobEffectInstance(MobEffects.BLINDNESS, 4 * 20, 0);
			default -> new MobEffectInstance(MobEffects.GLOWING, seconds * 20, 0);
		};
		//?} else {
		/*e = switch (good ? pick : pick + 5) {
			case 0 -> new MobEffectInstance(MobEffects.MOVEMENT_SPEED, seconds * 20, 1);
			case 1 -> new MobEffectInstance(MobEffects.JUMP, seconds * 20, 1);
			case 2 -> new MobEffectInstance(MobEffects.DIG_SPEED, seconds * 20, 1);
			case 3 -> new MobEffectInstance(MobEffects.LUCK, seconds * 20, 0);
			case 4 -> new MobEffectInstance(MobEffects.REGENERATION, 8 * 20, 0);
			case 5 -> new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, seconds * 20, 1);
			case 6 -> new MobEffectInstance(MobEffects.DIG_SLOWDOWN, seconds * 20, 1);
			case 7 -> new MobEffectInstance(MobEffects.WEAKNESS, seconds * 20, 0);
			case 8 -> new MobEffectInstance(MobEffects.HUNGER, seconds * 20, 1);
			case 9 -> new MobEffectInstance(MobEffects.BLINDNESS, 4 * 20, 0);
			default -> new MobEffectInstance(MobEffects.GLOWING, seconds * 20, 0);
		};
		*///?}
		player.addEffect(e);
	}

	/** 1.3.9: the reward for right answers in a row: a short strong regeneration, or two golden (absorption) hearts. */
	public static void comboEffect(ServerPlayer player, boolean gold) {
		player.addEffect(gold ? new MobEffectInstance(MobEffects.ABSORPTION, 60 * 20, 0)
				: new MobEffectInstance(MobEffects.REGENERATION, 5 * 20, 1));
	}

	/** A small explosion at the player that hurts but breaks no blocks (the "explosion" penalty). */
	/** A vanilla creature by its id ("zombie") at a spot next to the player; false when it could not be made. */
	public static boolean spawn(ServerPlayer player, String id, double x, double y, double z) {
		//? if >=1.21.2 {
		net.minecraft.world.entity.EntityType<?> type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getValue(mc(id));
		net.minecraft.world.entity.Entity e = type.create(player.level(), net.minecraft.world.entity.EntitySpawnReason.EVENT);
		//?} else {
		/*net.minecraft.world.entity.EntityType<?> type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(mc(id));
		net.minecraft.world.entity.Entity e = type.create(player.level());
		*///?}
		if (e == null) {
			return false;
		}
		e.setPos(x, y, z);
		if ((id.equals("skeleton") || id.equals("stray")) && e instanceof net.minecraft.world.entity.Mob m) {
			// made without the natural-spawn setup, so the bow is handed over here
			m.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
		}
		return player.level().addFreshEntity(e);
	}

	public static void explode(ServerPlayer player) {
		((ServerLevel) player.level()).explode(null, player.getX(), player.getY() + 0.5, player.getZ(), 1.6f,
				net.minecraft.world.level.Level.ExplosionInteraction.NONE);
	}

	/** Magic damage (shows the red flash and the hurt sound like any hit). */
	public static void damage(ServerPlayer player, float amount) {
		//? if >=1.21.2 {
		player.hurtServer((ServerLevel) player.level(), player.damageSources().magic(), amount);
		//?} else {
		/*player.hurt(player.damageSources().magic(), amount);
		*///?}
	}
}
