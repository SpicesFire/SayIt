package com.spicesfire.sayitenglish.platform.forge;

//? forge {
/*import com.spicesfire.sayitenglish.SayIt;
import com.spicesfire.sayitenglish.client.SayItClient;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
//? if >=26 {
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
//?}

/^*
 * Forge entrypoint (26.3 and 1.20.1). The order is the same as on Fabric: {@link SayIt#records()} →
 * {@link SayIt#init()} → (26.3: network channels are built) → on the physical client only {@link SayItClient#init()}.
 *
 * <p>Forge freezes registries outside {@code RegisterEvent}: here {@code records()} only
 * attaches listeners, the registered-object fields are filled in the register event.
 ^/
@Mod(SayIt.MOD_ID)
public class ForgeEntrypoint {
	//? if >=26 {
	public ForgeEntrypoint(FMLJavaModLoadingContext context) {
		ForgePlatform.bootstrap(context);
	//?} else {
	/^public ForgeEntrypoint() {
		ForgePlatform.bootstrap();
	^///?}
		SayIt.records();
		SayIt.init();
		//? if >=26 {
		ForgePlatform.setupChannels();
		//?}
		if (FMLEnvironment.dist == Dist.CLIENT) {
			ForgeClientPlatform.bootstrap();
			SayItClient.init();
		}
	}
}
*///?}
