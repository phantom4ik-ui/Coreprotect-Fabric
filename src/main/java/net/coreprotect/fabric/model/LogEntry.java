package net.coreprotect.fabric.model;

import net.minecraft.core.BlockPos;

public record LogEntry(
		long id,
		long time,
		String actor,
		String actorUuid,
		String world,
		int x,
		int y,
		int z,
		ActionType action,
		String target,
		int amount,
		String oldState,
		String newState,
		String oldNbt,
		String newNbt,
		String extra,
		boolean rolledBack
) {
	public static LogEntry create(
			String actor,
			String actorUuid,
			String world,
			BlockPos pos,
			ActionType action,
			String target,
			int amount,
			String oldState,
			String newState,
			String oldNbt,
			String newNbt,
			String extra
	) {
		return new LogEntry(
				0L,
				System.currentTimeMillis() / 1000L,
				actor,
				actorUuid,
				world,
				pos.getX(),
				pos.getY(),
				pos.getZ(),
				action,
				target,
				amount,
				oldState,
				newState,
				oldNbt,
				newNbt,
				extra,
				false
		);
	}

	public BlockPos blockPos() {
		return new BlockPos(x, y, z);
	}

	public String shortTarget() {
		if (target == null) {
			return "unknown";
		}
		int idx = target.indexOf(':');
		if (idx > 0 && target.startsWith("minecraft:")) {
			return target.substring(idx + 1);
		}
		return target;
	}
}
