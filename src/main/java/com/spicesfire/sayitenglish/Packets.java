package com.spicesfire.sayitenglish;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

import com.spicesfire.sayitenglish.platform.ModPacket;
import com.spicesfire.sayitenglish.platform.ModPacketType;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
//? if >=1.20.5 {
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
//?}

/**
 * The mod's packets. Every packet writes/reads itself with {@link FriendlyByteBuf}, so the same code
 * serves 1.20.5+ (StreamCodec) and 1.20.1 (channel + buffer).
 */
public final class Packets {
	private Packets() {
	}

	static <T extends ModPacket> ModPacketType<T> type(String name, BiConsumer<FriendlyByteBuf, T> writer,
			Function<FriendlyByteBuf, T> reader) {
		//? if >=1.20.5 {
		return new ModPacketType<>(new CustomPacketPayload.Type<>(SayIt.id(name)),
				StreamCodec.<FriendlyByteBuf, T>of((buf, v) -> writer.accept(buf, v), reader::apply));
		//?} else {
		/*return new ModPacketType<>(SayIt.id(name), reader);
		*///?}
	}

	/**
	 * S2C: "say this". {@code kind}: word / review / practice / race (subject = item id), number (subject = the
	 * count, arg = the item), color (subject = the dye colour, arg = the item), biome (subject = the biome id) or
	 * sentence. For sentences it is the sentence's language-key stem and {@code arg} names what fills it
	 * ("item:minecraft:stick", "entity:minecraft:zombie" or empty).
	 */
	public record Challenge(int id, String kind, String subject, String arg, int seconds, int passScore) implements ModPacket {
		public static final ModPacketType<Challenge> TYPE = Packets.type("challenge", (b, p) -> p.write(b), Challenge::read);

		public void write(FriendlyByteBuf b) {
			b.writeVarInt(id);
			b.writeUtf(kind);
			b.writeUtf(subject);
			b.writeUtf(arg);
			b.writeVarInt(seconds);
			b.writeVarInt(passScore);
		}

