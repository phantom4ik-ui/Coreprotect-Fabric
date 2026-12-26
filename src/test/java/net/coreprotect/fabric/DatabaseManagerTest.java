package net.coreprotect.fabric;

import net.coreprotect.fabric.db.DatabaseManager;
import net.coreprotect.fabric.model.ActionType;
import net.coreprotect.fabric.model.LogEntry;
import net.coreprotect.fabric.model.QueryFilter;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseManagerTest {
	@Test
	void endToEndInsertQueryRollbackUndoPurge(@TempDir Path tempDir) throws Exception {
		Path dbPath = tempDir.resolve("test-coreprotect.db");
		DatabaseManager db = new DatabaseManager(dbPath);
		db.open();
		try {
			long now = System.currentTimeMillis() / 1000L;
			List<LogEntry> batch = List.of(
					new LogEntry(0, now - 60, "Steve", "uuid-1", "minecraft:overworld", 10, 64, 20,
							ActionType.BLOCK_BREAK, "minecraft:diamond_ore", 1, "{Name:\"minecraft:diamond_ore\"}", null, null, null, null, false),
					new LogEntry(0, now - 30, "Steve", "uuid-1", "minecraft:overworld", 10, 64, 21,
							ActionType.CONTAINER_REMOVE, "minecraft:diamond", 12, null, null, "{id:\"minecraft:diamond\",count:12}", null, "minecraft:chest", false),
					new LogEntry(0, now - 7200, "Alex", "uuid-2", "minecraft:overworld", 100, 70, 100,
							ActionType.BLOCK_PLACE, "minecraft:oak_planks", 1, null, "{Name:\"minecraft:oak_planks\"}", null, null, null, false)
			);
			db.insertBatch(batch);

			// Exact pos query
			QueryFilter posFilter = new QueryFilter();
			posFilter.setWorld("minecraft:overworld");
			posFilter.setExactPos(new BlockPos(10, 64, 20));
			List<LogEntry> posRows = db.queryLogs(posFilter, false, 10, 0);
			assertEquals(1, posRows.size());
			assertEquals("minecraft:diamond_ore", posRows.getFirst().target());

			// Radius + user query
			QueryFilter radiusFilter = new QueryFilter();
			radiusFilter.setWorld("minecraft:overworld");
			radiusFilter.setOrigin(new BlockPos(10, 64, 20));
			radiusFilter.setRadius(5);
			radiusFilter.getIncludeUsers().add("Steve");
			assertEquals(2, db.countLogs(radiusFilter));

			// Rollback flag + undo history
			List<LogEntry> steveRows = db.queryLogs(radiusFilter, false, 10, 0);
			List<Long> ids = steveRows.stream().map(LogEntry::id).toList();
			db.setRolledBack(ids, true);
			db.recordRollback("Admin", false, ids);

			QueryFilter rolledFilter = new QueryFilter();
			rolledFilter.setRolledBackOnly(true);
			assertEquals(2, db.countLogs(rolledFilter));

			DatabaseManager.RollbackRecord undoRec = db.popLastRollback("Admin");
			assertNotNull(undoRec);
			assertFalse(undoRec.isRestore());
			assertEquals(2, undoRec.logIds().size());
			assertNull(db.popLastRollback("Admin"));

			// Purge older than 1 hour
			int purged = db.purgeOlderThan(now - 3600);
			assertEquals(1, purged);

			DatabaseManager.DbStats stats = db.getStats();
			assertEquals(2, stats.totalLogs());
			assertTrue(stats.fileSizeBytes() > 0);
		} finally {
			db.close();
		}
	}
}
