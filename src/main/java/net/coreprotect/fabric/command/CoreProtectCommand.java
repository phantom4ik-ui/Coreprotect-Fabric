package net.coreprotect.fabric.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.coreprotect.fabric.CoreProtectFabric;
import net.coreprotect.fabric.db.DatabaseManager;
import net.coreprotect.fabric.engine.PermissionUtil;
import net.coreprotect.fabric.engine.RollbackEngine;
import net.coreprotect.fabric.hooks.LogRecorder;
import net.coreprotect.fabric.lang.Messages;
import net.coreprotect.fabric.model.QueryFilter;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

public final class CoreProtectCommand {
	private static final List<String> PARAM_HINTS = List.of(
			"u:", "t:", "r:", "a:", "b:", "e:", "w:", "#preview", "#count", "#silent", "#global", "#world"
	);
	private static final List<String> ACTION_HINTS = List.of(
			"block", "+block", "-block", "container", "+container", "-container",
			"click", "kill", "sign", "chat", "command", "session", "item",
			"explode", "burn", "flow", "decay", "fall", "piston"
	);
	private static final List<String> TIME_HINTS = List.of("10m", "30m", "1h", "6h", "1d", "7d", "30d");

	private CoreProtectCommand() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			registerRoot(dispatcher, "co");
			registerRoot(dispatcher, "core");
			registerRoot(dispatcher, "coreprotect");
		});
	}

	private static void registerRoot(CommandDispatcher<CommandSourceStack> dispatcher, String literal) {
		LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(literal)
				.requires(src -> PermissionUtil.has(src, "coreprotect.co"))
				.executes(ctx -> sendHelp(ctx.getSource()));

		// /co help
		root.then(Commands.literal("help").executes(ctx -> sendHelp(ctx.getSource())));

		// /co inspect | i
		root.then(Commands.literal("inspect")
				.requires(src -> PermissionUtil.has(src, "coreprotect.inspect"))
				.executes(CoreProtectCommand::handleInspect));
		root.then(Commands.literal("i")
				.requires(src -> PermissionUtil.has(src, "coreprotect.inspect"))
				.executes(CoreProtectCommand::handleInspect));

		// /co lookup | l
		LiteralArgumentBuilder<CommandSourceStack> lookupCmd = Commands.literal("lookup")
				.requires(src -> PermissionUtil.has(src, "coreprotect.lookup"))
				.executes(ctx -> handleLookup(ctx.getSource(), ""))
				.then(Commands.argument("params", StringArgumentType.greedyString())
						.suggests(CoreProtectCommand::suggestParams)
						.executes(ctx -> handleLookup(ctx.getSource(), StringArgumentType.getString(ctx, "params"))));
		root.then(lookupCmd);

		LiteralArgumentBuilder<CommandSourceStack> lAlias = Commands.literal("l")
				.requires(src -> PermissionUtil.has(src, "coreprotect.lookup"))
				.executes(ctx -> handleLookup(ctx.getSource(), ""))
				.then(Commands.argument("params", StringArgumentType.greedyString())
						.suggests(CoreProtectCommand::suggestParams)
						.executes(ctx -> handleLookup(ctx.getSource(), StringArgumentType.getString(ctx, "params"))));
		root.then(lAlias);

		// /co near [radius]
		root.then(Commands.literal("near")
				.requires(src -> PermissionUtil.has(src, "coreprotect.lookup.near"))
				.executes(ctx -> handleNear(ctx.getSource(), CoreProtectFabric.getConfig().defaultNearRadius))
				.then(Commands.argument("radius", IntegerArgumentType.integer(1, 150))
						.executes(ctx -> handleNear(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "radius")))));

		// /co rollback | rb
		root.then(Commands.literal("rollback")
				.requires(src -> PermissionUtil.has(src, "coreprotect.rollback"))
				.then(Commands.argument("params", StringArgumentType.greedyString())
						.suggests(CoreProtectCommand::suggestParams)
						.executes(ctx -> handleRollbackOrRestore(ctx.getSource(), StringArgumentType.getString(ctx, "params"), false))));
		root.then(Commands.literal("rb")
				.requires(src -> PermissionUtil.has(src, "coreprotect.rollback"))
				.then(Commands.argument("params", StringArgumentType.greedyString())
						.suggests(CoreProtectCommand::suggestParams)
						.executes(ctx -> handleRollbackOrRestore(ctx.getSource(), StringArgumentType.getString(ctx, "params"), false))));

		// /co restore | rs
		root.then(Commands.literal("restore")
				.requires(src -> PermissionUtil.has(src, "coreprotect.restore"))
				.then(Commands.argument("params", StringArgumentType.greedyString())
						.suggests(CoreProtectCommand::suggestParams)
						.executes(ctx -> handleRollbackOrRestore(ctx.getSource(), StringArgumentType.getString(ctx, "params"), true))));
		root.then(Commands.literal("rs")
				.requires(src -> PermissionUtil.has(src, "coreprotect.restore"))
				.then(Commands.argument("params", StringArgumentType.greedyString())
						.suggests(CoreProtectCommand::suggestParams)
						.executes(ctx -> handleRollbackOrRestore(ctx.getSource(), StringArgumentType.getString(ctx, "params"), true))));

		// /co apply
		root.then(Commands.literal("apply")
				.requires(src -> PermissionUtil.has(src, "coreprotect.rollback"))
				.executes(CoreProtectCommand::handleApply));

		// /co cancel
		root.then(Commands.literal("cancel")
				.requires(src -> PermissionUtil.has(src, "coreprotect.rollback"))
				.executes(ctx -> {
					CoreProtectFabric.getRollbackEngine().cancelPreviewOrTasks(ctx.getSource());
					return 1;
				}));

		// /co undo
		root.then(Commands.literal("undo")
				.requires(src -> PermissionUtil.has(src, "coreprotect.rollback"))
				.executes(ctx -> {
					CoreProtectFabric.getRollbackEngine().undoLast(ctx.getSource());
					return 1;
				}));

		// /co teleport | tp <world> <x> <y> <z>
		LiteralArgumentBuilder<CommandSourceStack> tpCmd = Commands.literal("teleport")
				.requires(src -> PermissionUtil.has(src, "coreprotect.teleport"))
				.then(Commands.argument("world", StringArgumentType.string())
						.then(Commands.argument("x", DoubleArgumentType.doubleArg())
								.then(Commands.argument("y", DoubleArgumentType.doubleArg())
										.then(Commands.argument("z", DoubleArgumentType.doubleArg())
												.executes(CoreProtectCommand::handleTeleport)))));
		root.then(tpCmd);

		LiteralArgumentBuilder<CommandSourceStack> tpAlias = Commands.literal("tp")
				.requires(src -> PermissionUtil.has(src, "coreprotect.teleport"))
				.then(Commands.argument("world", StringArgumentType.string())
						.then(Commands.argument("x", DoubleArgumentType.doubleArg())
								.then(Commands.argument("y", DoubleArgumentType.doubleArg())
										.then(Commands.argument("z", DoubleArgumentType.doubleArg())
												.executes(CoreProtectCommand::handleTeleport)))));
		root.then(tpAlias);

		// /co purge <t:time>
		root.then(Commands.literal("purge")
				.requires(src -> PermissionUtil.has(src, "coreprotect.purge"))
				.then(Commands.argument("time", StringArgumentType.greedyString())
						.executes(ctx -> handlePurge(ctx.getSource(), StringArgumentType.getString(ctx, "time")))));

		// /co status | version
		root.then(Commands.literal("status")
				.requires(src -> PermissionUtil.has(src, "coreprotect.status"))
				.executes(ctx -> handleStatus(ctx.getSource())));
		root.then(Commands.literal("version")
				.requires(src -> PermissionUtil.has(src, "coreprotect.status"))
				.executes(ctx -> handleStatus(ctx.getSource())));

		// /co reload
		root.then(Commands.literal("reload")
				.requires(src -> PermissionUtil.has(src, "coreprotect.reload"))
				.executes(ctx -> {
					CoreProtectFabric.reloadConfig();
					ctx.getSource().sendSuccess(() -> Messages.success(
							"Конфигурация CoreProtect Fabric перезагружена.",
							"CoreProtect Fabric configuration reloaded."
					), true);
					return 1;
				}));

		dispatcher.register(root);
	}

	private static int handleInspect(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			ctx.getSource().sendFailure(Messages.error("Только для игроков.", "Players only."));
			return 0;
		}
		CoreProtectFabric.getInspector().toggleInspector(player);
		return 1;
	}

	private static int handleLookup(CommandSourceStack source, String rawParams) {
		String trimmed = rawParams.trim();
		// Support /co l <page> and /co l <page>:<lines>
		if (trimmed.matches("\\d+(?::\\d+)?")) {
			String[] parts = trimmed.split(":");
			int page = Integer.parseInt(parts[0]);
			Integer lines = parts.length > 1 ? Integer.parseInt(parts[1]) : null;
			CoreProtectFabric.getInspector().runLookupPage(source, page, lines);
			return 1;
		}
		try {
			QueryFilter filter = FilterParser.parse(source, trimmed, false);
			CoreProtectFabric.getInspector().runLookup(source, filter, true);
			return 1;
		} catch (FilterParser.ParseException e) {
			source.sendFailure(Messages.error("Неверные параметры: " + e.getMessage(), "Invalid parameters: " + e.getMessage()));
			return 0;
		}
	}

	private static int handleNear(CommandSourceStack source, int radius) {
		QueryFilter filter = new QueryFilter();
		filter.setWorld(LogRecorder.worldKey(source.getLevel()));
		filter.setOrigin(BlockPos.containing(source.getPosition()));
		filter.setRadius(Math.min(radius, CoreProtectFabric.getConfig().maxRadius));
		filter.setPageSize(CoreProtectFabric.getConfig().defaultLinesPerPage);
		CoreProtectFabric.getInspector().runLookup(source, filter, true);
		return 1;
	}

	private static int handleRollbackOrRestore(CommandSourceStack source, String rawParams, boolean restore) {
		try {
			QueryFilter filter = FilterParser.parse(source, rawParams, true);
			CoreProtectFabric.getRollbackEngine().startRollbackOrRestore(source, filter, restore);
			return 1;
		} catch (FilterParser.ParseException e) {
			source.sendFailure(Messages.error("Неверные параметры: " + e.getMessage(), "Invalid parameters: " + e.getMessage()));
			return 0;
		}
	}

	private static int handleApply(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			ctx.getSource().sendFailure(Messages.error("Только для игроков.", "Players only."));
			return 0;
		}
		CoreProtectFabric.getRollbackEngine().applyPreview(player);
		return 1;
	}

	private static int handleTeleport(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			ctx.getSource().sendFailure(Messages.error("Только для игроков.", "Players only."));
			return 0;
		}
		String world = StringArgumentType.getString(ctx, "world");
		double x = DoubleArgumentType.getDouble(ctx, "x");
		double y = DoubleArgumentType.getDouble(ctx, "y");
		double z = DoubleArgumentType.getDouble(ctx, "z");

		ServerLevel target = RollbackEngine.resolveLevel(ctx.getSource().getServer(), world);
		if (target == null) {
			ctx.getSource().sendFailure(Messages.error("Мир не найден: " + world, "World not found: " + world));
			return 0;
		}
		player.teleportTo(target, x + 0.5, y + 0.5, z + 0.5, Set.of(), player.getYRot(), player.getXRot(), false);
		ctx.getSource().sendSuccess(() -> Messages.info(
				"Телепортация в (" + (int) x + ", " + (int) y + ", " + (int) z + ") [" + Messages.shortWorld(world) + "]",
				"Teleported to (" + (int) x + ", " + (int) y + ", " + (int) z + ") [" + Messages.shortWorld(world) + "]"
		), false);
		return 1;
	}

	private static int handlePurge(CommandSourceStack source, String rawTime) {
		String clean = rawTime.trim();
		if (clean.toLowerCase(Locale.ROOT).startsWith("t:")) {
			clean = clean.substring(2);
		} else if (clean.toLowerCase(Locale.ROOT).startsWith("time:")) {
			clean = clean.substring(5);
		}
		long seconds;
		try {
			seconds = FilterParser.parseDurationSeconds(clean);
		} catch (FilterParser.ParseException e) {
			source.sendFailure(Messages.error(
					"Укажите время, например: /co purge t:30d",
					"Specify a valid duration, e.g.: /co purge t:30d"
			));
			return 0;
		}
		long cutoff = (System.currentTimeMillis() / 1000L) - seconds;
		DatabaseManager db = CoreProtectFabric.getDatabase();
		MinecraftServer server = source.getServer();
		source.sendSuccess(() -> Messages.info("Очистка старых записей запущена...", "Data purge started..."), true);

		Thread.ofVirtual().name("CoreProtect-Fabric-Purge").start(() -> {
			try {
				if (CoreProtectFabric.getQueue() != null) {
					CoreProtectFabric.getQueue().flushNowSync();
				}
				int deleted = db.purgeOlderThan(cutoff);
				server.execute(() -> source.sendSuccess(() -> Messages.success(
						"Очистка завершена. Удалено записей: " + deleted,
						"Purge completed. Rows deleted: " + deleted
				), true));
			} catch (Exception e) {
				CoreProtectFabric.LOGGER.error("Purge failed", e);
				server.execute(() -> source.sendFailure(Messages.error("Ошибка очистки: " + e.getMessage(), "Purge failed: " + e.getMessage())));
			}
		});
		return 1;
	}

	private static int handleStatus(CommandSourceStack source) {
		DatabaseManager db = CoreProtectFabric.getDatabase();
		if (db == null) {
			source.sendFailure(Messages.error("База данных не открыта.", "Database not open."));
			return 0;
		}
		try {
			DatabaseManager.DbStats stats = db.getStats();
			int pending = CoreProtectFabric.getQueue() != null ? CoreProtectFabric.getQueue().getPendingCount() : 0;
			long flushed = CoreProtectFabric.getQueue() != null ? CoreProtectFabric.getQueue().getTotalFlushed() : 0;
			int tasks = CoreProtectFabric.getRollbackEngine() != null ? CoreProtectFabric.getRollbackEngine().getActiveTaskCount() : 0;
			String sizeMb = String.format(Locale.ROOT, "%.2f MB", stats.fileSizeBytes() / (1024.0 * 1024.0));

			source.sendSuccess(() -> Messages.header("Статус", "Status"), false);
			source.sendSuccess(() -> line("Версия / Version: ", "CoreProtect Fabric 25.0+26.3 (Minecraft 26.3)"), false);
			source.sendSuccess(() -> line("База данных / Database: ", "SQLite WAL (" + sizeMb + ")"), false);
			source.sendSuccess(() -> line("Всего записей / Total logs: ", String.valueOf(stats.totalLogs())), false);
			source.sendSuccess(() -> line("Очередь / Consumer queue: ", pending + " pending (" + flushed + " flushed)"), false);
			source.sendSuccess(() -> line("Акторы / Миры / Материалы: ", stats.actors() + " / " + stats.worlds() + " / " + stats.materials()), false);
			source.sendSuccess(() -> line("Активных откатов / Tasks: ", String.valueOf(tasks)), false);
		} catch (Exception e) {
			source.sendFailure(Messages.error("Ошибка чтения статуса: " + e.getMessage(), "Status error: " + e.getMessage()));
			return 0;
		}
		return 1;
	}

	private static Component line(String key, String value) {
		return Messages.brand(key).append(Component.literal(value).withStyle(ChatFormatting.WHITE));
	}

	private static int sendHelp(CommandSourceStack source) {
		boolean ru = Messages.isRu();
		source.sendSuccess(() -> Messages.header("Справка", "Help"), false);
		source.sendSuccess(() -> helpLine("/co inspect (/co i)", ru ? "Вкл/выкл инспектор блоков и контейнеров" : "Toggle block & container inspector"), false);
		source.sendSuccess(() -> helpLine("/co lookup <параметры>", ru ? "Поиск логов (u:, t:, r:, a:, b:, e:, #count)" : "Search logs (u:, t:, r:, a:, b:, e:, #count)"), false);
		source.sendSuccess(() -> helpLine("/co near [радиус]", ru ? "Последние действия вокруг вас" : "Lookup nearby changes"), false);
		source.sendSuccess(() -> helpLine("/co rollback <параметры>", ru ? "Откат (поддерживает #preview, #silent)" : "Rollback changes (supports #preview, #silent)"), false);
		source.sendSuccess(() -> helpLine("/co restore <параметры>", ru ? "Восстановление откатанных изменений" : "Restore rolled-back changes"), false);
		source.sendSuccess(() -> helpLine("/co apply | /co cancel", ru ? "Применить или отменить #preview / откат" : "Apply or cancel #preview / active task"), false);
		source.sendSuccess(() -> helpLine("/co undo", ru ? "Отменить ваш последний rollback/restore" : "Undo your last rollback/restore"), false);
		source.sendSuccess(() -> helpLine("/co purge t:<время>", ru ? "Удалить записи старше указанного срока" : "Purge logs older than specified time"), false);
		source.sendSuccess(() -> helpLine("/co status | /co reload", ru ? "Статистика БД и перезагрузка конфига" : "DB stats and reload config"), false);
		return 1;
	}

	private static Component helpLine(String cmd, String desc) {
		return Messages.brand(cmd).append(Component.literal(" - " + desc).withStyle(ChatFormatting.WHITE));
	}

	private static CompletableFuture<Suggestions> suggestParams(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
		String remaining = builder.getRemaining();
		int lastSpace = remaining.lastIndexOf(' ');
		String prefixBefore = lastSpace >= 0 ? remaining.substring(0, lastSpace + 1) : "";
		String current = lastSpace >= 0 ? remaining.substring(lastSpace + 1) : remaining;
		String low = current.toLowerCase(Locale.ROOT);

		if (low.startsWith("a:") || low.startsWith("action:")) {
			String keyPart = current.substring(0, current.indexOf(':') + 1);
			String valPart = low.substring(keyPart.length());
			for (String act : ACTION_HINTS) {
				if (act.startsWith(valPart)) {
					builder.suggest(prefixBefore + keyPart + act);
				}
			}
		} else if (low.startsWith("t:") || low.startsWith("time:")) {
			String keyPart = current.substring(0, current.indexOf(':') + 1);
			String valPart = low.substring(keyPart.length());
			for (String t : TIME_HINTS) {
				if (t.startsWith(valPart)) {
					builder.suggest(prefixBefore + keyPart + t);
				}
			}
		} else if (low.startsWith("u:") || low.startsWith("user:")) {
			String keyPart = current.substring(0, current.indexOf(':') + 1);
			String valPart = low.substring(keyPart.length());
			for (ServerPlayer p : ctx.getSource().getServer().getPlayerList().getPlayers()) {
				String name = p.getGameProfile().name();
				if (name.toLowerCase(Locale.ROOT).startsWith(valPart)) {
					builder.suggest(prefixBefore + keyPart + name);
				}
			}
			if (CoreProtectFabric.getDatabase() != null) {
				for (String known : CoreProtectFabric.getDatabase().getKnownActors(valPart, 15)) {
					builder.suggest(prefixBefore + keyPart + known);
				}
			}
		} else {
			for (String hint : PARAM_HINTS) {
				if (hint.startsWith(low)) {
					builder.suggest(prefixBefore + hint);
				}
			}
		}
		return builder.buildFuture();
	}
}