		static Challenge read(FriendlyByteBuf b) {
			return new Challenge(b.readVarInt(), b.readUtf(), b.readUtf(), b.readUtf(), b.readVarInt(), b.readVarInt());
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/** C2S: the outcome of a challenge — the best score reached and what was heard last (for the chat line). */
	/**
	 * A {@link Result} with this id is not an answer: the client tells the server what it supports (score = feature
	 * bits, see Actions). No challenge ever has this id, so an older server just ignores it. A negative score on a real
	 * challenge means "skipped" (the learned language has no such sentence): nothing is kept or punished.
	 */
	public static final int FEATURES_ID = -2026;
	/** Bit of the features result: this client has the furnace sentences (1.3.12). */
	public static final int KNOWS_SMELT = 4;
	/**
	 * 1.3.0: a {@link Result} with this id carries an operator's pass score (Settings › difficulty presets) to the server,
	 * which puts it into every challenge. Sent this way, not as a new packet, so an older server just ignores it.
	 */
	public static final int PASS_SCORE_ID = -2027;
	/** 1.3.1: a {@link Result} with this id carries an operator's unlock rule (score = index in Config.UNLOCKS). */
	public static final int UNLOCK_ID = -2028;
	/** 1.3.2: a {@link Result} with this id asks for an exam (heard = comma list of missed words); older servers ignore it. */
	public static final int EXAM_ID = -2029;
	/** 1.3.2: a {@link Cancel} with this id, sent at join, means the server has 1.3.2 rules (the "mobs" penalty). */
	public static final int SERVER_132_ID = -2030;
	/** 1.3.1: a {@link Practice} with this number asks for an exam; its word is a comma list of missed words to include. */
	public static final int EXAM = 2;

	public record Result(int id, int score, String heard) implements ModPacket {
		public static final ModPacketType<Result> TYPE = Packets.type("result", (b, p) -> p.write(b), Result::read);

		public void write(FriendlyByteBuf b) {
			b.writeVarInt(id);
			b.writeVarInt(score);
			b.writeUtf(heard, 256);
		}

		static Result read(FriendlyByteBuf b) {
			return new Result(b.readVarInt(), b.readVarInt(), b.readUtf(256));
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/**
	 * C2S: the dictionary's "Practice" button — the server answers with a practice challenge. unused = 1 for a quiz;
	 * word = the item the player picked (asked again until it is said right), or "" for a random one.
	 */
	public record Practice(int unused, String word) implements ModPacket {
		public static final ModPacketType<Practice> TYPE = Packets.type("practice", (b, p) -> p.write(b), Practice::read);

		public void write(FriendlyByteBuf b) {
			b.writeVarInt(unused);
			b.writeUtf(word);
		}

		static Practice read(FriendlyByteBuf b) {
			return new Practice(b.readVarInt(), b.readUtf());
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/** S2C: "which language do you want to learn?" — sent on join until the player has chosen. */
	public record AskLanguage(int unused) implements ModPacket {
		public static final ModPacketType<AskLanguage> TYPE = Packets.type("ask_language", (b, p) -> p.write(b), AskLanguage::read);

		public void write(FriendlyByteBuf b) {
			b.writeVarInt(unused);
		}

		static AskLanguage read(FriendlyByteBuf b) {
			return new AskLanguage(b.readVarInt());
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/** C2S: the language the player chose ({@link Languages} code). */
	public record ChooseLanguage(String code) implements ModPacket {
		public static final ModPacketType<ChooseLanguage> TYPE = Packets.type("choose_language", (b, p) -> p.write(b), ChooseLanguage::read);

		public void write(FriendlyByteBuf b) {
			b.writeUtf(code, 16);
		}

		static ChooseLanguage read(FriendlyByteBuf b) {
			return new ChooseLanguage(b.readUtf(16));
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/** C2S: an operator changed the penalty in Settings; the server keeps its own config, so it is sent here. */
	public record SetPenalty(String penalty, boolean rewards, int strikes) implements ModPacket {
		public static final ModPacketType<SetPenalty> TYPE = Packets.type("set_penalty", (b, p) -> p.write(b), SetPenalty::read);

		public void write(FriendlyByteBuf b) {
			b.writeUtf(penalty, 16);
			b.writeBoolean(rewards);
			b.writeVarInt(strikes);
		}

		static SetPenalty read(FriendlyByteBuf b) {
			return new SetPenalty(b.readUtf(16), b.readBoolean(), b.readVarInt());
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/**
	 * C2S (1.1.9): the other server rules from Game rules: answer time, the extra penalty, how often learned items
	 * come back and the chance of a look-at-block question. A server without it simply never hears about them.
	 */
	public record SetRules(int wordSeconds, String extraPenalty, String repeat, int lookChance, boolean reviews, boolean trades,
			boolean creatureLock) implements ModPacket {
		public static final ModPacketType<SetRules> TYPE = Packets.type("set_rules", (b, p) -> p.write(b), SetRules::read);

		public void write(FriendlyByteBuf b) {
			b.writeVarInt(wordSeconds);
			b.writeUtf(extraPenalty, 16);
			b.writeUtf(repeat, 16);
			b.writeVarInt(lookChance);
			b.writeBoolean(reviews);
			b.writeBoolean(trades);
			b.writeBoolean(creatureLock);
		}

		static SetRules read(FriendlyByteBuf b) {
			return new SetRules(b.readVarInt(), b.readUtf(16), b.readUtf(16), b.readVarInt(), b.readBoolean(), b.readBoolean(), b.readBoolean());
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/** C2S (1.2.0): save my progress to a file (load = false, data empty) or load one (load = true, data = gzip JSON). */
	public record ProgressRequest(boolean load, byte[] data) implements ModPacket {
		public static final ModPacketType<ProgressRequest> TYPE = Packets.type("progress_request", (b, p) -> p.write(b), ProgressRequest::read);

		public void write(FriendlyByteBuf b) {
			b.writeBoolean(load);
			b.writeByteArray(data);
		}

		static ProgressRequest read(FriendlyByteBuf b) {
			return new ProgressRequest(b.readBoolean(), b.readByteArray(40000));
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/**
	 * S2C (1.2.0): status 0 = the progress (data = gzip JSON) to save; 1 = loaded (data = number of new words as
	 * text); 2 = only an operator may load progress on this server; 3 = not a SayIt progress file.
	 */
	public record ProgressReply(int status, byte[] data) implements ModPacket {
		public static final ModPacketType<ProgressReply> TYPE = Packets.type("progress_reply", (b, p) -> p.write(b), ProgressReply::read);

		public void write(FriendlyByteBuf b) {
			b.writeVarInt(status);
			b.writeByteArray(data);
		}

		static ProgressReply read(FriendlyByteBuf b) {
			return new ProgressReply(b.readVarInt(), b.readByteArray(1000000));
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/** C2S (1.1.9): this player paused SayIt (true) or goes on (false); sent on join and when toggled. */
	public record SetPause(boolean paused) implements ModPacket {
		public static final ModPacketType<SetPause> TYPE = Packets.type("set_pause", (b, p) -> p.write(b), SetPause::read);

		public void write(FriendlyByteBuf b) {
			b.writeBoolean(paused);
		}

		static SetPause read(FriendlyByteBuf b) {
			return new SetPause(b.readBoolean());
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/**
	 * S2C: the player's progress and language (for the dictionary screen, the HUD and the speech engine). {@code due}
	 * is when each word is reviewed next (epoch ms; -1 = mastered, 0 = not scheduled yet).
	 */
	public record Sync(String language, List<String> words, List<Integer> scores, List<Long> due, List<Integer> steps,
			int sentences, int lost, int streak, int level, List<String> mobs, List<Integer> goals) implements ModPacket {
		public static final ModPacketType<Sync> TYPE = Packets.type("sync", (b, p) -> p.write(b), Sync::read);

		public void write(FriendlyByteBuf b) {
			b.writeUtf(language);
			b.writeVarInt(words.size());
			for (int i = 0; i < words.size(); i++) {
				b.writeUtf(words.get(i));
				b.writeVarInt(scores.get(i));
				b.writeLong(due.get(i));
				b.writeVarInt(steps.get(i));
			}
			b.writeVarInt(sentences);
			b.writeVarInt(lost);
			b.writeVarInt(streak);
			b.writeVarInt(level);
			b.writeVarInt(mobs.size());
			for (String m : mobs) {
				b.writeUtf(m);
			}
			for (int g = 0; g < 3; g++) {
				b.writeVarInt(goals.get(g) + 1);
			}
		}

		static Sync read(FriendlyByteBuf b) {
			String language = b.readUtf();
			int n = b.readVarInt();
			List<String> w = new ArrayList<>(n);
			List<Integer> s = new ArrayList<>(n);
			List<Long> d = new ArrayList<>(n);
			List<Integer> st = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				w.add(b.readUtf());
				s.add(b.readVarInt());
				d.add(b.readLong());
				st.add(b.readVarInt());
			}
			int sentences = b.readVarInt(), lost = b.readVarInt(), streak = b.readVarInt(), level = b.readVarInt();
			int m = b.readVarInt();
			List<String> mobs = new ArrayList<>(m);
			for (int i = 0; i < m; i++) {
				mobs.add(b.readUtf());
			}
			List<Integer> goals = List.of(b.readVarInt() - 1, b.readVarInt() - 1, b.readVarInt() - 1);
			return new Sync(language, w, s, d, st, sentences, lost, streak, level, mobs, goals);
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/** S2C: who wears the crown of the best speaker ("" = nobody). Sent to everyone when it changes and on join. */
	public record Crown(String player) implements ModPacket {
		public static final ModPacketType<Crown> TYPE = Packets.type("crown", (b, p) -> p.write(b), Crown::read);

		public void write(FriendlyByteBuf b) {
			b.writeUtf(player, 64);
		}

		static Crown read(FriendlyByteBuf b) {
			return new Crown(b.readUtf(64));
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/** C2S: the player's own choice whether to wear the crown (Settings). */
	/** C2S: wear the crown or not, and the player's level (-1 = keep it). */
	public record SetCrown(boolean wear, int level) implements ModPacket {
		public static final ModPacketType<SetCrown> TYPE = Packets.type("set_crown", (b, p) -> p.write(b), SetCrown::read);

		public void write(FriendlyByteBuf b) {
			b.writeBoolean(wear);
			b.writeVarInt(level);
		}

		static SetCrown read(FriendlyByteBuf b) {
			return new SetCrown(b.readBoolean(), b.readVarInt());
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/** S2C: the running challenge is over without an answer (someone else won the word race). */
	public record Cancel(int id) implements ModPacket {
		public static final ModPacketType<Cancel> TYPE = Packets.type("cancel", (b, p) -> p.write(b), Cancel::read);

		public void write(FriendlyByteBuf b) {
			b.writeVarInt(id);
		}

		static Cancel read(FriendlyByteBuf b) {
			return new Cancel(b.readVarInt());
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/**
	 * S2C (1.3.6): what the other players are asked right now, for the small list in the corner. Each entry is
	 * "name|language|kind|thing" (thing = item:id, entity:id, biome:id or empty). Sent when it changes; an empty
	 * list clears it. An older client does not know the channel and is never sent it.
	 */
	public record Others(List<String> entries) implements ModPacket {
		public static final ModPacketType<Others> TYPE = Packets.type("others", (b, p) -> p.write(b), Others::read);

		public void write(FriendlyByteBuf b) {
			b.writeVarInt(entries.size());
			for (String e : entries) {
				b.writeUtf(e, 256);
			}
		}

		static Others read(FriendlyByteBuf b) {
			int n = Math.min(b.readVarInt(), 64);
			List<String> e = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				e.add(b.readUtf(256));
			}
			return new Others(e);
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}

	/** C2S (1.3.6): the player picked what they want from a piglin (entity id, item id); the server asks its name. */
	public record Wish(int piglin, String item) implements ModPacket {
		public static final ModPacketType<Wish> TYPE = Packets.type("wish", (b, p) -> p.write(b), Wish::read);

		public void write(FriendlyByteBuf b) {
			b.writeVarInt(piglin);
			b.writeUtf(item, 128);
		}

		static Wish read(FriendlyByteBuf b) {
			return new Wish(b.readVarInt(), b.readUtf(128));
		}

		//? if >=1.20.5 {
		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE.type();
		}
		//?} else {
		/*@Override
		public Identifier channel() {
			return TYPE.channel();
		}
		*///?}
	}
}
