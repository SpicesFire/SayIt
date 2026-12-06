package com.spicesfire.sayitenglish.platform.fabric;

//? fabric {
import com.spicesfire.sayitenglish.client.SayItClient;

import net.fabricmc.api.ClientModInitializer;

/** Fabric "client" entrypoint: common client setup ({@link SayItClient#init()}). */
public class FabricClientEntrypoint implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		SayItClient.init();
	}
}
//?}
