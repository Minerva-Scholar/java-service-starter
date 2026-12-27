package org.minervascholar.starter.messaging;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

public class RepeatingTask implements SmartLifecycle {

    public interface Work {

        Duration run(BooleanSupplier stopping);
    }

    private static final Logger log = LoggerFactory.getLogger(RepeatingTask.class);
    private static final Duration RETRY_INTERVAL = Duration.ofSeconds(5);
    private static final Duration STOP_LIMIT = Duration.ofSeconds(10);

    private final String name;
    private final Work work;
    private volatile Execution execution;

    public RepeatingTask(String name, Work work) {
        this.name = name;
        this.work = work;
    }

    @Override
    public synchronized void start() {
        if (execution == null) {
            execution = new Execution();
            execution.thread.start();
        }
    }

    @Override
    public synchronized void stop() {
        if (execution != null) {
            execution.stop();
            execution = null;
        }
    }

    @Override
    public boolean isRunning() {
        return execution != null;
    }

    private final class Execution {

        private final CountDownLatch stopRequested = new CountDownLatch(1);
        private final Thread thread = Thread.ofPlatform().daemon().name(name).unstarted(this::repeat);
        private Class<?> reported;

        private void repeat() {
            while (!stopping()) {
                try {
                    stopRequested.await(run().toMillis(), TimeUnit.MILLISECONDS);
                } catch (InterruptedException exception) {
                    return;
                }
            }
        }

        private Duration run() {
            try {
                Duration wait = work.run(this::stopping);
                reported = null;
                return wait;
            } catch (Throwable failure) {
                report(failure);
                return RETRY_INTERVAL;
            }
        }

        private void report(Throwable failure) {
            if (reported != failure.getClass()) {
                reported = failure.getClass();
                log.warn("Task '{}' failed. Trying again every {} seconds", name, RETRY_INTERVAL.toSeconds(), failure);
            }
        }

        private boolean stopping() {
            return stopRequested.getCount() == 0;
        }

        private void stop() {
            stopRequested.countDown();
            try {
                if (!thread.join(STOP_LIMIT)) {
                    thread.interrupt();
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
