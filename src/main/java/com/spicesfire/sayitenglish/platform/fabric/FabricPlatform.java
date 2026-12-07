package com.spicesfire.sayitenglish.platform.fabric;

//? fabric {
import java.nio.file.Path;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.spicesfire.sayitenglish.platform.ModPacket;
import com.spicesfire.sayitenglish.platform.Registrar;
import com.spicesfire.sayitenglish.platform.ModPacketType;
import com.spicesfire.sayitenglish.platform.Platform;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.loader.api.FabricLoader;
//? if >=26.1 {
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
//?} else {
/*import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
*///?}
//? if >=1.20.5 {
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
//?} else {
/*import net.fabricmc.fabric.api.loot.v2.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;

import net.minecraft.network.FriendlyByteBuf;
*///?}

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.ItemLike;

/**
 * Fabric implementation of {@link Platform}: every method maps to its direct Fabric API counterpart.
 * On Fabric registration happens immediately (no freezing) and listeners are added to the Fabric event objects.
 */
public final class FabricPlatform implements Platform {
	// ------------------------------------------------------------------ registration

	@Override
	public <T> void register(ResourceKey<? extends Registry<T>> registryKey, Consumer<Registrar<T>> group) {
		Registry<T> registry = findRegistry(registryKey);
		group.accept(new Registrar<>() {
			@Override
			public ResourceKey<? extends Registry<T>> registryKey() {
				return registryKey;
			}

			@Override
			public <V extends T> V register(ResourceKey<T> key, V value) {
				return Registry.register(registry, key, value);
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static <T> Registry<T> findRegistry(ResourceKey<? extends Registry<T>> registryKey) {
		//? if >=1.21.2 {
		Registry<T> registry = (Registry<T>) ((Registry) BuiltInRegistries.REGISTRY).getValue((ResourceKey) registryKey);
		//?} else {
		/*Registry<T> registry = (Registry<T>) ((Registry) BuiltInRegistries.REGISTRY).get((ResourceKey) registryKey);
		*///?}
		if (registry == null) {
			throw new IllegalArgumentException("Unknown registry: " + registryKey);
		}
		return registry;
	}

	@Override
	public void registerAttributes(Supplier<? extends EntityType<? extends LivingEntity>> type,
			Supplier<AttributeSupplier.Builder> registerAttributes) {
		FabricDefaultAttributeRegistry.register(type.get(), registerAttributes.get());
	}

	@Override
	public void addToTab(ResourceKey<CreativeModeTab> tab, Supplier<List<ItemLike>> items) {
		//? if >=26.1 {
		CreativeModeTabEvents.modifyOutputEvent(tab).register(output -> items.get().forEach(output::accept));
		//?} else {
		/*ItemGroupEvents.modifyEntriesEvent(tab).register(output -> items.get().forEach(output::accept));
		*///?}
	}

	// ------------------------------------------------------------------ tick

	@Override
	public void onServerTickEnd(Consumer<MinecraftServer> listener) {
		ServerTickEvents.END_SERVER_TICK.register(listener::accept);
	}

	@Override
	public void onLevelTickEnd(Consumer<ServerLevel> listener) {
		//? if >=26.1 {
		ServerTickEvents.END_LEVEL_TICK.register(listener::accept);
		//?} else {
		/*ServerTickEvents.END_WORLD_TICK.register(listener::accept);
		*///?}
	}

	@Override
	public void onServerStopped(Consumer<MinecraftServer> listener) {
		ServerLifecycleEvents.SERVER_STOPPED.register(listener::accept);
	}

	// ------------------------------------------------------------------ player events

	@Override
	public void onBlockBroken(BlockBroken listener) {
		PlayerBlockBreakEvents.AFTER.register(listener::onBroken);
	}

	@Override
	public void onBlockUse(BlockUse listener) {
		UseBlockCallback.EVENT.register(listener::onUse);
	}

	@Override
	public void onEntityAction(EntityAction listener) {
		net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
				listener.blocked(player, entity, true) ? net.minecraft.world.InteractionResult.FAIL : net.minecraft.world.InteractionResult.PASS);
		net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
				listener.blocked(player, entity, false) ? net.minecraft.world.InteractionResult.FAIL : net.minecraft.world.InteractionResult.PASS);
	}

	@Override
	public void onJoin(Consumer<ServerPlayer> listener) {
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> listener.accept(handler.getPlayer()));
	}

	@Override
	public void onLeave(Consumer<ServerPlayer> listener) {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> listener.accept(handler.getPlayer()));
	}

