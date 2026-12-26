package org.minervascholar.starter.messaging.kafka;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.errors.InterruptException;

final class KafkaFutures {

    private KafkaFutures() {
    }

    static <T> T await(Future<T> future, Deadline deadline) {
        try {
            return future.get(deadline.remaining().toNanos(), TimeUnit.NANOSECONDS);
        } catch (ExecutionException exception) {
            throw exception.getCause() instanceof KafkaException failure
                    ? failure
                    : new KafkaException(exception.getCause());
        } catch (TimeoutException exception) {
            throw new org.apache.kafka.common.errors.TimeoutException("The messaging server did not answer in time.", exception);
        } catch (InterruptedException exception) {
            throw new InterruptException(exception);
        }
    }
}
