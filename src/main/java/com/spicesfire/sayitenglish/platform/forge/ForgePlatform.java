package com.spicesfire.sayitenglish.platform.forge;

//? forge {
/*import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.spicesfire.sayitenglish.SayIt;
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

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.RegisterEvent;
//? if >=26 {
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.eventbus.api.listener.Priority;
import net.minecraftforge.network.Channel;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.payload.PayloadFlow;
//?} else {
/^import net.minecraft.network.FriendlyByteBuf;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
^///?}

/^*
 * Forge implementation of {@link Platform}: 26.3 (ForgeGradle 7, EventBus 7's static {@code BUS} fields)
 * and 1.20.1 (legacy event bus, {@code SimpleChannel}).
 *
 * <ul>
 * <li><b>Registration</b> happens in {@code RegisterEvent}; Forge fires the events in vanilla registry order
 * (sounds → entity types → blocks → items).</li>
 * <li><b>Network, 26.3:</b> one channel ({@code <modid>:main}), built by {@link #setupChannels}
 * AFTER {@code SayIt.init()} (the packet list is known by then).</li>
 * <li><b>Network, 1.20.1:</b> a single {@code SimpleChannel}; every packet travels in an ENVELOPE:
 * channel id + the packet's own buffer format. This way a {@code ModPacketType} (id +
 * reader) is enough to describe a packet type.</li>
 * <li><b>Block breaking:</b> Forge's {@code BreakEvent} fires BEFORE the break; to get Fabric's AFTER semantics
 * the event is noted and forwarded at the start of the next server tick, if the block really changed.</li>
 * </ul>
 ^/
public final class ForgePlatform implements Platform {
	//? if >=26 {
	/^* Network protocol version: bump it if the packet format changes. ^/
	private static final int NETWORK_VERSION = 1;

	private static BusGroup modEventBus;
	private static Channel<CustomPacketPayload> mainChannel;
	//?} else {
	/^// Version 2: INCOMPATIBLE with the index-numbered packet format of the old Forge 1.20.1 port (version 1) (envelope format).
	private static final String NETWORK_VERSION = "2";

	private static IEventBus modEventBus;

	static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(SayIt.id("main"), () -> NETWORK_VERSION,
			version -> NETWORK_VERSION.equals(version) || NetworkRegistry.ABSENT.version().equals(version)
					|| NetworkRegistry.ACCEPTVANILLA.equals(version),
			NETWORK_VERSION::equals);

	// Envelope: channel id + the packet's own format (both directions).
	record Envelope(ModPacket packet) {
	}

	// Channel id → packet type (the reader is looked up here when an envelope is opened).
	private static final Map<Identifier, ModPacketType<?>> TYPES = new ConcurrentHashMap<>();
	// C2S: channel id → server handler.
	private static final Map<Identifier, BiConsumer<ModPacket, ServerPlayer>> SERVER_RECEIVERS = new ConcurrentHashMap<>();
	^///?}

	/^* Packet types sent to the client. ^/
	static final List<ModPacketType<?>> CLIENT_PACKETS = new ArrayList<>();

	private record ServerPacket<T extends ModPacket>(ModPacketType<T> type, BiConsumer<T, ServerPlayer> handler) {
	}

	private static final List<ServerPacket<?>> SERVER_PACKETS = new ArrayList<>();

	/^*
	 * Client receivers: channel id → handler (filled by {@link ForgeClientPlatform}, client only).
	 * A packet with no receiver is silently ignored.
	 ^/
	static final Map<Identifier, Consumer<ModPacket>> CLIENT_RECEIVERS = new ConcurrentHashMap<>();

	/^* Called from the entrypoint, BEFORE {@code SayIt.records()}. ^/
	//? if >=26 {
	static void bootstrap(FMLJavaModLoadingContext context) {
		modEventBus = context.getModBusGroup();
	}
	//?} else {
	/^static void bootstrap() {
		modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
		CHANNEL.messageBuilder(Envelope.class, 0)
				.encoder(ForgePlatform::writeEnvelope)
				.decoder(ForgePlatform::readEnvelope)
				.consumerMainThread(ForgePlatform::handleEnvelope)
				.add();
	}
	^///?}

	//? if >=26 {
	private static BusGroup modEventBus() {
	//?} else {
	/^static IEventBus modEventBus() {
	^///?}
		if (modEventBus == null) {
			throw new IllegalStateException("ForgePlatform.bootstrap(...) was not called");
		}
		return modEventBus;
	}

	// ------------------------------------------------------------------ registration

	@Override
	public <T> void register(ResourceKey<? extends Registry<T>> registryKey, Consumer<Registrar<T>> group) {
		// RegisterEvent fires once per registry; register(registry, …) only runs for the matching registry.
		Consumer<RegisterEvent> listener = event -> event.register(registryKey, helper ->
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
				}));
		//? if >=26 {
		RegisterEvent.getBus(modEventBus()).addListener(listener);
		//?} else {
		/^modEventBus().addListener(EventPriority.NORMAL, false, RegisterEvent.class, listener);
		^///?}
	}

	@Override
	public void registerAttributes(Supplier<? extends EntityType<? extends LivingEntity>> type,
			Supplier<AttributeSupplier.Builder> registerAttributes) {
		Consumer<EntityAttributeCreationEvent> listener = event -> event.put(type.get(), registerAttributes.get().build());
		//? if >=26 {
		EntityAttributeCreationEvent.BUS.addListener(listener);
		//?} else {
		/^modEventBus().addListener(EventPriority.NORMAL, false, EntityAttributeCreationEvent.class, listener);
		^///?}
	}

	@Override
	public void addToTab(ResourceKey<CreativeModeTab> tab, Supplier<List<ItemLike>> items) {
		Consumer<BuildCreativeModeTabContentsEvent> listener = event -> {
			if (tab.equals(event.getTabKey())) {
				for (ItemLike item : items.get()) {
					event.accept(item);
				}
			}
		};
		//? if >=26 {
		BuildCreativeModeTabContentsEvent.BUS.addListener(listener);
		//?} else {
		/^modEventBus().addListener(EventPriority.NORMAL, false, BuildCreativeModeTabContentsEvent.class, listener);
		^///?}
	}

	// ------------------------------------------------------------------ tick

	@Override
	public void onServerTickEnd(Consumer<MinecraftServer> listener) {
		//? if >=26 {
		TickEvent.ServerTickEvent.Post.BUS.addListener(event -> listener.accept(event.server()));
		//?} else {
		/^MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.ServerTickEvent.class, event -> {
			if (event.phase == TickEvent.Phase.END) {
				listener.accept(event.getServer());
			}
		});
		^///?}
	}

	@Override
	public void onLevelTickEnd(Consumer<ServerLevel> listener) {
		//? if >=26 {
		TickEvent.LevelTickEvent.Post.BUS.addListener(event -> {
			if (event.level() instanceof ServerLevel level) {
				listener.accept(level);
			}
		});
		//?} else {
		/^MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.LevelTickEvent.class, event -> {
			if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) {
				listener.accept(level);
			}
		});
		^///?}
	}

	@Override
	public void onServerStopped(Consumer<MinecraftServer> listener) {
		//? if >=26 {
		ServerStoppedEvent.BUS.addListener(event -> listener.accept(event.getServer()));
		//?} else {
		/^MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, ServerStoppedEvent.class,
				event -> listener.accept(event.getServer()));
		^///?}
	}

	// ------------------------------------------------------------------ player events

	/^* Entries to process on the tick after the break event (server thread only). ^/
	private static final List<Runnable> AFTER_BREAK = new ArrayList<>();
	private static boolean breakHooked;

	@Override
	public void onBlockBroken(BlockBroken listener) {
		Consumer<BlockEvent.BreakEvent> register = event -> {
			if (!(event.getLevel() instanceof ServerLevel level) || !(event.getPlayer() instanceof ServerPlayer player)) {
				return;
			}
			BlockPos pos = event.getPos().immutable();
			BlockState state = event.getState();
			BlockEntity blockEntity = level.getBlockEntity(pos);
			AFTER_BREAK.add(() -> {
				if (level.getBlockState(pos) != state) { // really broken (not cancelled)
					listener.onBroken(level, player, pos, state, blockEntity);
				}
			});
		};
		//? if >=26 {
		// MONITOR: if another mod cancelled it the block stays in place and is filtered out next tick.
		BlockEvent.BreakEvent.BUS.addListener(Priority.MONITOR, register);
		//?} else {
		/^MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, BlockEvent.BreakEvent.class, register);
		^///?}
		if (!breakHooked) {
			breakHooked = true;
			//? if >=26 {
			TickEvent.ServerTickEvent.Pre.BUS.addListener(event -> processBroken());
			//?} else {
			/^MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.ServerTickEvent.class, event -> {
				if (event.phase == TickEvent.Phase.START) {
					processBroken();
				}
			});
			^///?}
		}
	}

	private static void processBroken() {
		if (AFTER_BREAK.isEmpty()) {
			return;
		}
		List<Runnable> queue = new ArrayList<>(AFTER_BREAK);
		AFTER_BREAK.clear();
		queue.forEach(Runnable::run);
	}

	@Override
	public void onBlockUse(BlockUse listener) {
		// Like UseBlockCallback: a non-PASS result cancels the interaction and returns that result.
		//? if >=26 {
		PlayerInteractEvent.RightClickBlock.BUS.addListener(event -> {
			InteractionResult result = listener.onUse(event.getEntity(), event.getLevel(), event.getHand(),
					event.getHitVec());
			if (result != InteractionResult.PASS) {
				event.setCancellationResult(result);
				return true;
			}
			return false;
		});
		//?} else {
		/^MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PlayerInteractEvent.RightClickBlock.class, event -> {
			InteractionResult result = listener.onUse(event.getEntity(), event.getLevel(), event.getHand(),
					event.getHitVec());
			if (result != InteractionResult.PASS) {
				event.setCanceled(true);
				event.setCancellationResult(result);
			}
		});
		^///?}
	}

	@Override
	public void onEntityAction(EntityAction listener) {
		//? if >=26 {
		net.minecraftforge.event.entity.player.AttackEntityEvent.BUS.addListener(event -> {
			return listener.blocked(event.getEntity(), event.getTarget(), true);
		});
		// Forge 26 only has the "specific" entity interaction event (it comes first for every right click on one)
		PlayerInteractEvent.EntityInteractSpecific.BUS.addListener(event -> {
			return listener.blocked(event.getEntity(), event.getTarget(), false);
		});
		//?} else {
		/^MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, net.minecraftforge.event.entity.player.AttackEntityEvent.class, event -> {
			if (listener.blocked(event.getEntity(), event.getTarget(), true)) {
				event.setCanceled(true);
			}
		});
		MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PlayerInteractEvent.EntityInteract.class, event -> {
			if (listener.blocked(event.getEntity(), event.getTarget(), false)) {
				event.setCanceled(true);
				event.setCancellationResult(InteractionResult.FAIL);
			}
		});
		^///?}
	}

	@Override
	public void onJoin(Consumer<ServerPlayer> listener) {
		Consumer<PlayerEvent.PlayerLoggedInEvent> d = event -> {
			if (event.getEntity() instanceof ServerPlayer player) {
				listener.accept(player);
			}
		};
		//? if >=26 {
		PlayerEvent.PlayerLoggedInEvent.BUS.addListener(d);
		//?} else {
		/^MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerLoggedInEvent.class, d);
		^///?}
	}

	@Override
	public void onLeave(Consumer<ServerPlayer> listener) {
		Consumer<PlayerEvent.PlayerLoggedOutEvent> d = event -> {
			if (event.getEntity() instanceof ServerPlayer player) {
				listener.accept(player);
			}
		};
		//? if >=26 {
		PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(d);
		//?} else {
		/^MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerLoggedOutEvent.class, d);
		^///?}
	}

	// ------------------------------------------------------------------ commands / loot

	@Override
	public void commands(CommandRegistration listener) {
		Consumer<RegisterCommandsEvent> d = event -> listener.register(event.getDispatcher(), event.getBuildContext(),
				event.getCommandSelection());
		//? if >=26 {
		RegisterCommandsEvent.BUS.addListener(d);
		//?} else {
		/^MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RegisterCommandsEvent.class, d);
		^///?}
	}

	/^*
	 * Forge's {@code LootTableLoadEvent} fires while the table is loaded from JSON; it does not offer Fabric's
	 * "built-in source only" distinction. Pick vanilla table ids only.
	 ^/
	@Override
	public void modifyBuiltinLoot(LootModifier listener) {
		Consumer<LootTableLoadEvent> d = event -> listener.modify(event.getName(),
				pool -> event.getTable().addPool(pool.build()));
		//? if >=26 {
		LootTableLoadEvent.BUS.addListener(d);
		//?} else {
		/^MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LootTableLoadEvent.class, d);
		^///?}
	}

	// ------------------------------------------------------------------ network

	@Override
	public <T extends ModPacket> void clientboundPacket(ModPacketType<T> type) {
		CLIENT_PACKETS.add(type);
		//? if <26 {
		/^TYPES.put(type.channel(), type);
		^///?}
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T extends ModPacket> void serverboundPacket(ModPacketType<T> type, BiConsumer<T, ServerPlayer> handler) {
		SERVER_PACKETS.add(new ServerPacket<>(type, handler));
		//? if <26 {
		/^TYPES.put(type.channel(), type);
		SERVER_RECEIVERS.put(type.channel(), (packet, player) -> handler.accept((T) packet, player));
		^///?}
	}

	/^* The packet's channel id (same as {@link ModPacketType#channel()}). ^/
	static Identifier channelIdOf(ModPacket packet) {
		//? if >=26 {
		return packet.type().id();
		//?} else {
		/^return packet.channel();
		^///?}
	}

	/^* Hands an S2C packet received on the client to its receiver (on the main thread); ignored if there is none. ^/
	static void dispatchOnClient(ModPacket packet) {
		Consumer<ModPacket> receiver = CLIENT_RECEIVERS.get(channelIdOf(packet));
		if (receiver != null) {
			receiver.accept(packet);
		}
	}

	//? if >=26 {
	/^* Builds the mod's single channel — from the entrypoint, AFTER {@code SayIt.init()} (packet lists are complete). ^/
	static void setupChannels() {
		PayloadFlow<RegistryFriendlyByteBuf, CustomPacketPayload> flow = ChannelBuilder.named(SayIt.id("main"))
				.networkProtocolVersion(NETWORK_VERSION)
				.payloadChannel()
				.play()
				.clientbound();
		for (ModPacketType<?> type : CLIENT_PACKETS) {
			flow = addClientbound(flow, type);
		}
		flow = flow.serverbound();
		for (ServerPacket<?> packet : SERVER_PACKETS) {
			flow = addServerbound(flow, packet);
		}
		mainChannel = flow.build();
	}

	private static <T extends ModPacket> StreamCodec<RegistryFriendlyByteBuf, T> codec(ModPacketType<T> type) {
		StreamCodec<? super RegistryFriendlyByteBuf, T> codec = type.codec();
		return codec.cast();
	}

	private static <T extends ModPacket> PayloadFlow<RegistryFriendlyByteBuf, CustomPacketPayload> addClientbound(
			PayloadFlow<RegistryFriendlyByteBuf, CustomPacketPayload> flow, ModPacketType<T> type) {
		// The work runs on the client's main thread (as on Fabric).
		return flow.add(type.type(), codec(type), (packet, context) -> {
			context.enqueueWork(() -> dispatchOnClient(packet));
			context.setPacketHandled(true);
		});
	}

	private static <T extends ModPacket> PayloadFlow<RegistryFriendlyByteBuf, CustomPacketPayload> addServerbound(
			PayloadFlow<RegistryFriendlyByteBuf, CustomPacketPayload> flow, ServerPacket<T> packet) {
		return flow.add(packet.type().type(), codec(packet.type()), (incoming, context) -> {
			ServerPlayer player = context.getSender();
			context.enqueueWork(() -> {
				if (player != null) {
					packet.handler().accept(incoming, player);
				}
			});
			context.setPacketHandled(true);
		});
	}

	/^* The mod's channel (26.3). ^/
	static Channel<CustomPacketPayload> channel() {
		return mainChannel;
	}
	//?} else {
	/^private static void writeEnvelope(Envelope envelope, FriendlyByteBuf buf) {
		buf.writeResourceLocation(envelope.packet().channel());
		envelope.packet().write(buf);
	}

	private static Envelope readEnvelope(FriendlyByteBuf buf) {
		Identifier channelId = buf.readResourceLocation();
		ModPacketType<?> type = TYPES.get(channelId);
		if (type == null) {
			throw new IllegalArgumentException("Unknown packet: " + channelId);
		}
		return new Envelope(type.read(buf));
	}

	// consumerMainThread: the work is already on the game's main thread (client or server).
	private static void handleEnvelope(Envelope envelope, Supplier<NetworkEvent.Context> context) {
		ModPacket packet = envelope.packet();
		if (context.get().getDirection().getReceptionSide().isClient()) {
			dispatchOnClient(packet);
			return;
		}
		ServerPlayer player = context.get().getSender();
		BiConsumer<ModPacket, ServerPlayer> handler = SERVER_RECEIVERS.get(packet.channel());
		if (player != null && handler != null) {
			handler.accept(packet, player);
		}
	}
	^///?}

	@Override
	public void sendToPlayer(ServerPlayer player, ModPacket packet) {
		//? if >=26 {
		Channel<CustomPacketPayload> k = channel();
		if (k != null && player.connection != null && k.isRemotePresent(player.connection.getConnection())) {
			k.send(packet, player.connection.getConnection());
		}
		//?} else {
		/^if (player.connection != null && CHANNEL.isRemotePresent(player.connection.connection)) {
			CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Envelope(packet));
		}
		^///?}
	}

	@Override
	public boolean canSendTo(ServerPlayer player, ModPacketType<?> type) {
		//? if >=26 {
		Channel<CustomPacketPayload> k = channel();
		return k != null && player.connection != null && k.isRemotePresent(player.connection.getConnection());
		//?} else {
		/^return player.connection != null && CHANNEL.isRemotePresent(player.connection.connection);
		^///?}
	}

	// ------------------------------------------------------------------ environment

	@Override
	public Path configDir() {
		return FMLPaths.CONFIGDIR.get();
	}

	@Override
	public boolean modLoaded(String modId) {
		//? if >=26 {
		return ModList.isLoaded(modId);
		//?} else {
		/^return ModList.get().isLoaded(modId);
		^///?}
	}
}
*///?}
