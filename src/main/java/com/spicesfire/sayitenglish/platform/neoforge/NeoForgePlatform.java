package com.spicesfire.sayitenglish.platform.neoforge;

//? neoforge {
/*import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.spicesfire.sayitenglish.platform.ModPacket;
import com.spicesfire.sayitenglish.platform.Registrar;
import com.spicesfire.sayitenglish.platform.ModPacketType;
import com.spicesfire.sayitenglish.platform.Platform;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.LootTableLoadEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.RegisterEvent;
//? if >=26 {
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
//?} else {
/^import net.neoforged.neoforge.event.level.BlockEvent;
^///?}

/^*
 * NeoForge implementation of {@link Platform} (26.3 and 1.21.1).
 *
 * <ul>
 * <li><b>Registration</b> happens in {@code RegisterEvent} on the mod bus (registries are frozen
 * outside that event). NeoForge fires the events in vanilla registry order: sounds → entity types → blocks → items.</li>
 * <li><b>Network:</b> all packets are declared in {@code RegisterPayloadHandlersEvent} with a single versioned,
 * optional ("optional") registrar; this way {@link #canSendTo}, like Fabric's {@code canSend},
 * tells whether the client knows the channel. S2C packets are dispatched on the client
 * through {@link #CLIENT_RECEIVERS} (the receivers are set up by {@link NeoForgeClientPlatform}).</li>
 * <li><b>Block breaking:</b> NeoForge's break event fires BEFORE the break; to get Fabric's AFTER semantics
 * the event is noted and forwarded at the start of the next server tick, if the block really changed.</li>
 * </ul>
 ^/
public final class NeoForgePlatform implements Platform {
	/^* Network protocol version: bump it if the packet format changes. ^/
	private static final String NETWORK_VERSION = "1";

	private static IEventBus modEventBus;

	/^* Packet types sent to the client (server and client register the same list). ^/
	static final List<ModPacketType<?>> CLIENT_PACKETS = new ArrayList<>();

	private record ServerPacket<T extends ModPacket>(ModPacketType<T> type, BiConsumer<T, ServerPlayer> handler) {
	}

	private static final List<ServerPacket<?>> SERVER_PACKETS = new ArrayList<>();

	/^*
	 * Client receivers: channel id → handler. Only filled on the client
	 * ({@link NeoForgeClientPlatform#receivePacket}); a packet with no receiver is silently ignored.
	 ^/
	static final Map<Identifier, Consumer<ModPacket>> CLIENT_RECEIVERS = new ConcurrentHashMap<>();

	/^* Called from the entrypoint, BEFORE {@code SayIt.records()}. ^/
	static void bootstrap(IEventBus modBus) {
		modEventBus = modBus;
		modBus.addListener(RegisterPayloadHandlersEvent.class, NeoForgePlatform::registerPackets);
	}

	private static IEventBus modEventBus() {
		if (modEventBus == null) {
			throw new IllegalStateException("NeoForgePlatform.bootstrap(modBus) was not called");
		}
		return modEventBus;
	}

	// ------------------------------------------------------------------ registration

	@Override
	public <T> void register(ResourceKey<? extends Registry<T>> registryKey, Consumer<Registrar<T>> group) {
		// RegisterEvent fires once per registry; register(registry, …) only runs for the matching registry.
		modEventBus().addListener(RegisterEvent.class, event -> event.register(registryKey, helper ->
				group.accept(new Registrar<T>() {
					@Override
					public ResourceKey<? extends Registry<T>> registryKey() {
						return registryKey;
					}

					@Override
					public <V extends T> V register(ResourceKey<T> key, V value) {
						helper.register(key, value);
						return value;
					}
				})));
	}

	@Override
	public void registerAttributes(Supplier<? extends EntityType<? extends LivingEntity>> type,
			Supplier<AttributeSupplier.Builder> registerAttributes) {
		modEventBus().addListener(EntityAttributeCreationEvent.class,
				event -> event.put(type.get(), registerAttributes.get().build()));
	}

	@Override
	public void addToTab(ResourceKey<CreativeModeTab> tab, Supplier<List<ItemLike>> items) {
		modEventBus().addListener(BuildCreativeModeTabContentsEvent.class, event -> {
			if (event.getTabKey().equals(tab)) {
				for (ItemLike item : items.get()) {
					event.accept(item);
				}
			}
		});
	}

	// ------------------------------------------------------------------ tick

	@Override
	public void onServerTickEnd(Consumer<MinecraftServer> listener) {
		NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> listener.accept(event.getServer()));
	}

	@Override
	public void onLevelTickEnd(Consumer<ServerLevel> listener) {
		NeoForge.EVENT_BUS.addListener(LevelTickEvent.Post.class, event -> {
			if (event.getLevel() instanceof ServerLevel level) {
				listener.accept(level);
			}
		});
	}

	@Override
	public void onServerStopped(Consumer<MinecraftServer> listener) {
		NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> listener.accept(event.getServer()));
	}

	// ------------------------------------------------------------------ player events

	/^* Entries to process on the tick after the break event (server thread only). ^/
	private static final List<Runnable> AFTER_BREAK = new ArrayList<>();
	private static boolean breakHooked;

	@Override
	public void onBlockBroken(BlockBroken listener) {
		// LOWEST + skip cancelled ones: if another mod stopped the break it never arrives.
		//? if >=26 {
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, BreakBlockEvent.class, event -> {
		//?} else {
		/^NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, BlockEvent.BreakEvent.class, event -> {
		^///?}
			if (!(event.getLevel() instanceof ServerLevel level) || !(event.getPlayer() instanceof ServerPlayer player)) {
				return;
			}
			BlockPos pos = event.getPos().immutable();
			BlockState state = event.getState();
			BlockEntity blockEntity = level.getBlockEntity(pos);
			AFTER_BREAK.add(() -> {
				if (level.getBlockState(pos) != state) { // really broken
					listener.onBroken(level, player, pos, state, blockEntity);
				}
			});
		});
		if (!breakHooked) {
			breakHooked = true;
			NeoForge.EVENT_BUS.addListener(ServerTickEvent.Pre.class, event -> {
				if (AFTER_BREAK.isEmpty()) {
					return;
				}
				List<Runnable> queue = new ArrayList<>(AFTER_BREAK);
				AFTER_BREAK.clear();
				queue.forEach(Runnable::run);
			});
		}
	}

	@Override
	public void onBlockUse(BlockUse listener) {
		// Like UseBlockCallback: a non-PASS result cancels the interaction and returns that result.
		NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickBlock.class, event -> {
			InteractionResult result = listener.onUse(event.getEntity(), event.getLevel(), event.getHand(),
					event.getHitVec());
			if (result != InteractionResult.PASS) {
				event.setCanceled(true);
				event.setCancellationResult(result);
			}
		});
	}

	@Override
	public void onEntityAction(EntityAction listener) {
		NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.entity.player.AttackEntityEvent.class, event -> {
			if (listener.blocked(event.getEntity(), event.getTarget(), true)) {
				event.setCanceled(true);
			}
		});
		NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.EntityInteract.class, event -> {
			if (listener.blocked(event.getEntity(), event.getTarget(), false)) {
				event.setCanceled(true);
				event.setCancellationResult(InteractionResult.FAIL);
			}
		});
	}

	@Override
	public void onJoin(Consumer<ServerPlayer> listener) {
		NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
			if (event.getEntity() instanceof ServerPlayer player) {
				listener.accept(player);
			}
		});
	}

	@Override
	public void onLeave(Consumer<ServerPlayer> listener) {
		NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
			if (event.getEntity() instanceof ServerPlayer player) {
				listener.accept(player);
			}
		});
	}

	// ------------------------------------------------------------------ commands / loot

	@Override
	public void commands(CommandRegistration listener) {
		NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> listener.register(event.getDispatcher(),
				event.getBuildContext(), event.getCommandSelection()));
	}

	/^*
	 * NeoForge's {@code LootTableLoadEvent} does not expose the table's source (built-in / data pack):
	 * the pool is added even if a data pack replaces the same vanilla table. Pick vanilla table ids only.
	 ^/
	@Override
	public void modifyBuiltinLoot(LootModifier listener) {
		NeoForge.EVENT_BUS.addListener(LootTableLoadEvent.class,
				event -> listener.modify(event.getName(), pool -> event.getTable().addPool(pool.build())));
	}

	// ------------------------------------------------------------------ network

	@Override
	public <T extends ModPacket> void clientboundPacket(ModPacketType<T> type) {
		CLIENT_PACKETS.add(type);
	}

	@Override
	public <T extends ModPacket> void serverboundPacket(ModPacketType<T> type, BiConsumer<T, ServerPlayer> handler) {
		SERVER_PACKETS.add(new ServerPacket<>(type, handler));
	}

	private static void registerPackets(RegisterPayloadHandlersEvent event) {
		PayloadRegistrar registrar = event.registrar(NETWORK_VERSION).optional();
		for (ModPacketType<?> type : CLIENT_PACKETS) {
			registerClientbound(registrar, type);
		}
		for (ServerPacket<?> packet : SERVER_PACKETS) {
			registerServerbound(registrar, packet);
		}
	}

	private static <T extends ModPacket> void registerClientbound(PayloadRegistrar registrar, ModPacketType<T> type) {
		//? if >=26 {
		// The handler is bound on the client in RegisterClientPayloadHandlersEvent (NeoForgeClientPlatform).
		registrar.playToClient(type.type(), type.codec());
		//?} else {
		/^// The handler is only called on the client; it touches no client class (the receiver table is in common code).
		registrar.playToClient(type.type(), type.codec(), (packet, context) -> dispatchOnClient(packet));
		^///?}
	}

	private static <T extends ModPacket> void registerServerbound(PayloadRegistrar registrar, ServerPacket<T> packet) {
		// NeoForge runs handlers on the main thread by default (like Fabric).
		registrar.playToServer(packet.type().type(), packet.type().codec(), (incoming, context) -> {
			if (context.player() instanceof ServerPlayer player) {
				packet.handler().accept(incoming, player);
			}
		});
	}

	/^* Hands an S2C packet received on the client to its receiver (on the main thread); ignored if there is none. ^/
	static void dispatchOnClient(ModPacket packet) {
		Consumer<ModPacket> receiver = CLIENT_RECEIVERS.get(packet.type().id());
		if (receiver != null) {
			receiver.accept(packet);
		}
	}

	@Override
	public void sendToPlayer(ServerPlayer player, ModPacket packet) {
		// If the client does not know the channel (client without the mod) nothing is sent.
		if (player.connection != null && player.connection.hasChannel(packet.type())) {
			PacketDistributor.sendToPlayer(player, packet);
		}
	}

	@Override
	public boolean canSendTo(ServerPlayer player, ModPacketType<?> type) {
		return player.connection != null && player.connection.hasChannel(type.type());
	}

	// ------------------------------------------------------------------ environment

	@Override
	public Path configDir() {
		return FMLPaths.CONFIGDIR.get();
	}

	@Override
	public boolean modLoaded(String modId) {
		return ModList.get().isLoaded(modId);
	}
}
*///?}
