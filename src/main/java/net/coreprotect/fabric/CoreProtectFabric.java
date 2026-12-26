package net.coreprotect.fabric;

import net.coreprotect.fabric.command.CoreProtectCommand;
import net.coreprotect.fabric.config.CoreProtectConfig;
import net.coreprotect.fabric.db.AsyncLoggerQueue;
import net.coreprotect.fabric.db.DatabaseManager;
import net.coreprotect.fabric.engine.InspectorManager;
import net.coreprotect.fabric.engine.RollbackEngine;
import net.coreprotect.fabric.hooks.EventRegistrar;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

public class CoreProtectFabric implements ModInitializer {
	public static final String MOD_ID = "coreprotect";
	public static final Logger LOGGER = LoggerFactory.getLogger("CoreProtect Fabric");

	private static volatile CoreProtectConfig config;
	private static volatile DatabaseManager database;
	private static volatile AsyncLoggerQueue queue;
	private static volatile InspectorManager inspector;
	private static volatile RollbackEngine rollbackEngine;

	@Override
	public void onInitialize() {
		config = CoreProtectConfig.load();
		inspector = new InspectorManager();
		rollbackEngine = new RollbackEngine();

		EventRegistrar.registerAll();
		CoreProtectCommand.register();

		ServerLifecycleEvents.SERVER_STARTING.register(this::onServerStarting);
		ServerLifecycleEvents.SERVER_STOPPING.register(this::onServerStopping);

		LOGGER.info("CoreProtect Fabric 25.0+26.3 initialized (language={})", config.language);
	}

	private void onServerStarting(MinecraftServer server) {
		try {
			config = CoreProtectConfig.load();
			Path dbPath = resolveDatabasePath(server, config);
			database = new DatabaseManager(dbPath);
			database.open();
			queue = new AsyncLoggerQueue(database, config);
			LOGGER.info("CoreProtect Fabric database opened at {}", dbPath.toAbsolutePath());

			if (config.autoPurgeDays > 0) {
				long cutoff = (System.currentTimeMillis() / 1000L) - (config.autoPurgeDays * 86400L);
				int purged = database.purgeOlderThan(cutoff);
				if (purged > 0) {
					LOGGER.info("CoreProtect Fabric auto-purged {} rows older than {} days", purged, config.autoPurgeDays);
				}
			}
		} catch (Exception e) {
			LOGGER.error("Failed to open CoreProtect Fabric database!", e);
		}
	}

	private void onServerStopping(MinecraftServer server) {
		LOGGER.info("CoreProtect Fabric shutting down, flushing pending logs...");
		if (queue != null) {
			queue.shutdown();
			queue = null;
		}
		if (rollbackEngine != null) {
			rollbackEngine.shutdown();
		}
		if (database != null) {
			database.close();
			database = null;
		}
		LOGGER.info("CoreProtect Fabric cleanly stopped.");
	}

	private static Path resolveDatabasePath(MinecraftServer server, CoreProtectConfig cfg) {
		if (cfg.useWorldDirectory) {
			return server.getWorldPath(LevelResource.ROOT).resolve("coreprotect").resolve(cfg.databaseFileName);
		}
		return FabricLoader.getInstance().getGameDir().resolve("coreprotect").resolve(cfg.databaseFileName);
	}

	public static void reloadConfig() {
		config = CoreProtectConfig.load();
	}

	public static CoreProtectConfig getConfig() {
		return config;
	}

	public static DatabaseManager getDatabase() {
		return database;
	}

	public static AsyncLoggerQueue getQueue() {
		return queue;
	}

	public static InspectorManager getInspector() {
		return inspector;
	}

	public static RollbackEngine getRollbackEngine() {
		return rollbackEngine;
	}
}
