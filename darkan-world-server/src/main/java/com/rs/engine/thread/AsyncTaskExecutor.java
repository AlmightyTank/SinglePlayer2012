// This program is free software: you can redistribute it and/or modify
// it under the terms of the GNU General Public License as published by
// the Free Software Foundation, either version 3 of the License, or
// (at your option) any later version.
//
// This program is distributed in the hope that it will be useful,
// but WITHOUT ANY WARRANTY; without even the implied warranty of
// MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
// GNU General Public License for more details.
//
// You should have received a copy of the GNU General Public License
// along with this program.  If not, see <http://www.gnu.org/licenses/>.
//
//  Copyright (C) 2021 Trenton Kress
//  This file is part of project: Darkan
//
package com.rs.engine.thread;

import com.rs.Settings;
import com.rs.game.map.instance.InstanceBuilder;
import com.rs.game.tasks.WorldTasks;
import com.rs.lib.thread.CatchExceptionRunnable;
import com.rs.lib.util.Logger;
import com.rs.utils.Ticks;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AsyncTaskExecutor {
	public static volatile boolean SHUTDOWN;

	private static ScheduledExecutorService WORLD_THREAD_EXECUTOR;
	private static ScheduledExecutorService ASYNC_VTHREAD_EXECUTOR;
	private static final List<Future<?>> PENDING_FUTURES = new ObjectArrayList<>();
	/**
	 * Daemon platform threads rather than Thread.ofVirtual(): Android has no
	 * virtual threads. Matches the substitution in AsyncTaskScheduler.
	 */
	private static final java.util.concurrent.atomic.AtomicLong ASYNC_THREAD_COUNT = new java.util.concurrent.atomic.AtomicLong();
	private static final ThreadFactory ASYNC_THREAD_FACTORY = runnable -> {
		Thread thread = new Thread(runnable, "Async-" + ASYNC_THREAD_COUNT.getAndIncrement());
		thread.setDaemon(true);
		return thread;
	};

	public static void initExecutors() {
		Logger.info(AsyncTaskExecutor.class, "startThreads", "Initializing world threads...");
		ScheduledThreadPoolExecutor worldExecutor = new ScheduledThreadPoolExecutor(1, new WorldThreadFactory());
		worldExecutor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
		WORLD_THREAD_EXECUTOR = worldExecutor;
		ScheduledThreadPoolExecutor backgroundExecutor = new ScheduledThreadPoolExecutor(16, ASYNC_THREAD_FACTORY);
		backgroundExecutor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
		ASYNC_VTHREAD_EXECUTOR = backgroundExecutor;
	}

	public static void execute(Runnable command) {
		synchronized(PENDING_FUTURES) {
			Future<?> future = ASYNC_VTHREAD_EXECUTOR.submit(new CatchExceptionRunnable(command));
			PENDING_FUTURES.add(future);
			List<Future<?>> finished = new ArrayList<>();
			for (Future<?> f : PENDING_FUTURES)
				if (f.isDone())
					finished.add(f);
			for (Future<?> f : finished)
				PENDING_FUTURES.remove(f);
		}
	}

	public static void executeWorldThreadSafe(String methodName, CompletableFuture<Boolean> future, int timeoutSeconds, ThrowableRunnable operation) {
		AtomicBoolean completed = new AtomicBoolean(false);
		final int maxTicks = Ticks.fromSeconds(timeoutSeconds);
		AsyncTaskExecutor.execute(() -> {
			try {
				operation.run();
			} catch (Throwable e) {
				Logger.handle(AsyncTaskExecutor.class, "executeWorldThreadSafe:" + methodName, e);
			} finally {
				completed.set(true);
			}
		});
		WorldTasks.scheduleTimer(0, 0, tick -> {
			if (completed.get()) {
				future.complete(true);
				return false;
			}
			if (tick >= maxTicks) {
				future.completeExceptionally(new TimeoutException("Operation timed out."));
				return false;
			}
			return true;
		});
	}

	@FunctionalInterface
	public interface ThrowableRunnable {
		void run() throws Throwable;
	}

	public static void schedule(Runnable command, int delay) {
		ASYNC_VTHREAD_EXECUTOR.schedule(new CatchExceptionRunnable(command), delay*Settings.WORLD_CYCLE_MS, TimeUnit.MILLISECONDS);
	}

	public static void schedule(Runnable command, int startDelay, int delay) {
		ASYNC_VTHREAD_EXECUTOR.scheduleWithFixedDelay(new CatchExceptionRunnable(command), startDelay*Settings.WORLD_CYCLE_MS, delay*Settings.WORLD_CYCLE_MS, TimeUnit.MILLISECONDS);
	}

	public static boolean pendingTasks() {
		synchronized(PENDING_FUTURES) {
			List<Future<?>> finished = new ArrayList<>();
			for (Future<?> f : PENDING_FUTURES)
				if (f.isDone())
					finished.add(f);
			for (Future<?> f : finished)
				PENDING_FUTURES.remove(f);

			boolean allDone = true;
			for(Future<?> future : PENDING_FUTURES)
				if (!future.isDone())
					allDone = false;
			return !allDone;
		}
	}

	public static void shutdown() {
		ASYNC_VTHREAD_EXECUTOR.shutdown();
		SHUTDOWN = true;
	}

	public static void quiesceForShutdown() throws InterruptedException {
		SHUTDOWN = true;
		if (ASYNC_VTHREAD_EXECUTOR != null) {
			ASYNC_VTHREAD_EXECUTOR.shutdown();
			if (!ASYNC_VTHREAD_EXECUTOR.awaitTermination(10, TimeUnit.SECONDS))
				throw new IllegalStateException("Background work did not stop; final save was not attempted concurrently.");
		}
		if (WORLD_THREAD_EXECUTOR != null) {
			WORLD_THREAD_EXECUTOR.shutdown();
			if (!WORLD_THREAD_EXECUTOR.awaitTermination(10, TimeUnit.SECONDS))
				throw new IllegalStateException("World work did not stop; final save was not attempted concurrently.");
		}
	}

	public static ScheduledExecutorService getWorldThreadExecutor() {
		return WORLD_THREAD_EXECUTOR;
	}
}
