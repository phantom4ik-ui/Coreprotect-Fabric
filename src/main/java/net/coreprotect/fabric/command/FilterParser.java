package net.coreprotect.fabric.command;

import net.coreprotect.fabric.CoreProtectFabric;
import net.coreprotect.fabric.config.CoreProtectConfig;
import net.coreprotect.fabric.hooks.LogRecorder;
import net.coreprotect.fabric.model.ActionType;
import net.coreprotect.fabric.model.QueryFilter;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class FilterParser {
	private static final Pattern DURATION_PART = Pattern.compile("(\\d+(?:\\.\\d+)?)(mo|y|w|d|h|m|s)");

	private FilterParser() {
	}

	public static class ParseException extends Exception {
		public ParseException(String message) {
			super(message);
		}
	}

	public static QueryFilter parse(CommandSourceStack source, String rawArgs, boolean isRollbackOrRestore) throws ParseException {
		CoreProtectConfig cfg = CoreProtectFabric.getConfig();
		QueryFilter filter = new QueryFilter();
		filter.setPageSize(cfg != null ? cfg.defaultLinesPerPage : 7);

		if (source != null) {
			filter.setWorld(LogRecorder.worldKey(source.getLevel()));
			filter.setOrigin(BlockPos.containing(source.getPosition()));
		}

		boolean hasExplicitRadius = false;
		boolean hasExplicitTime = false;

		if (rawArgs != null && !rawArgs.isBlank()) {
			String[] tokens = rawArgs.trim().split("\\s+");
			for (String token : tokens) {
				if (token.isEmpty()) continue;

				if (token.startsWith("#")) {
					String flag = token.toLowerCase(Locale.ROOT);
					switch (flag) {
						case "#preview" -> filter.setPreview(true);
						case "#count" -> filter.setCountOnly(true);
						case "#silent" -> filter.setSilent(true);
						case "#verbose" -> filter.setVerbose(true);
						case "#global" -> {
							filter.setGlobalRadius(true);
							filter.setWorld(null);
							hasExplicitRadius = true;
						}
						case "#world" -> {
							filter.setGlobalRadius(true);
							hasExplicitRadius = true;
						}
						default -> throw new ParseException("Unknown flag: " + token);
					}
					continue;
				}

				int colon = token.indexOf(':');
				if (colon <= 0 || colon == token.length() - 1) {
					throw new ParseException("Invalid parameter (expected key:value): " + token);
				}

				String key = token.substring(0, colon).toLowerCase(Locale.ROOT);
				String val = token.substring(colon + 1);

				switch (key) {
					case "u", "user", "users" -> {
						for (String part : val.split(",")) {
							if (part.isBlank()) continue;
							if (part.startsWith("!") || part.startsWith("-")) {
								filter.getExcludeUsers().add(part.substring(1));
							} else {
								filter.getIncludeUsers().add(part);
							}
						}
					}
					case "t", "time" -> {
						hasExplicitTime = true;
						parseTimeParam(val, filter);
					}
					case "r", "radius" -> {
						hasExplicitRadius = true;
						String low = val.toLowerCase(Locale.ROOT);
						if ("#global".equals(low) || "global".equals(low)) {
							filter.setGlobalRadius(true);
							filter.setWorld(null);
						} else if ("#world".equals(low) || "world".equals(low)) {
							filter.setGlobalRadius(true);
						} else {
							try {
								int r = Integer.parseInt(low);
								int maxR = cfg != null ? cfg.maxRadius : 150;
								if (r < 0) {
									throw new ParseException("Radius must be >= 0");
								}
								if (r > maxR) {
									throw new ParseException("Radius exceeds maximum (" + maxR + ")");
								}
								filter.setRadius(r);
							} catch (NumberFormatException e) {
								throw new ParseException("Invalid radius: " + val);
							}
						}
					}
					case "a", "action", "actions" -> {
						for (String part : val.split(",")) {
							if (part.isBlank()) continue;
							boolean negate = part.startsWith("!");
							String clean = negate ? part.substring(1) : part;
							Set<ActionType> parsed = ActionType.parseFilterToken(clean);
							if (parsed.isEmpty()) {
								throw new ParseException("Unknown action: " + part);
							}
							if (negate) {
								filter.getExcludeActions().addAll(parsed);
							} else {
								filter.getIncludeActions().addAll(parsed);
							}
						}
					}
					case "i", "b", "block", "blocks", "include" -> {
						for (String part : val.split(",")) {
							if (!part.isBlank()) {
								filter.getIncludeTargets().add(part.trim());
							}
						}
					}
					case "e", "exclude" -> {
						for (String part : val.split(",")) {
							if (!part.isBlank()) {
								filter.getExcludeTargets().add(part.trim());
							}
						}
					}
					case "w", "world" -> {
						String normalized = normalizeWorld(val);
						filter.setWorld(normalized);
					}
					case "p", "page" -> {
						try {
							filter.setPage(Integer.parseInt(val));
						} catch (NumberFormatException e) {
							throw new ParseException("Invalid page: " + val);
						}
					}
					default -> throw new ParseException("Unknown parameter: " + key);
				}
			}
		}

		if (isRollbackOrRestore) {
			if (!hasExplicitTime) {
				throw new ParseException("Time parameter (t:<time>) is required for rollback/restore.");
			}
			if (!hasExplicitRadius) {
				filter.setRadius(cfg != null ? cfg.defaultLookupRadius : 10);
			}
		} else {
			if (!hasExplicitRadius && filter.getIncludeUsers().isEmpty()) {
				filter.setRadius(cfg != null ? cfg.defaultLookupRadius : 10);
			}
		}

		return filter;
	}

	private static void parseTimeParam(String val, QueryFilter filter) throws ParseException {
		long now = System.currentTimeMillis() / 1000L;
		int dash = val.indexOf('-');
		if (dash > 0 && dash < val.length() - 1) {
			long older = parseDurationSeconds(val.substring(0, dash));
			long newer = parseDurationSeconds(val.substring(dash + 1));
			long minSec = Math.max(older, newer);
			long maxSec = Math.min(older, newer);
			filter.setMinTimeEpoch(now - minSec);
			filter.setMaxTimeEpoch(now - maxSec);
		} else {
			long sec = parseDurationSeconds(val);
			filter.setMinTimeEpoch(now - sec);
		}
	}

	public static long parseDurationSeconds(String raw) throws ParseException {
		if (raw == null || raw.isBlank()) {
			throw new ParseException("Empty duration");
		}
		String low = raw.trim().toLowerCase(Locale.ROOT);
		Matcher m = DURATION_PART.matcher(low);
		double totalSeconds = 0.0;
		int matchedLen = 0;
		while (m.find()) {
			double value = Double.parseDouble(m.group(1));
			String unit = m.group(2);
			matchedLen += m.group(0).length();
			totalSeconds += switch (unit) {
				case "s" -> value;
				case "m" -> value * 60.0;
				case "h" -> value * 3600.0;
				case "d" -> value * 86400.0;
				case "w" -> value * 604800.0;
				case "mo" -> value * 2592000.0;
				case "y" -> value * 31536000.0;
				default -> 0.0;
			};
		}
		if (matchedLen == 0 || matchedLen != low.length()) {
			throw new ParseException("Invalid duration format (use e.g. 30m, 2h, 1d12h, 1w): " + raw);
		}
		return Math.max(1L, Math.round(totalSeconds));
	}

	private static String normalizeWorld(String raw) {
		String low = raw.trim().toLowerCase(Locale.ROOT);
		return switch (low) {
			case "world", "overworld" -> "minecraft:overworld";
			case "nether", "world_nether", "the_nether" -> "minecraft:the_nether";
			case "end", "world_the_end", "the_end" -> "minecraft:the_end";
			default -> low.contains(":") ? low : "minecraft:" + low;
		};
	}
}
