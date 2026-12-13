package com.spicesfire.sayitenglish.platform.fabric;

//? fabric {
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import com.spicesfire.sayitenglish.platform.ModPacket;
import com.spicesfire.sayitenglish.platform.ClientPlatform;
import com.spicesfire.sayitenglish.platform.ModPacketType;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
//? if >=26.1 {
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
//?} else {
/*import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
*///?}
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
//? if <26.4 {
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
//?}
//? if >=1.21.6 {
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
//?} else {
/*import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
*///?}
//? if <1.20.5 {
/*import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;

import net.minecraft.network.FriendlyByteBuf;
*///?}

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

/**
 * Fabric implementation of {@link ClientPlatform}.
 */
public final class FabricClientPlatform implements ClientPlatform {
	/** The settings screen factory read by ModMenu ({@link ModMenuIntegration}). */
	static volatile Function<Screen, Screen> settingsScreen;

	@Override
	@SuppressWarnings("unchecked")
	public <T extends Entity> void entityRenderer(Supplier<? extends EntityType<? extends T>> type,
			EntityRendererProvider<T> factory) {
		//? if >=26.4 {
		/*// 26.4: entity renderers are a client registry, keyed like the entity type
		net.minecraft.core.Registry.register(net.minecraft.client.core.registries.BuiltInClientRegistries.ENTITY_RENDERER,
				net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type.get()), factory);
		*///?} else {
		EntityRendererRegistry.register((EntityType<T>) type.get(), factory);
		//?}
	}

	@Override
	public void hudLayer(Identifier name, HudRenderer renderer) {
		//? if >=26.4 {
		/*HudElementRegistry.addLast(name, g -> renderer.draw(g, g.deltaTracker()));
		*///?} elif >=1.21.6 {
		HudElementRegistry.addLast(name, renderer::draw);
		//?} else {
		/*HudRenderCallback.EVENT.register(renderer::draw);
		*///?}
	}

	@Override
	public void onScreenDrawn(ScreenDrawer drawer) {
		net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((client, screen, w, h) ->
				//? if >=26.4 {
				/*net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterExtract(screen).register((s, g) -> drawer.draw(s, g)));
				*///?} elif >=26.1 {
				net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterExtract(screen).register((s, g, mx, my, d) -> drawer.draw(s, g)));
				//?} else {
				/*net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterRender(screen).register((s, g, mx, my, d) -> drawer.draw(s, g)));
				*///?}
	}

	@Override
	public void onClientTickEnd(Runnable listener) {
		ClientTickEvents.END_CLIENT_TICK.register(client -> listener.run());
	}

	@Override
	public void onWorldLeave(Runnable listener) {
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT
				.register((connection, client) -> client.execute(listener));
	}

	@Override
	public void onItemTooltip(java.util.function.BiConsumer<net.minecraft.world.item.ItemStack, java.util.List<net.minecraft.network.chat.Component>> listener) {
		//? if >=1.20.5 {
		net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT
				.register((stack, context, flag, lines) -> listener.accept(stack, lines));
		//?} else {
		/*net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT
				.register((stack, flag, lines) -> listener.accept(stack, lines));
		*///?}
	}

	@Override
	public <T extends ModPacket> void receivePacket(ModPacketType<T> type, Consumer<T> packetHandler) {
		//? if >=1.20.5 {
		// 1.20.5+: Fabric already calls the receiver on the game's main thread.
		ClientPlayNetworking.registerGlobalReceiver(type.type(), (packet, context) -> packetHandler.accept(packet));
		//?} else {
		/*// 1.20.1: the packet arrives on the Netty thread — the buffer is read there, the work is handed to the main thread.
		ClientPlayNetworking.registerGlobalReceiver(type.channel(), (client, handler, buf, responseSender) -> {
			T packet = type.read(buf);
			client.execute(() -> packetHandler.accept(packet));
		});
		*///?}
	}

	@Override
	public void sendToServer(ModPacket packet) {
		//? if >=1.20.5 {
		ClientPlayNetworking.send(packet);
		//?} else {
		/*FriendlyByteBuf buf = PacketByteBufs.create();
		packet.write(buf);
		ClientPlayNetworking.send(packet.channel(), buf);
		*///?}
	}

	@Override
	public boolean serverHasChannel(ModPacketType<?> type) {
		//? if >=1.20.5 {
		return ClientPlayNetworking.canSend(type.type());
		//?} else {
		/*return ClientPlayNetworking.canSend(type.channel());
		*///?}
	}

	@Override
	@SuppressWarnings({"rawtypes", "unchecked"})
	public void playerLayer(Function<net.minecraft.client.renderer.entity.LivingEntityRenderer, net.minecraft.client.renderer.entity.layers.RenderLayer> factory) {
		//? if >=26.1 {
		net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback.EVENT
				.register((type, renderer, helper, context) -> {
					if (renderer instanceof net.minecraft.client.renderer.entity.player.AvatarRenderer) {
						helper.register(factory.apply(renderer));
					}
				});
		//?} else {
		/*net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback.EVENT
				.register((type, renderer, helper, context) -> {
					if (type == EntityType.PLAYER) {
						helper.register(factory.apply(renderer));
					}
				});
		*///?}
	}

	@Override
	public void registerKey(KeyMapping key) {
		//? if >=26.1 {
		KeyMappingHelper.registerKeyMapping(key);
		//?} else {
		/*KeyBindingHelper.registerKeyBinding(key);
		*///?}
	}

	@Override
	public void settingsScreen(Function<Screen, Screen> factory) {
		settingsScreen = factory;
	}
}
//?}
