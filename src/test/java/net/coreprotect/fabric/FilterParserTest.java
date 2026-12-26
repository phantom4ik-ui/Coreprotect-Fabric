package net.coreprotect.fabric;

import net.coreprotect.fabric.command.FilterParser;
import net.coreprotect.fabric.model.ActionType;
import net.coreprotect.fabric.model.QueryFilter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FilterParserTest {
	@Test
	void parsesCompoundDurations() throws Exception {
		assertEquals(30, FilterParser.parseDurationSeconds("30s"));
		assertEquals(1800, FilterParser.parseDurationSeconds("30m"));
		assertEquals(5400, FilterParser.parseDurationSeconds("1h30m"));
		assertEquals(86400, FilterParser.parseDurationSeconds("1d"));
		assertEquals(604800, FilterParser.parseDurationSeconds("1w"));
		assertEquals(90061, FilterParser.parseDurationSeconds("1d1h1m1s"));
		assertThrows(FilterParser.ParseException.class, () -> FilterParser.parseDurationSeconds("invalid"));
	}

	@Test
	void parsesComplexFilterParameters() throws Exception {
		QueryFilter filter = FilterParser.parse(
				null,
				"u:Steve,!Alex t:2h r:25 a:+block,-container b:diamond_ore,stone e:dirt w:nether #preview #silent",
				true
		);
		assertEquals(1, filter.getIncludeUsers().size());
		assertEquals("Steve", filter.getIncludeUsers().getFirst());
		assertEquals(1, filter.getExcludeUsers().size());
		assertEquals("Alex", filter.getExcludeUsers().getFirst());
		assertEquals(25, filter.getRadius());
		assertTrue(filter.getIncludeActions().contains(ActionType.BLOCK_PLACE));
		assertTrue(filter.getIncludeActions().contains(ActionType.CONTAINER_REMOVE));
		assertEquals(2, filter.getIncludeTargets().size());
		assertEquals(1, filter.getExcludeTargets().size());
		assertEquals("minecraft:the_nether", filter.getWorld());
		assertTrue(filter.isPreview());
		assertTrue(filter.isSilent());
		assertNotNull(filter.getMinTimeEpoch());
	}

	@Test
	void requiresTimeForRollback() {
		assertThrows(FilterParser.ParseException.class, () -> FilterParser.parse(null, "u:Steve r:10", true));
	}
}
