package com.spicesfire.sayitenglish.platform.neoforge;

//? neoforge {
/*import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import com.spicesfire.sayitenglish.platform.ModPacket;
import com.spicesfire.sayitenglish.platform.ClientPlatform;
import com.spicesfire.sayitenglish.platform.ModPacketType;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
//? if >=26.4 {
/^import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
^///?} else {
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
//?}
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
//? if >=26 {
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
//?} else {
/^import net.neoforged.neoforge.network.PacketDistributor;
^///?}

/^*
 * NeoForge implementation of {@link ClientPlatform} (26.3 and 1.21.1). Only loaded on the physical client.
 *
 * <p>Client setup ({@code SayItClient.init()}) runs during mod construction, BEFORE registration. That is why
 * renderers, HUD layers and keys are queued here and registered in the matching NeoForge mod bus
 * events ({@code RegisterRenderers}, {@code RegisterGuiLayersEvent}, {@code RegisterKeyMappingsEvent})
 * — by then the registered objects are populated.
 ^/
public final class NeoForgeClientPlatform implements ClientPlatform {
	private static ModContainer container;

	private record RendererEntry<T extends Entity>(Supplier<? extends EntityType<? extends T>> type,
			EntityRendererProvider<T> factory) {
		//? if >=26.4 {
		/^// 26.4: entity renderers are a client registry, keyed like the entity type
		void register(net.neoforged.neoforge.registries.RegisterEvent event) {
			event.register(net.minecraft.client.core.registries.ClientRegistries.ENTITY_RENDERER,
					net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type.get()), () -> factory);
		}
		^///?} else {
		void register(EntityRenderersEvent.RegisterRenderers event) {
			event.registerEntityRenderer(type.get(), factory);
		}
		//?}
	}

	private record HudLayer(Identifier name, HudRenderer renderer) {
	}

	private static final List<RendererEntry<?>> RENDERERS = new ArrayList<>();
	private static final List<HudLayer> LAYERS = new ArrayList<>();
	private static final List<KeyMapping> KEY_MAPPINGS = new ArrayList<>();
	@SuppressWarnings("rawtypes")
	private static final List<Function<net.minecraft.client.renderer.entity.LivingEntityRenderer, net.minecraft.client.renderer.entity.layers.RenderLayer>> PLAYER_LAYERS = new ArrayList<>();

	/^* Called from the entrypoint (client only), BEFORE {@code SayItClient.init()}. ^/
	static void bootstrap(IEventBus modBus, ModContainer modContainer) {
		container = modContainer;
		//? if >=26.4 {
		/^modBus.addListener(net.neoforged.neoforge.registries.RegisterEvent.class, event -> RENDERERS.forEach(c -> c.register(event)));
		modBus.addListener(RegisterHudLayersEvent.class,
				event -> LAYERS.forEach(k -> event.registerAboveAll(k.name(), g -> k.renderer().draw(g, g.deltaTracker()))));
		^///?} else {
		modBus.addListener(EntityRenderersEvent.RegisterRenderers.class, event -> RENDERERS.forEach(c -> c.register(event)));
		// registerAboveAll puts the next one on top: registration order = draw order (like Fabric addLast).
		modBus.addListener(RegisterGuiLayersEvent.class,
				event -> LAYERS.forEach(k -> event.registerAboveAll(k.name(), k.renderer()::draw)));
		//?}
		modBus.addListener(RegisterKeyMappingsEvent.class, event -> KEY_MAPPINGS.forEach(event::register));
		modBus.addListener(EntityRenderersEvent.AddLayers.class, NeoForgeClientPlatform::addPlayerLayers);
		//? if >=26 {
		modBus.addListener(RegisterClientPayloadHandlersEvent.class, NeoForgeClientPlatform::registerPacketHandlers);
		//?}
	}

	//? if >=26 {
	/^* NeoForge 26.x wants the client handler of every S2C packet here: they all go to the receiver table. ^/
	private static void registerPacketHandlers(RegisterClientPayloadHandlersEvent event) {
		for (ModPacketType<?> type : NeoForgePlatform.CLIENT_PACKETS) {
			registerHandler(event, type);
		}
	}

	private static <T extends ModPacket> void registerHandler(RegisterClientPayloadHandlersEvent event, ModPacketType<T> type) {
		event.register(type.type(), (packet, context) -> NeoForgePlatform.dispatchOnClient(packet));
	}
	//?}

	@Override
	public <T extends Entity> void entityRenderer(Supplier<? extends EntityType<? extends T>> type,
			EntityRendererProvider<T> factory) {
		RENDERERS.add(new RendererEntry<T>(type, factory));
	}

	@Override
	public void hudLayer(Identifier name, HudRenderer renderer) {
		LAYERS.add(new HudLayer(name, renderer));
	}

	@Override
	public void onClientTickEnd(Runnable listener) {
		NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> listener.run());
	}

	@Override
	public void onScreenDrawn(ScreenDrawer drawer) {
		NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.client.event.ScreenEvent.Render.Post.class,
				event -> drawer.draw(event.getScreen(), event.getGuiGraphics()));
	}

	@Override
	public void onWorldLeave(Runnable listener) {
		NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut.class,
				event -> Minecraft.getInstance().execute(listener));
	}

	@Override
	public void onItemTooltip(java.util.function.BiConsumer<net.minecraft.world.item.ItemStack, java.util.List<net.minecraft.network.chat.Component>> listener) {
		NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent.class,
				event -> listener.accept(event.getItemStack(), event.getToolTip()));
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void addPlayerLayers(EntityRenderersEvent.AddLayers event) {
		for (var skin : event.getSkins()) {
			//? if >=26 {
			Object renderer = event.getPlayerRenderer(skin);
			//?} else {
			/^Object renderer = event.getSkin(skin);
			^///?}
			if (renderer instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer living) {
				PLAYER_LAYERS.forEach(f -> living.addLayer(f.apply(living)));
			}
		}
	}

	@Override
	@SuppressWarnings("rawtypes")
	public void playerLayer(Function<net.minecraft.client.renderer.entity.LivingEntityRenderer, net.minecraft.client.renderer.entity.layers.RenderLayer> factory) {
		PLAYER_LAYERS.add(factory);
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T extends ModPacket> void receivePacket(ModPacketType<T> type, Consumer<T> handler) {
		NeoForgePlatform.CLIENT_RECEIVERS.put(type.channel(), packet -> handler.accept((T) packet));
	}

	@Override
	public void sendToServer(ModPacket packet) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null || !connection.hasChannel(packet.type())) {
			return; // the mod is not on the server (or an old version): nowhere to send
		}
		//? if >=26 {
		ClientPacketDistributor.sendToServer(packet);
		//?} else {
		/^PacketDistributor.sendToServer(packet);
		^///?}
	}

	@Override
	public boolean serverHasChannel(ModPacketType<?> type) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		return connection != null && connection.hasChannel(type.type());
	}

	/^* Keys are registered in {@code RegisterKeyMappingsEvent}: must be called during mod construction. ^/
	@Override
	public void registerKey(KeyMapping key) {
		KEY_MAPPINGS.add(key);
	}

	@Override
	public void settingsScreen(Function<Screen, Screen> factory) {
		container.registerExtensionPoint(IConfigScreenFactory.class,
				(IConfigScreenFactory) (mod, parent) -> factory.apply(parent));
	}
}
*///?}
