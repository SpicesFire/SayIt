package com.spicesfire.sayitenglish;

//? if >=26.4 {
/*import net.minecraft.commands.arguments.StringArgument;
*///?} else {
import com.mojang.brigadier.arguments.StringArgumentType;
//?}
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.spicesfire.sayitenglish.platform.Platform;

import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;

/**
 * The mod's common (loader-independent) core. The loader entrypoint first calls {@link #records()},
 * then {@link #init()}. Game code only talks to {@link Platform}; it never imports Fabric/Forge/NeoForge.
 */
public final class SayIt {
	public static final String MOD_ID = "sayitenglish";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static final ResourceKey<Item> DICTIONARY_KEY = ResourceKey.create(Registries.ITEM, id("pocket_dictionary"));
	/** Filled when registration runs (immediately on Fabric, in the register event on NeoForge/Forge). */
	public static Item DICTIONARY;

	private static final ResourceKey<CreativeModeTab> TOOLS =
			ResourceKey.create(Registries.CREATIVE_MODE_TAB, Compat.mc("tools_and_utilities"));

	private SayIt() {
	}

	/** Registration, in vanilla registry order: blocks → items. */
	public static void records() {
		Platform p = Platform.I;
		p.<Item>register(Registries.ITEM, k -> DICTIONARY = k.register(DICTIONARY_KEY,
				new DictionaryItem(Compat.itemProperties(DICTIONARY_KEY).stacksTo(1))));
	}

	/** Game logic: events, commands, network. */
	public static void init() {
		Platform p = Platform.I;
		p.addToTab(TOOLS, () -> List.of(DICTIONARY));

		p.clientboundPacket(Packets.Challenge.TYPE);
		p.clientboundPacket(Packets.Sync.TYPE);
		p.clientboundPacket(Packets.AskLanguage.TYPE);
		p.clientboundPacket(Packets.Crown.TYPE);
		p.clientboundPacket(Packets.Cancel.TYPE);
		p.clientboundPacket(Packets.ProgressReply.TYPE);
		p.clientboundPacket(Packets.Others.TYPE);
		ChallengeManager.init();

		p.commands((dispatcher, buildContext, selection) -> {
			var root = dispatcher.register(Commands.literal(MOD_ID)
				.then(Commands.literal("stats").executes(ctx -> {
					ServerPlayer player = ctx.getSource().getPlayerOrException();
					Progress pr = ChallengeManager.progress(player);
					ctx.getSource().sendSuccess(() -> Component.translatable("sayitenglish.chat.stats",
							pr.words().size(), pr.sentences, pr.lost), false);
					return 1;
				}))
				// 1.3.3: the run tally (time, asked, items lost, deaths, the hardest word); it also shows when the dragon dies
				.then(Commands.literal("run").executes(ctx -> ChallengeManager.tally(ctx.getSource().getPlayerOrException(), false))
						.then(Commands.literal("reset").executes(ctx -> ChallengeManager.resetRun(ctx.getSource().getPlayerOrException()))))
				.then(Commands.literal("practice").executes(ctx -> {
					ChallengeManager.requestPractice(ctx.getSource().getPlayerOrException());
					return 1;
				}))
				// 1.3.1: a short exam about your words right now (it also comes by itself every few minutes)
				.then(Commands.literal("exam").executes(ctx -> ChallengeManager.startExam(ctx.getSource().getPlayerOrException(), "")))
				.then(Commands.literal("top").executes(ctx -> {
					List<Component> lines = ChallengeManager.top(ctx.getSource().getServer());
					ctx.getSource().sendSuccess(() -> Component.translatable(
							lines.isEmpty() ? "sayitenglish.chat.top_empty" : "sayitenglish.chat.top_title"), false);
					for (Component line : lines) {
						ctx.getSource().sendSuccess(() -> line, false);
					}
					return lines.size();
				}))
				.then(Commands.literal("race").executes(ctx -> {
					ServerPlayer player = ctx.getSource().getPlayerOrException();
					if (!ChallengeManager.isOp(player)) {
						ctx.getSource().sendFailure(Component.translatable("sayitenglish.chat.op_only"));
						return 0;
					}
					int n = ChallengeManager.startRace(ctx.getSource().getServer());
					if (n <= 0) {
						ctx.getSource().sendFailure(Component.translatable(
								n < 0 ? "sayitenglish.chat.race_running" : "sayitenglish.chat.race_nobody"));
					}
					return Math.max(0, n);
				}))
				.then(Commands.literal("review").executes(ctx -> {
					ServerPlayer player = ctx.getSource().getPlayerOrException();
					if (!ChallengeManager.isOp(player)) {
						ctx.getSource().sendFailure(Component.translatable("sayitenglish.chat.op_only"));
						return 0;
					}
					if (!ChallengeManager.reviewNow(player)) {
						ctx.getSource().sendFailure(Component.translatable("sayitenglish.chat.review_none"));
						return 0;
					}
					return 1;
				}))
				.then(Commands.literal("devmode").executes(ctx -> {
					ServerPlayer player = ctx.getSource().getPlayerOrException();
					if (!ChallengeManager.isOp(player)) {
						ctx.getSource().sendFailure(Component.translatable("sayitenglish.chat.op_only"));
						return 0;
					}
					int n = ChallengeManager.devMode(player);
					ctx.getSource().sendSuccess(() -> Component.literal(n > 0
							? "[SayIt dev] " + n + " test questions, 10 s each. Nothing is kept or punished."
							: "[SayIt dev] choose a language first"), false);
					return n;
				}))
				// /sayit ask <players> <stem> [item]: a modpack's own sentence (sayitenglish.s.<stem>.<n> in a resource pack)
				.then(Commands.literal("ask").requires(gamemaster())
						.then(Commands.argument("players", net.minecraft.commands.arguments.EntityArgument.players())
								.then(Commands.argument("stem", word())
										.executes(ctx -> ask(ctx, null))
										.then(Commands.argument("item", greedy())
												.executes(ctx -> ask(ctx, string(ctx, "item")))))))
				.then(Commands.literal("reset").executes(ctx -> {
					ChallengeManager.reset(ctx.getSource().getPlayerOrException());
					ctx.getSource().sendSuccess(() -> Component.translatable("sayitenglish.chat.reset"), false);
					return 1;
				})));
			// 1.3.9: the short name the messages and the store page always used
			dispatcher.register(Commands.literal("sayit").redirect(root));
		});

		LOGGER.info("{} loaded", MOD_ID);
	}

