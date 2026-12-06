package com.spicesfire.sayitenglish.platform;

//? if >=1.20.5 {
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
//?} else {
/*import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
*///?}

/**
 * Common type of all of the mod's network packets (loader-independent).
 *
 * <p>1.20.5+: vanilla {@link CustomPacketPayload} (type + StreamCodec). 1.20.1: there is no payload type —
 * the packet carries its own channel id and its buffer writing; reading lives in {@link ModPacketType}.
 */
//? if >=1.20.5 {
public interface ModPacket extends CustomPacketPayload {
}
//?} else {
/*public interface ModPacket {
	/^* The packet's channel id (e.g. {@code sayitenglish:hello}). ^/
	Identifier channel();

	/^* Writes the packet to the buffer. ^/
	void write(FriendlyByteBuf buf);
}
*///?}
