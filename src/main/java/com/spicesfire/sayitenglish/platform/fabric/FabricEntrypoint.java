package com.spicesfire.sayitenglish.platform.fabric;

//? fabric {
import com.spicesfire.sayitenglish.SayIt;

import net.fabricmc.api.ModInitializer;

/** Fabric "main" entrypoint: common registration + game logic ({@link SayIt#init()}). */
public class FabricEntrypoint implements ModInitializer {
	@Override
	public void onInitialize() {
		SayIt.records(); // on Fabric registration happens immediately
		SayIt.init();
	}
}
//?}
