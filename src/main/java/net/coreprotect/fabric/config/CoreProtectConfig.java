package net.coreprotect.fabric.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.coreprotect.fabric.CoreProtectFabric;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class CoreProtectConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("coreprotect-fabric.json");

	public String language = "ru";
	public boolean useWorldDirectory = true;
	public String databaseFileName = "coreprotect.db";

	// Logging toggles
	public boolean logBlockBreak = true;
	public boolean logBlockPlace = true;
	public boolean logBlockExplode = true;
	public boolean logBlockBurn = true;
	public boolean logBlockFlow = true;
	public boolean logBlockDecay = true;
	public boolean logBlockGravity = true;
	public boolean logBlockPiston = true;
	public boolean logBlockInteract = true;
	public boolean logSignEdit = true;
	public boolean logContainers = true;
	public boolean logHoppers = true;
	public boolean logEntityKill = true;
	public boolean logEntityInteract = true;
	public boolean logPlayerChat = true;
	public boolean logPlayerCommands = true;
	public boolean logPlayerSessions = true;
	public boolean logItemDrops = true;
	public boolean logItemPickups = true;
	public boolean logBuckets = true;

	// Query & rollback limits
	public int defaultLookupRadius = 10;
	public int defaultNearRadius = 5;
	public int maxRadius = 150;
	public int defaultLinesPerPage = 7;
	public int rollbackOperationsPerTick = 1500;
	public int maxRollbackEntries = 250000;
	public int previewTimeoutSeconds = 180;

	// Async consumer queue tuning
	public int flushIntervalMs = 500;
	public int maxBatchSize = 1000;
	public int autoPurgeDays = 0;

	// Privacy & exclusions
	public List<String> ignoredCommands = new ArrayList<>(List.of(
			"login", "l", "register", "reg", "changepassword", "changepw", "pass", "password", "auth", "2fa"
	));
	public List<String> ignoredUsers = new ArrayList<>();
	public List<String> ignoredBlocks = new ArrayList<>();

	public static CoreProtectConfig load() {
		if (Files.exists(CONFIG_PATH)) {
			try {
				String json = Files.readString(CONFIG_PATH, StandardCharsets.UTF_8);
				CoreProtectConfig cfg = GSON.fromJson(json, CoreProtectConfig.class);
				if (cfg != null) {
					cfg.ensureDefaults();
					cfg.save();
					return cfg;
				}
			} catch (Exception e) {
				CoreProtectFabric.LOGGER.error("Failed to read coreprotect-fabric.json, regenerating defaults", e);
			}
		}
		CoreProtectConfig cfg = new CoreProtectConfig();
		cfg.save();
		return cfg;
	}

	private void ensureDefaults() {
		if (language == null || language.isBlank()) {
			language = "ru";
		}
		if (databaseFileName == null || databaseFileName.isBlank()) {
			databaseFileName = "coreprotect.db";
		}
		if (ignoredCommands == null) {
			ignoredCommands = new ArrayList<>();
		}
		if (ignoredUsers == null) {
			ignoredUsers = new ArrayList<>();
		}
		if (ignoredBlocks == null) {
			ignoredBlocks = new ArrayList<>();
		}
		defaultLookupRadius = Math.max(1, defaultLookupRadius);
		maxRadius = Math.max(defaultLookupRadius, maxRadius);
		defaultLinesPerPage = Math.max(1, Math.min(50, defaultLinesPerPage));
		rollbackOperationsPerTick = Math.max(50, rollbackOperationsPerTick);
		flushIntervalMs = Math.max(100, flushIntervalMs);
		maxBatchSize = Math.max(50, maxBatchSize);
	}

	public void save() {
		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			Files.writeString(CONFIG_PATH, GSON.toJson(this), StandardCharsets.UTF_8);
		} catch (IOException e) {
			CoreProtectFabric.LOGGER.error("Failed to save coreprotect-fabric.json", e);
		}
	}

	public boolean isUserIgnored(String actor) {
		if (actor == null || ignoredUsers.isEmpty()) {
			return false;
		}
		for (String ignored : ignoredUsers) {
			if (ignored.equalsIgnoreCase(actor)) {
				return true;
			}
		}
		return false;
	}

	public boolean isBlockIgnored(String blockId) {
		if (blockId == null || ignoredBlocks.isEmpty()) {
			return false;
		}
		String shortId = blockId.startsWith("minecraft:") ? blockId.substring("minecraft:".length()) : blockId;
		for (String ignored : ignoredBlocks) {
			if (ignored.equalsIgnoreCase(blockId) || ignored.equalsIgnoreCase(shortId)) {
				return true;
			}
		}
		return false;
	}

	public boolean isCommandIgnored(String rawCommand) {
		if (rawCommand == null || rawCommand.isBlank()) {
			return true;
		}
		String trimmed = rawCommand.startsWith("/") ? rawCommand.substring(1).trim() : rawCommand.trim();
		int space = trimmed.indexOf(' ');
		String root = (space > 0 ? trimmed.substring(0, space) : trimmed).toLowerCase();
		int colon = root.indexOf(':');
		if (colon >= 0) {
			root = root.substring(colon + 1);
		}
		for (String ignored : ignoredCommands) {
			if (ignored.equalsIgnoreCase(root)) {
				return true;
			}
		}
		return false;
	}
}
