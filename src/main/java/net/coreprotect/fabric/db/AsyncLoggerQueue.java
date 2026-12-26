package net.coreprotect.fabric.db;

import net.coreprotect.fabric.CoreProtectFabric;
import net.coreprotect.fabric.config.CoreProtectConfig;
import net.coreprotect.fabric.model.LogEntry;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public class AsyncLoggerQueue {
	private final DatabaseManager db;
	private final ConcurrentLinkedQueue<LogEntry> queue = new ConcurrentLinkedQueue<>();
	private final ScheduledExecutorService writerExecutor;
	private final AtomicBoolean running = new AtomicBoolean(true);
	private final AtomicLong totalFlushed = new AtomicLong(0);

	public AsyncLoggerQueue(DatabaseManager db, CoreProtectConfig config) {
		this.db = db;
		this.writerExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
			Thread t = new Thread(r, "CoreProtect-Fabric-Consumer");
			t.setDaemon(true);
			return t;
		});
		this.writerExecutor.scheduleWithFixedDelay(
				this::flushOnce,
				config.flushIntervalMs,
				config.flushIntervalMs,
				TimeUnit.MILLISECONDS
		);
	}

	public void enqueue(LogEntry entry) {
		if (entry == null || !running.get()) {
			return;
		}
		CoreProtectConfig cfg = CoreProtectFabric.getConfig();
		if (cfg != null) {
			if (cfg.isUserIgnored(entry.actor())) {
				return;
			}
			if (entry.action().isBlockChange() && cfg.isBlockIgnored(entry.target())) {
				return;
			}
		}
		queue.offer(entry);
	}

	public int getPendingCount() {
		return queue.size();
	}

	public long getTotalFlushed() {
		return totalFlushed.get();
	}

	public void flushNowSync() {
		flushAll();
	}

	private void flushOnce() {
		try {
			int maxBatch = CoreProtectFabric.getConfig() != null ? CoreProtectFabric.getConfig().maxBatchSize : 1000;
			List<LogEntry> batch = new ArrayList<>(Math.min(maxBatch, 256));
			while (batch.size() < maxBatch) {
				LogEntry next = queue.poll();
				if (next == null) {
					break;
				}
				batch.add(next);
			}
			if (!batch.isEmpty()) {
				db.insertBatch(batch);
				totalFlushed.addAndGet(batch.size());
			}
		} catch (Exception e) {
			CoreProtectFabric.LOGGER.error("CoreProtect Consumer failed to flush batch", e);
		}
	}

	private void flushAll() {
		while (!queue.isEmpty()) {
			flushOnce();
		}
	}

	public void shutdown() {
		running.set(false);
		writerExecutor.shutdown();
		try {
			writerExecutor.awaitTermination(5, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		flushAll();
	}
}
