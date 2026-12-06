package com.spicesfire.sayitenglish.platform;

import net.minecraft.resources.Identifier;
//? if >=1.20.5 {
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
//?} else {
/*import java.util.function.Function;

import net.minecraft.network.FriendlyByteBuf;
*///?}

/**
 * A packet type's id + (de)serialization — {@link Platform} and {@link ClientPlatform}
 * register packets with it. Each packet class holds one as its {@code PACKET_TYPE} constant.
 *
 * <p>1.20.5+: vanilla {@code CustomPacketPayload.Type} + {@code StreamCodec}.
 * 1.20.1: channel id + a function that reads from the buffer (writing is in the packet itself).
 */
public final class ModPacketType<T extends ModPacket> {
	//? if >=1.20.5 {
	private final CustomPacketPayload.Type<T> type;
	private final StreamCodec<? super RegistryFriendlyByteBuf, T> codec;

	public ModPacketType(CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
		this.type = type;
		this.codec = codec;
	}

	public CustomPacketPayload.Type<T> type() {
		return type;
	}

	public StreamCodec<? super RegistryFriendlyByteBuf, T> codec() {
		return codec;
	}

	public Identifier channel() {
		return type.id();
	}
	//?} else {
	/*private final Identifier channel;
	private final Function<FriendlyByteBuf, T> reader;

	public ModPacketType(Identifier channel, Function<FriendlyByteBuf, T> reader) {
		this.channel = channel;
		this.reader = reader;
	}

	public Identifier channel() {
		return channel;
	}

	/^* Reads the packet from the buffer (called on the network thread). ^/
	public T read(FriendlyByteBuf buf) {
		return reader.apply(buf);
	}
	*///?}
}
