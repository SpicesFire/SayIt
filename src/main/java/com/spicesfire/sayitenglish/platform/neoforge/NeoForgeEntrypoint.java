package com.spicesfire.sayitenglish.platform.neoforge;

//? neoforge {
/*import com.spicesfire.sayitenglish.SayIt;
import com.spicesfire.sayitenglish.client.SayItClient;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

/^*
 * NeoForge entrypoint (26.3 and 1.21.1). The order is the same as on Fabric: {@link SayIt#records()} →
 * {@link SayIt#init()} → on the physical client only {@link SayItClient#init()}.
 *
 * <p>NeoForge freezes registries outside {@code RegisterEvent}: here {@code records()}
 * only attaches listeners, the registered-object fields are filled in the register event.
 * Client setup also runs BEFORE registration; registered objects are only handed to it through suppliers.
 ^/
@Mod(SayIt.MOD_ID)
public class NeoForgeEntrypoint {
	public NeoForgeEntrypoint(IEventBus modBus, ModContainer container, Dist dist) {
		NeoForgePlatform.bootstrap(modBus);
		SayIt.records();
		SayIt.init();
		if (dist.isClient()) {
			NeoForgeClientPlatform.bootstrap(modBus, container);
			SayItClient.init();
		}
	}
}
*///?}