	// ------------------------------------------------------------------ commands / loot

	@Override
	public void commands(CommandRegistration listener) {
		CommandRegistrationCallback.EVENT.register(listener::register);
	}

	@Override
	public void modifyBuiltinLoot(LootModifier listener) {
		//? if >=1.21.11 {
		LootTableEvents.MODIFY.register((key, builder, source, registries) -> {
			if (source.isBuiltin()) {
				listener.modify(key.identifier(), builder::withPool);
			}
		});
		//?} elif >=1.20.5 {
		/*LootTableEvents.MODIFY.register((key, builder, source, registries) -> {
			if (source.isBuiltin()) {
				listener.modify(key.location(), builder::withPool);
			}
		});
		*///?} else {
		/*LootTableEvents.MODIFY.register((resourceManager, lootManager, id, builder, source) -> {
			if (source.isBuiltin()) {
				listener.modify(id, builder::withPool);
			}
		});
		*///?}
	}

	// ------------------------------------------------------------------ network

	@Override
	public <T extends ModPacket> void clientboundPacket(ModPacketType<T> type) {
		//? if >=26.1 {
		PayloadTypeRegistry.clientboundPlay().register(type.type(), type.codec());
		//?} elif >=1.20.5 {
		/*PayloadTypeRegistry.playS2C().register(type.type(), type.codec());
		*///?}
		// 1.20.1: no registration needed on the server side — the packet carries its own channel id.
	}

	@Override
	public <T extends ModPacket> void serverboundPacket(ModPacketType<T> type, BiConsumer<T, ServerPlayer> packetHandler) {
		//? if >=26.1 {
		PayloadTypeRegistry.serverboundPlay().register(type.type(), type.codec());
		ServerPlayNetworking.registerGlobalReceiver(type.type(), (packet, context) -> packetHandler.accept(packet, context.player()));
		//?} elif >=1.20.5 {
		/*PayloadTypeRegistry.playC2S().register(type.type(), type.codec());
		ServerPlayNetworking.registerGlobalReceiver(type.type(), (packet, context) -> packetHandler.accept(packet, context.player()));
		*///?} else {
		/*// The packet arrives on the Netty thread: the buffer is read there, the work runs on the server thread.
		ServerPlayNetworking.registerGlobalReceiver(type.channel(), (server, player, handler, buf, responseSender) -> {
			T packet = type.read(buf);
			server.execute(() -> packetHandler.accept(packet, player));
		});
		*///?}
	}

	@Override
	public void sendToPlayer(ServerPlayer player, ModPacket packet) {
		//? if >=1.20.5 {
		ServerPlayNetworking.send(player, packet);
		//?} else {
		/*FriendlyByteBuf buf = PacketByteBufs.create();
		packet.write(buf);
		ServerPlayNetworking.send(player, packet.channel(), buf);
		*///?}
	}

	@Override
	public boolean canSendTo(ServerPlayer player, ModPacketType<?> type) {
		//? if >=1.20.5 {
		return ServerPlayNetworking.canSend(player, type.type());
		//?} else {
		/*return ServerPlayNetworking.canSend(player, type.channel());
		*///?}
	}

	// ------------------------------------------------------------------ environment

	@Override
	public Path configDir() {
		return FabricLoader.getInstance().getConfigDir();
	}

	@Override
	public boolean modLoaded(String modId) {
		return FabricLoader.getInstance().isModLoaded(modId);
	}
}
//?}
