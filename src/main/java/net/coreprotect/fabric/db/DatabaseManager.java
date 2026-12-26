package net.coreprotect.fabric.db;

import net.coreprotect.fabric.CoreProtectFabric;
import net.coreprotect.fabric.model.ActionType;
import net.coreprotect.fabric.model.LogEntry;
import net.coreprotect.fabric.model.QueryFilter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class DatabaseManager {
	private final Path dbPath;
	private Connection connection;

	private final Map<String, Integer> worldCache = new ConcurrentHashMap<>();
	private final Map<String, Integer> actorCache = new ConcurrentHashMap<>();
	private final Map<String, Integer> materialCache = new ConcurrentHashMap<>();

	public record DbStats(long totalLogs, long fileSizeBytes, int worlds, int actors, int materials) {
	}

	public record RollbackRecord(long id, long time, String actor, boolean isRestore, List<Long> logIds) {
	}

	public DatabaseManager(Path dbPath) {
		this.dbPath = dbPath;
	}

	public synchronized void open() throws SQLException, IOException {
		Files.createDirectories(dbPath.getParent());
		try {
			Class.forName("org.sqlite.JDBC");
		} catch (ClassNotFoundException e) {
			throw new SQLException("SQLite JDBC driver not found", e);
		}
		this.connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath.toAbsolutePath());
		try (Statement st = connection.createStatement()) {
			st.execute("PRAGMA journal_mode=WAL;");
			st.execute("PRAGMA synchronous=NORMAL;");
			st.execute("PRAGMA temp_store=MEMORY;");
			st.execute("PRAGMA cache_size=-16000;");
			st.execute("PRAGMA foreign_keys=OFF;");
			st.execute("PRAGMA busy_timeout=5000;");

			st.execute("""
					CREATE TABLE IF NOT EXISTS co_worlds (
						id INTEGER PRIMARY KEY AUTOINCREMENT,
						name TEXT UNIQUE NOT NULL
					);
					""");
			st.execute("""
					CREATE TABLE IF NOT EXISTS co_actors (
						id INTEGER PRIMARY KEY AUTOINCREMENT,
						name TEXT UNIQUE NOT NULL,
						uuid TEXT
					);
					""");
			st.execute("""
					CREATE TABLE IF NOT EXISTS co_materials (
						id INTEGER PRIMARY KEY AUTOINCREMENT,
						name TEXT UNIQUE NOT NULL
					);
					""");
			st.execute("""
					CREATE TABLE IF NOT EXISTS co_logs (
						id INTEGER PRIMARY KEY AUTOINCREMENT,
						time INTEGER NOT NULL,
						actor_id INTEGER NOT NULL,
						world_id INTEGER NOT NULL,
						x INTEGER NOT NULL,
						y INTEGER NOT NULL,
						z INTEGER NOT NULL,
						action INTEGER NOT NULL,
						target_id INTEGER NOT NULL,
						amount INTEGER NOT NULL DEFAULT 1,
						old_state TEXT,
						new_state TEXT,
						old_nbt TEXT,
						new_nbt TEXT,
						extra TEXT,
						rolled_back INTEGER NOT NULL DEFAULT 0
					);
					""");
			st.execute("""
					CREATE TABLE IF NOT EXISTS co_rollbacks (
						id INTEGER PRIMARY KEY AUTOINCREMENT,
						time INTEGER NOT NULL,
						actor TEXT NOT NULL,
						is_restore INTEGER NOT NULL,
						log_ids TEXT NOT NULL
					);
					""");

			st.execute("CREATE INDEX IF NOT EXISTS idx_co_logs_pos ON co_logs(world_id, x, y, z, time DESC);");
			st.execute("CREATE INDEX IF NOT EXISTS idx_co_logs_time ON co_logs(time DESC);");
			st.execute("CREATE INDEX IF NOT EXISTS idx_co_logs_actor_time ON co_logs(actor_id, time DESC);");
			st.execute("CREATE INDEX IF NOT EXISTS idx_co_logs_action_time ON co_logs(action, time DESC);");
			st.execute("CREATE INDEX IF NOT EXISTS idx_co_logs_world_time_xz ON co_logs(world_id, time DESC, x, z);");
		}
		preloadCaches();
	}

	private void preloadCaches() throws SQLException {
		worldCache.clear();
		actorCache.clear();
		materialCache.clear();
		try (Statement st = connection.createStatement()) {
			try (ResultSet rs = st.executeQuery("SELECT id, name FROM co_worlds")) {
				while (rs.next()) {
					worldCache.put(rs.getString(2), rs.getInt(1));
				}
			}
			try (ResultSet rs = st.executeQuery("SELECT id, name FROM co_actors")) {
				while (rs.next()) {
					actorCache.put(rs.getString(2), rs.getInt(1));
				}
			}
			try (ResultSet rs = st.executeQuery("SELECT id, name FROM co_materials")) {
				while (rs.next()) {
					materialCache.put(rs.getString(2), rs.getInt(1));
				}
			}
		}
	}

	private int getOrCreateWorld(String name) throws SQLException {
		String key = name == null ? "minecraft:overworld" : name;
		Integer cached = worldCache.get(key);
		if (cached != null) {
			return cached;
		}
		try (PreparedStatement ins = connection.prepareStatement("INSERT OR IGNORE INTO co_worlds(name) VALUES(?)")) {
			ins.setString(1, key);
			ins.executeUpdate();
		}
		try (PreparedStatement sel = connection.prepareStatement("SELECT id FROM co_worlds WHERE name = ?")) {
			sel.setString(1, key);
			try (ResultSet rs = sel.executeQuery()) {
				if (rs.next()) {
					int id = rs.getInt(1);
					worldCache.put(key, id);
					return id;
				}
			}
		}
		throw new SQLException("Could not resolve world id for " + key);
	}

	private int getOrCreateActor(String name, String uuid) throws SQLException {
		String key = name == null ? "#unknown" : name;
		Integer cached = actorCache.get(key);
		if (cached != null) {
			return cached;
		}
		try (PreparedStatement ins = connection.prepareStatement("INSERT OR IGNORE INTO co_actors(name, uuid) VALUES(?, ?)")) {
			ins.setString(1, key);
			ins.setString(2, uuid);
			ins.executeUpdate();
		}
		try (PreparedStatement sel = connection.prepareStatement("SELECT id FROM co_actors WHERE name = ?")) {
			sel.setString(1, key);
			try (ResultSet rs = sel.executeQuery()) {
				if (rs.next()) {
					int id = rs.getInt(1);
					actorCache.put(key, id);
					return id;
				}
			}
		}
		throw new SQLException("Could not resolve actor id for " + key);
	}

	private int getOrCreateMaterial(String name) throws SQLException {
		String key = name == null ? "minecraft:air" : name;
		Integer cached = materialCache.get(key);
		if (cached != null) {
			return cached;
		}
		try (PreparedStatement ins = connection.prepareStatement("INSERT OR IGNORE INTO co_materials(name) VALUES(?)")) {
			ins.setString(1, key);
			ins.executeUpdate();
		}
		try (PreparedStatement sel = connection.prepareStatement("SELECT id FROM co_materials WHERE name = ?")) {
			sel.setString(1, key);
			try (ResultSet rs = sel.executeQuery()) {
				if (rs.next()) {
					int id = rs.getInt(1);
					materialCache.put(key, id);
					return id;
				}
			}
		}
		throw new SQLException("Could not resolve material id for " + key);
	}

	public synchronized void insertBatch(List<LogEntry> entries) throws SQLException {
		if (connection == null || connection.isClosed() || entries.isEmpty()) {
			return;
		}
		boolean prevAuto = connection.getAutoCommit();
		connection.setAutoCommit(false);
		try (PreparedStatement ps = connection.prepareStatement("""
				INSERT INTO co_logs(
					time, actor_id, world_id, x, y, z, action, target_id, amount,
					old_state, new_state, old_nbt, new_nbt, extra, rolled_back
				) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
				""")) {
			for (LogEntry entry : entries) {
				int actorId = getOrCreateActor(entry.actor(), entry.actorUuid());
				int worldId = getOrCreateWorld(entry.world());
				int targetId = getOrCreateMaterial(entry.target());
				ps.setLong(1, entry.time());
				ps.setInt(2, actorId);
				ps.setInt(3, worldId);
				ps.setInt(4, entry.x());
				ps.setInt(5, entry.y());
				ps.setInt(6, entry.z());
				ps.setInt(7, entry.action().getId());
				ps.setInt(8, targetId);
				ps.setInt(9, entry.amount());
				ps.setString(10, entry.oldState());
				ps.setString(11, entry.newState());
				ps.setString(12, entry.oldNbt());
				ps.setString(13, entry.newNbt());
				ps.setString(14, entry.extra());
				ps.setInt(15, entry.rolledBack() ? 1 : 0);
				ps.addBatch();
			}
			ps.executeBatch();
			connection.commit();
		} catch (SQLException e) {
			try {
				connection.rollback();
			} catch (SQLException ignored) {
			}
			throw e;
		} finally {
			connection.setAutoCommit(prevAuto);
		}
	}

	public synchronized int countLogs(QueryFilter filter) throws SQLException {
		SqlWhere where = buildWhere(filter);
		String sql = """
				SELECT COUNT(*)
				FROM co_logs l
				JOIN co_actors a ON l.actor_id = a.id
				JOIN co_worlds w ON l.world_id = w.id
				JOIN co_materials m ON l.target_id = m.id
				""" + where.clause;
		try (PreparedStatement ps = connection.prepareStatement(sql)) {
			bindParams(ps, where.params);
			try (ResultSet rs = ps.executeQuery()) {
				return rs.next() ? rs.getInt(1) : 0;
			}
		}
	}

	public synchronized List<LogEntry> queryLogs(QueryFilter filter, boolean ascending, int limit, int offset) throws SQLException {
		SqlWhere where = buildWhere(filter);
		String order = ascending ? "ORDER BY l.time ASC, l.id ASC" : "ORDER BY l.time DESC, l.id DESC";
		String sql = """
				SELECT l.id, l.time, a.name, a.uuid, w.name, l.x, l.y, l.z,
				       l.action, m.name, l.amount, l.old_state, l.new_state,
				       l.old_nbt, l.new_nbt, l.extra, l.rolled_back
				FROM co_logs l
				JOIN co_actors a ON l.actor_id = a.id
				JOIN co_worlds w ON l.world_id = w.id
				JOIN co_materials m ON l.target_id = m.id
				""" + where.clause + " " + order + " LIMIT ? OFFSET ?";
		List<LogEntry> result = new ArrayList<>();
		try (PreparedStatement ps = connection.prepareStatement(sql)) {
			int idx = bindParams(ps, where.params);
			ps.setInt(idx++, limit);
			ps.setInt(idx, offset);
			try (ResultSet rs = ps.executeQuery()) {
				while (rs.next()) {
					result.add(mapRow(rs));
				}
			}
		}
		return result;
	}

	public synchronized List<LogEntry> queryByIds(List<Long> ids, boolean ascending) throws SQLException {
		if (ids.isEmpty()) {
			return List.of();
		}
		String placeholders = ids.stream().map(i -> "?").collect(Collectors.joining(","));
		String order = ascending ? "ORDER BY l.time ASC, l.id ASC" : "ORDER BY l.time DESC, l.id DESC";
		String sql = """
				SELECT l.id, l.time, a.name, a.uuid, w.name, l.x, l.y, l.z,
				       l.action, m.name, l.amount, l.old_state, l.new_state,
				       l.old_nbt, l.new_nbt, l.extra, l.rolled_back
				FROM co_logs l
				JOIN co_actors a ON l.actor_id = a.id
				JOIN co_worlds w ON l.world_id = w.id
				JOIN co_materials m ON l.target_id = m.id
				WHERE l.id IN (""" + placeholders + ") " + order;
		List<LogEntry> result = new ArrayList<>();
		try (PreparedStatement ps = connection.prepareStatement(sql)) {
			for (int i = 0; i < ids.size(); i++) {
				ps.setLong(i + 1, ids.get(i));
			}
			try (ResultSet rs = ps.executeQuery()) {
				while (rs.next()) {
					result.add(mapRow(rs));
				}
			}
		}
		return result;
	}

	public synchronized void setRolledBack(List<Long> ids, boolean rolledBack) throws SQLException {
		if (ids.isEmpty()) {
			return;
		}
		boolean prevAuto = connection.getAutoCommit();
		connection.setAutoCommit(false);
		try (PreparedStatement ps = connection.prepareStatement("UPDATE co_logs SET rolled_back = ? WHERE id = ?")) {
			int flag = rolledBack ? 1 : 0;
			for (Long id : ids) {
				ps.setInt(1, flag);
				ps.setLong(2, id);
				ps.addBatch();
			}
			ps.executeBatch();
			connection.commit();
		} catch (SQLException e) {
			try {
				connection.rollback();
			} catch (SQLException ignored) {
			}
			throw e;
		} finally {
			connection.setAutoCommit(prevAuto);
		}
	}

	public synchronized void recordRollback(String actor, boolean isRestore, List<Long> logIds) throws SQLException {
		if (logIds.isEmpty()) {
			return;
		}
		String joined = logIds.stream().map(String::valueOf).collect(Collectors.joining(","));
		try (PreparedStatement ps = connection.prepareStatement(
				"INSERT INTO co_rollbacks(time, actor, is_restore, log_ids) VALUES (?, ?, ?, ?)")) {
			ps.setLong(1, System.currentTimeMillis() / 1000L);
			ps.setString(2, actor);
			ps.setInt(3, isRestore ? 1 : 0);
			ps.setString(4, joined);
			ps.executeUpdate();
		}
	}

	public synchronized RollbackRecord popLastRollback(String actor) throws SQLException {
		RollbackRecord found = null;
		try (PreparedStatement ps = connection.prepareStatement(
				"SELECT id, time, actor, is_restore, log_ids FROM co_rollbacks WHERE LOWER(actor) = LOWER(?) ORDER BY id DESC LIMIT 1")) {
			ps.setString(1, actor);
			try (ResultSet rs = ps.executeQuery()) {
				if (rs.next()) {
					List<Long> ids = new ArrayList<>();
					String raw = rs.getString(5);
					if (raw != null && !raw.isBlank()) {
						for (String part : raw.split(",")) {
							ids.add(Long.parseLong(part.trim()));
						}
					}
					found = new RollbackRecord(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getInt(4) == 1, ids);
				}
			}
		}
		if (found != null) {
			try (PreparedStatement del = connection.prepareStatement("DELETE FROM co_rollbacks WHERE id = ?")) {
				del.setLong(1, found.id());
				del.executeUpdate();
			}
		}
		return found;
	}

	public synchronized int purgeOlderThan(long cutoffEpochSeconds) throws SQLException {
		int deleted;
		try (PreparedStatement ps = connection.prepareStatement("DELETE FROM co_logs WHERE time < ?")) {
			ps.setLong(1, cutoffEpochSeconds);
			deleted = ps.executeUpdate();
		}
		try (Statement st = connection.createStatement()) {
			st.execute("VACUUM;");
		}
		return deleted;
	}

	public synchronized DbStats getStats() throws SQLException {
		long totalLogs = 0;
		try (Statement st = connection.createStatement();
			 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM co_logs")) {
			if (rs.next()) {
				totalLogs = rs.getLong(1);
			}
		}
		long size = 0;
		try {
			if (Files.exists(dbPath)) {
				size = Files.size(dbPath);
			}
		} catch (IOException ignored) {
		}
		return new DbStats(totalLogs, size, worldCache.size(), actorCache.size(), materialCache.size());
	}

	public synchronized List<String> getKnownActors(String prefix, int limit) {
		String low = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
		return actorCache.keySet().stream()
				.filter(name -> name.toLowerCase(Locale.ROOT).startsWith(low))
				.sorted()
				.limit(limit)
				.toList();
	}

	public synchronized void close() {
		if (connection != null) {
			try {
				connection.close();
			} catch (SQLException e) {
				CoreProtectFabric.LOGGER.error("Failed to close SQLite database", e);
			}
			connection = null;
		}
	}

	private record SqlWhere(String clause, List<Object> params) {
	}

	private SqlWhere buildWhere(QueryFilter filter) {
		List<String> conds = new ArrayList<>();
		List<Object> params = new ArrayList<>();

		if (filter.getWorld() != null && !filter.getWorld().isBlank()) {
			conds.add("w.name = ?");
			params.add(filter.getWorld());
		}
		if (filter.getExactPos() != null) {
			conds.add("l.x = ? AND l.y = ? AND l.z = ?");
			params.add(filter.getExactPos().getX());
			params.add(filter.getExactPos().getY());
			params.add(filter.getExactPos().getZ());
		} else if (!filter.isGlobalRadius() && filter.getRadius() != null && filter.getOrigin() != null) {
			int r = filter.getRadius();
			conds.add("l.x BETWEEN ? AND ? AND l.y BETWEEN ? AND ? AND l.z BETWEEN ? AND ?");
			params.add(filter.getOrigin().getX() - r);
			params.add(filter.getOrigin().getX() + r);
			params.add(filter.getOrigin().getY() - r);
			params.add(filter.getOrigin().getY() + r);
			params.add(filter.getOrigin().getZ() - r);
			params.add(filter.getOrigin().getZ() + r);
		}
		if (filter.getMinTimeEpoch() != null) {
			conds.add("l.time >= ?");
			params.add(filter.getMinTimeEpoch());
		}
		if (filter.getMaxTimeEpoch() != null) {
			conds.add("l.time <= ?");
			params.add(filter.getMaxTimeEpoch());
		}
		if (filter.getRolledBackOnly() != null) {
			conds.add("l.rolled_back = ?");
			params.add(filter.getRolledBackOnly() ? 1 : 0);
		}
		if (!filter.getIncludeUsers().isEmpty()) {
			List<String> userConds = new ArrayList<>();
			for (String u : filter.getIncludeUsers()) {
				if (u.contains("*")) {
					userConds.add("LOWER(a.name) LIKE ?");
					params.add(u.toLowerCase(Locale.ROOT).replace('*', '%'));
				} else {
					userConds.add("LOWER(a.name) = ?");
					params.add(u.toLowerCase(Locale.ROOT));
				}
			}
			conds.add("(" + String.join(" OR ", userConds) + ")");
		}
		if (!filter.getExcludeUsers().isEmpty()) {
			for (String u : filter.getExcludeUsers()) {
				conds.add("LOWER(a.name) != ?");
				params.add(u.toLowerCase(Locale.ROOT));
			}
		}
		if (!filter.getIncludeActions().isEmpty()) {
			String in = filter.getIncludeActions().stream().map(a -> "?").collect(Collectors.joining(","));
			conds.add("l.action IN (" + in + ")");
			for (ActionType a : filter.getIncludeActions()) {
				params.add(a.getId());
			}
		}
		if (!filter.getExcludeActions().isEmpty()) {
			String in = filter.getExcludeActions().stream().map(a -> "?").collect(Collectors.joining(","));
			conds.add("l.action NOT IN (" + in + ")");
			for (ActionType a : filter.getExcludeActions()) {
				params.add(a.getId());
			}
		}
		if (!filter.getIncludeTargets().isEmpty()) {
			List<String> matConds = new ArrayList<>();
			for (String target : filter.getIncludeTargets()) {
				String normalized = normalizeTarget(target);
				if (normalized.contains("*")) {
					matConds.add("LOWER(m.name) LIKE ?");
					params.add(normalized.replace('*', '%'));
				} else {
					matConds.add("LOWER(m.name) = ?");
					params.add(normalized);
				}
			}
			conds.add("(" + String.join(" OR ", matConds) + ")");
		}
		if (!filter.getExcludeTargets().isEmpty()) {
			for (String target : filter.getExcludeTargets()) {
				String normalized = normalizeTarget(target);
				conds.add("LOWER(m.name) != ?");
				params.add(normalized);
			}
		}

		String clause = conds.isEmpty() ? "" : "WHERE " + String.join(" AND ", conds);
		return new SqlWhere(clause, params);
	}

	private static String normalizeTarget(String raw) {
		String low = raw.trim().toLowerCase(Locale.ROOT);
		if (!low.contains(":") && !low.startsWith("*")) {
			return "minecraft:" + low;
		}
		return low;
	}

	private static int bindParams(PreparedStatement ps, List<Object> params) throws SQLException {
		int idx = 1;
		for (Object p : params) {
			if (p instanceof Integer i) {
				ps.setInt(idx++, i);
			} else if (p instanceof Long l) {
				ps.setLong(idx++, l);
			} else {
				ps.setString(idx++, String.valueOf(p));
			}
		}
		return idx;
	}

	private static LogEntry mapRow(ResultSet rs) throws SQLException {
		return new LogEntry(
				rs.getLong(1),
				rs.getLong(2),
				rs.getString(3),
				rs.getString(4),
				rs.getString(5),
				rs.getInt(6),
				rs.getInt(7),
				rs.getInt(8),
				ActionType.fromId(rs.getInt(9)),
				rs.getString(10),
				rs.getInt(11),
				rs.getString(12),
				rs.getString(13),
				rs.getString(14),
				rs.getString(15),
				rs.getString(16),
				rs.getInt(17) == 1
		);
	}
}
