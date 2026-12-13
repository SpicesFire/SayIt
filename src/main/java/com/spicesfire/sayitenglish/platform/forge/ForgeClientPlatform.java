package com.spicesfire.sayitenglish.platform.forge;

//? forge {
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

import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
//? if >=26 {
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.network.Channel;
//?} else {
/^import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
^///?}

/^*
 * Forge implementation of {@link ClientPlatform} (26.3 and 1.20.1). Only loaded on the physical client.
 *
 * <p>Client setup ({@code SayItClient.init()}) runs during mod construction, BEFORE registration: renderers,
 * HUD layers and keys are queued and registered in the matching Forge events. The settings screen must
 * also be bound during setup (while the active mod context exists).
 ^/
public final class ForgeClientPlatform implements ClientPlatform {
	private record RendererEntry<T extends Entity>(Supplier<? extends EntityType<? extends T>> type,
			EntityRendererProvider<T> factory) {
		//? if >=26.4 {
		/^// 26.4: entity renderers are a client registry, keyed like the entity type
		void register(net.minecraftforge.registries.RegisterEvent event) {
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
	static void bootstrap() {
		//? if >=26 {
		//? if >=26.4 {
		/^net.minecraftforge.registries.RegisterEvent.getBus(ForgePlatform.modEventBus()).addListener(event -> RENDERERS.forEach(c -> c.register(event)));
		^///?} else {
		EntityRenderersEvent.RegisterRenderers.BUS.addListener(event -> RENDERERS.forEach(c -> c.register(event)));
		//?}
		// At the end of the root layer stack: registration order = draw order, above the vanilla HUD (like Fabric addLast).
		AddGuiOverlayLayersEvent.BUS.addListener(
				event -> LAYERS.forEach(k -> event.getLayeredDraw().add(k.name(), k.renderer()::draw)));
		RegisterKeyMappingsEvent.BUS.addListener(event -> KEY_MAPPINGS.forEach(event::register));
		EntityRenderersEvent.AddLayers.BUS.addListener(ForgeClientPlatform::addPlayerLayers);
		//?} else {
		/^IEventBus modBus = ForgePlatform.modEventBus();
		modBus.addListener(EventPriority.NORMAL, false, EntityRenderersEvent.RegisterRenderers.class,
				event -> RENDERERS.forEach(c -> c.register(event)));
		// registerAboveAll puts the next one on top: registration order = draw order (like Fabric HudRenderCallback).
		modBus.addListener(EventPriority.NORMAL, false, RegisterGuiOverlaysEvent.class,
				event -> LAYERS.forEach(k -> event.registerAboveAll(k.name().getPath(),
						(gui, graphics, partialTick, width, height) -> k.renderer().draw(graphics, partialTick))));
		modBus.addListener(EventPriority.NORMAL, false, RegisterKeyMappingsEvent.class,
				event -> KEY_MAPPINGS.forEach(event::register));
		modBus.addListener(EventPriority.NORMAL, false, EntityRenderersEvent.AddLayers.class,
				ForgeClientPlatform::addPlayerLayers);
		^///?}
	}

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
		//? if >=26 {
		TickEvent.ClientTickEvent.Post.BUS.addListener(event -> listener.run());
		//?} else {
		/^MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.ClientTickEvent.class, event -> {
			if (event.phase == TickEvent.Phase.END) {
				listener.run();
			}
		});
		^///?}
	}

	@Override
	public void onScreenDrawn(ScreenDrawer drawer) {
		//? if >=26 {
		net.minecraftforge.client.event.ScreenEvent.Render.Post.BUS.addListener(event -> drawer.draw(event.getScreen(), event.getGuiGraphics()));
		//?} else {
		/^MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, net.minecraftforge.client.event.ScreenEvent.Render.Post.class,
				event -> drawer.draw(event.getScreen(), event.getGuiGraphics()));
		^///?}
	}

	@Override
	public void onWorldLeave(Runnable listener) {
		//? if >=26 {
		net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut.BUS
				.addListener(event -> Minecraft.getInstance().execute(listener));
		//?} else {
		/^MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false,
				net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut.class,
				event -> Minecraft.getInstance().execute(listener));
		^///?}
	}

	@Override
	public void onItemTooltip(java.util.function.BiConsumer<net.minecraft.world.item.ItemStack, java.util.List<net.minecraft.network.chat.Component>> listener) {
		//? if >=26 {
		net.minecraftforge.event.entity.player.ItemTooltipEvent.BUS
				.addListener(event -> listener.accept(event.getItemStack(), event.getToolTip()));
		//?} else {
		/^MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false,
				net.minecraftforge.event.entity.player.ItemTooltipEvent.class,
				event -> listener.accept(event.getItemStack(), event.getToolTip()));
		^///?}
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void addPlayerLayers(EntityRenderersEvent.AddLayers event) {
		//? if >=26 {
		for (var skin : event.getModelTypes()) {
			Object renderer = event.getPlayerRenderer(skin);
		//?} else {
		/^for (String skin : event.getSkins()) {
			Object renderer = event.getSkin(skin);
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
		ForgePlatform.CLIENT_RECEIVERS.put(type.channel(), packet -> handler.accept((T) packet));
	}

	@Override
	public void sendToServer(ModPacket packet) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null) {
			return;
		}
		//? if >=26 {
		Channel<CustomPacketPayload> channel = ForgePlatform.channel();
		if (channel != null && channel.isRemotePresent(connection.getConnection())) {
			channel.send(packet, connection.getConnection());
		}
		//?} else {
		/^if (ForgePlatform.CHANNEL.isRemotePresent(connection.getConnection())) {
			ForgePlatform.CHANNEL.sendToServer(new ForgePlatform.Envelope(packet));
		}
		^///?}
	}

	@Override
	public boolean serverHasChannel(ModPacketType<?> type) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null) {
			return false;
		}
		//? if >=26 {
		Channel<CustomPacketPayload> channel = ForgePlatform.channel();
		return channel != null && channel.isRemotePresent(connection.getConnection());
		//?} else {
		/^return ForgePlatform.CHANNEL.isRemotePresent(connection.getConnection());
		^///?}
	}

	/^* Keys are registered in {@code RegisterKeyMappingsEvent}: must be called during mod construction. ^/
	@Override
	public void registerKey(KeyMapping key) {
		KEY_MAPPINGS.add(key);
	}

	@Override
	public void settingsScreen(Function<Screen, Screen> factory) {
		//? if >=26 {
		MinecraftForge.registerConfigScreen(factory);
		//?} else {
		/^ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
				() -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> factory.apply(parent)));
		^///?}
	}
}
*///?}