	/** Command blocks, functions, the console and operators (permission level 2). */
	private static java.util.function.Predicate<net.minecraft.commands.CommandSourceStack> gamemaster() {
		//? if >1.21.10 {
		// vanilla's own check: 26.4 refuses any other predicate and the server does not start
		return Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(
				net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER));
		//?} else {
		/*return source -> source.hasPermission(2);
		*///?}
	}

	// 26.4 only takes vanilla's own argument types: with Brigadier's string type the server does not start
	//? if >=26.4 {
	/*private static com.mojang.brigadier.arguments.ArgumentType<String> word() {
		return StringArgument.word();
	}

	private static com.mojang.brigadier.arguments.ArgumentType<String> greedy() {
		return StringArgument.greedyString();
	}

	private static String string(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> ctx, String name) {
		return StringArgument.getString(ctx, name);
	}
	*///?} else {
	private static com.mojang.brigadier.arguments.ArgumentType<String> word() {
		return StringArgumentType.word();
	}

	private static com.mojang.brigadier.arguments.ArgumentType<String> greedy() {
		return StringArgumentType.greedyString();
	}

	private static String string(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> ctx, String name) {
		return StringArgumentType.getString(ctx, name);
	}
	//?}

	private static final java.util.regex.Pattern STEM = java.util.regex.Pattern.compile("[a-z0-9_.]{1,64}");

	/** Runs /sayit ask for every selected player; the result is how many were asked (for command blocks and functions). */
	private static int ask(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> ctx,
			String item) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		String stem = string(ctx, "stem");
		var source = ctx.getSource();
		if (!STEM.matcher(stem).matches()) {
			source.sendFailure(Component.literal("SayIt: the sentence name may only use a-z, 0-9, _ and . (keys: sayitenglish.s.<name>.0, .1 …)"));
			return 0;
		}
		int asked = 0;
		for (ServerPlayer player : net.minecraft.commands.arguments.EntityArgument.getPlayers(ctx, "players")) {
			int r = ChallengeManager.ask(player, stem, item);
			if (r == 1) {
				asked++;
			} else if (r == -3) {
				source.sendFailure(Component.literal("SayIt: unknown item " + item));
				return 0;
			} else {
				String why = r == 0 ? "is answering another question, try again later"
						: r == -2 ? "has a SayIt older than 1.3.0" : "has no language chosen yet or paused SayIt";
				source.sendFailure(Component.literal("SayIt: " + player.getName().getString() + " " + why));
			}
		}
		int n = asked;
		if (n > 0) {
			source.sendSuccess(() -> Component.literal("SayIt: asked " + n + " player(s) the sentence " + stem), true);
		}
		return n;
	}

	public static Identifier id(String path) {
		//? if >=1.21 {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
		//?} else {
		/*return new Identifier(MOD_ID, path);
		*///?}
	}
}
