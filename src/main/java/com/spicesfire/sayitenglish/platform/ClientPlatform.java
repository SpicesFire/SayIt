package com.spicesfire.sayitenglish.platform;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
//? if >=26.1 {
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} elif >=1.21 {
/*import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
*///?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/**
 * LOADER FACADE — CLIENT only. Entity renderers, HUD layers, the client tick, S2C packet
 * receivers, keys and the settings screen are registered through here. This interface is only touched from client code
 * ({@code client.SayItClient}); it is never loaded on a dedicated server.
 */
public interface ClientPlatform {
	/** The active loader's client implementation. */
	ClientPlatform I =
			//? if fabric {
			new com.spicesfire.sayitenglish.platform.fabric.FabricClientPlatform();
			//?} elif neoforge {
			/*new com.spicesfire.sayitenglish.platform.neoforge.NeoForgeClientPlatform();
			*///?} else {
			/*new com.spicesfire.sayitenglish.platform.forge.ForgeClientPlatform();
			*///?}

	/** HUD layer renderer (layers are drawn in registration order, ON TOP of the vanilla HUD). */
	@FunctionalInterface
	interface HudRenderer {
		//? if >=26.1 {
		void draw(GuiGraphicsExtractor g, DeltaTracker delta);
		//?} elif >=1.21 {
		/*void draw(GuiGraphics g, DeltaTracker delta);
		*///?} else {
		/*void draw(GuiGraphics g, float partialTick);
		*///?}
	}

	/** Drawn on top of an open screen, after the screen itself. */
	@FunctionalInterface
	interface ScreenDrawer {
		//? if >=26.1 {
		void draw(Screen screen, GuiGraphicsExtractor g);
		//?} else {
		/*void draw(Screen screen, GuiGraphics g);
		*///?}
	}

	/** Draws on top of every screen (the trade screen hides the HUD, the question must stay visible). */
	void onScreenDrawn(ScreenDrawer drawer);

	/**
	 * Binds a renderer to an entity type. The type is given as a SUPPLIER: on NeoForge/Forge client setup
	 * runs BEFORE registration, the type is only read when renderers are registered ({@code RegisterRenderers}).
	 */
	<T extends Entity> void entityRenderer(Supplier<? extends EntityType<? extends T>> type, EntityRendererProvider<T> factory);

	/** Adds a layer to the HUD (at the end). */
	void hudLayer(Identifier name, HudRenderer renderer);

	/** Called at the end of every client tick. */
	void onClientTickEnd(Runnable listener);

	/** The client LEFT a world/server (connection closed): the listener is called on the main thread. */
	void onWorldLeave(Runnable listener);

	/** S2C packet receiver: the handler is called on the game's MAIN thread. */
	<T extends ModPacket> void receivePacket(ModPacketType<T> type, Consumer<T> handler);

	/** Sends a C2S packet to the server . */
	void sendToServer(ModPacket packet);

	/** Does the connected server know this packet (is the mod installed on the server)? */
	boolean serverHasChannel(ModPacketType<?> type);

	/** Adds lines to item tooltips: the listener gets the stack and the tooltip lines (the name is line 0). */
	void onItemTooltip(java.util.function.BiConsumer<net.minecraft.world.item.ItemStack, java.util.List<net.minecraft.network.chat.Component>> listener);

	/**
	 * Adds a render layer to the player renderers (both skin models). The factory gets the renderer (the layer's
	 * parent). Must be called during client setup.
	 */
	@SuppressWarnings("rawtypes")
	void playerLayer(Function<net.minecraft.client.renderer.entity.LivingEntityRenderer, net.minecraft.client.renderer.entity.layers.RenderLayer> factory);

	/** Registers a key mapping. */
	void registerKey(KeyMapping key);

	/**
	 * The "Settings" screen in the mod list: builds the settings screen from the parent screen. On Fabric ModMenu
	 * ({@code platform.fabric.ModMenuIntegration}) reads it; on NeoForge/Forge it is the mod's "Config" button.
	 * On NeoForge/Forge it must be called during mod construction (in the client entrypoint).
	 */
	void settingsScreen(Function<Screen, Screen> factory);
}
