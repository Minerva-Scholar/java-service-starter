package org.minervascholar.starter.messaging;

import java.util.UUID;

public interface ProcessedMessages {

    void handleOnce(UUID eventId, Handling handling) throws Exception;

    interface Handling {

        void run() throws Exception;
    }
}
