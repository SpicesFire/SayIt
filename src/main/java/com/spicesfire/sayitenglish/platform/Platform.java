package com.spicesfire.sayitenglish.platform;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.mojang.brigadier.CommandDispatcher;

import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.phys.BlockHitResult;

/**
 * LOADER FACADE (server + common side). Game code never touches the Fabric/NeoForge/Forge APIs;
 * registration, events and networking go through here. Each loader provides an implementation
 * ({@code platform.fabric.FabricPlatform}, {@code platform.neoforge.NeoForgePlatform},
 * {@code platform.forge.ForgePlatform});
 * which one is used is chosen by the Stonecutter condition on the {@link #I} field.
 *
 * <p>The event listener shapes are the same as their Fabric counterparts (so that game logic is
 * preserved exactly across the migration): e.g. {@link #onBlockBroken} carries the meaning of Fabric's
 * {@code PlayerBlockBreakEvents.AFTER} — the NeoForge/Forge implementation must provide "AFTER the break" itself.
 *
 * <p>Client-specific hooks (entity renderer, HUD, client tick, client packet receivers)
 * live in {@link ClientPlatform}.
 */
public interface Platform {
	/** The active loader's implementation. */
	Platform I =
			//? if fabric {
			new com.spicesfire.sayitenglish.platform.fabric.FabricPlatform();
			//?} elif neoforge {
			/*new com.spicesfire.sayitenglish.platform.neoforge.NeoForgePlatform();
			*///?} else {
			/*new com.spicesfire.sayitenglish.platform.forge.ForgePlatform();
			*///?}

	// ------------------------------------------------------------------ registration

	/**
	 * Registers a group of objects in a registry. On Fabric {@code group} runs immediately; on NeoForge/Forge
	 * in that registry's register event. Call it in vanilla registry order:
	 * sounds → entity types → blocks → items (as {@link com.spicesfire.sayitenglish.SayIt#records()} does).
	 */
	<T> void register(ResourceKey<? extends Registry<T>> registryKey, Consumer<Registrar<T>> group);

	/** Binds the entity type's default attributes (the {@code FabricDefaultAttributeRegistry} equivalent). */
	void registerAttributes(Supplier<? extends EntityType<? extends LivingEntity>> type,
			Supplier<AttributeSupplier.Builder> registerAttributes);

	/** Adds items to the END of a vanilla creative mode tab. */
	void addToTab(ResourceKey<CreativeModeTab> tab, Supplier<List<ItemLike>> items);

	// ------------------------------------------------------------------ tick

	/** End of the server tick ({@code ServerTickEvents.END_SERVER_TICK}). */
	void onServerTickEnd(Consumer<MinecraftServer> listener);

	/** End of each server level's tick ({@code ServerTickEvents.END_LEVEL_TICK / END_WORLD_TICK}). */
	void onLevelTickEnd(Consumer<ServerLevel> listener);

	/**
	 * Server stopped ({@code ServerLifecycleEvents.SERVER_STOPPED}). In single player this fires every time
	 * a world is left — static (in-memory) state is cleared here so it does not carry over to the next world.
	 */
	void onServerStopped(Consumer<MinecraftServer> listener);

	// ------------------------------------------------------------------ player events

	/** AFTER a block is broken ({@code PlayerBlockBreakEvents.AFTER}); {@code blockEntity} may be null. */
	@FunctionalInterface
	interface BlockBroken {
		void onBroken(Level world, Player player, BlockPos pos, BlockState state, BlockEntity blockEntity);
	}

	void onBlockBroken(BlockBroken listener);

	/** Right click on a block ({@code UseBlockCallback}): a non-PASS result cancels the interaction and is returned. */
	@FunctionalInterface
	interface BlockUse {
		InteractionResult onUse(Player player, Level level, InteractionHand hand, BlockHitResult hit);
	}

	void onBlockUse(BlockUse listener);

	/** A player hits ({@code attack}) or right-clicks a creature; true cancels it. Called on both sides on Fabric. */
	@FunctionalInterface
	interface EntityAction {
		boolean blocked(Player player, net.minecraft.world.entity.Entity target, boolean attack);
	}

	void onEntityAction(EntityAction listener);

	/** A player joined the server ({@code ServerPlayConnectionEvents.JOIN}). */
	void onJoin(Consumer<ServerPlayer> listener);

	/** A player left the server ({@code ServerPlayConnectionEvents.DISCONNECT}). */
	void onLeave(Consumer<ServerPlayer> listener);

	// ------------------------------------------------------------------ commands / loot

	/** The shape of {@code CommandRegistrationCallback}. */
	@FunctionalInterface
	interface CommandRegistration {
		void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext buildContext,
				Commands.CommandSelection selection);
	}

	void commands(CommandRegistration listener);

	/**
	 * For modifying BUILT-IN (vanilla) loot tables only: the table id + a function that adds a pool
	 * to that table ({@code LootTableEvents.MODIFY}, {@code source.isBuiltin()}).
	 */
	@FunctionalInterface
	interface LootModifier {
		void modify(Identifier table, Consumer<LootPool.Builder> addPool);
	}

	void modifyBuiltinLoot(LootModifier listener);

	// ------------------------------------------------------------------ network

	/** Declares a server-to-client packet type (the receiver is on the client: {@link ClientPlatform#receivePacket}). */
	<T extends ModPacket> void clientboundPacket(ModPacketType<T> type);

	/** A client-to-server packet: the handler is called on the server's MAIN thread. */
	<T extends ModPacket> void serverboundPacket(ModPacketType<T> type, BiConsumer<T, ServerPlayer> handler);

	/** Sends an S2C packet to a single player. */
	void sendToPlayer(ServerPlayer player, ModPacket packet);

	/** Does the player's client know this packet ({@code ServerPlayNetworking.canSend})? */
	boolean canSendTo(ServerPlayer player, ModPacketType<?> type);

	// ------------------------------------------------------------------ environment

	/** The loader's config directory ({@code config/}). */
	Path configDir();

	/** Is a mod with this id loaded? */
	boolean modLoaded(String modId);
}
