package com.spicesfire.sayitenglish.platform.fabric;

//? fabric {
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * ModMenu entrypoint ("modmenu" entrypoint — only read if ModMenu is installed).
 * The settings screen factory is supplied through {@code ClientPlatform.I.settingsScreen(...)}.
 * With no factory this returns null and ModMenu does not show the "Configure" button — safe when no screen is set.
 */
public class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		var factory = FabricClientPlatform.settingsScreen;
		if (factory == null) {
			return null;
		}
		return factory::apply;
	}
}
//?}
