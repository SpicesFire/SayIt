package com.spicesfire.sayitenglish.platform;

import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/**
 * Helper that registers objects in a registry (item, sound, entity type…). {@link Platform#register}
 * hands it out at the right moment: immediately on Fabric, inside that registry's register event on NeoForge/Forge.
 * The registered object is returned so the caller can store it in its own field.
 */
public interface Registrar<T> {
	/** The key of the registry this helper writes to. */
	ResourceKey<? extends Registry<T>> registryKey();

	/** Registers {@code value} under {@code key} and returns it. */
	<V extends T> V register(ResourceKey<T> key, V value);

	/** Shortcut: builds a key from the id and registers. */
	default <V extends T> V register(Identifier name, V value) {
		return register(ResourceKey.create(registryKey(), name), value);
	}
}
