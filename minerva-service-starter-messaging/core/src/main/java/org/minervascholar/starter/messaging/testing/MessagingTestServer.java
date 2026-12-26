package org.minervascholar.starter.messaging.testing;

import java.time.Duration;
import java.util.Map;

public interface MessagingTestServer {

    Map<String, String> connectionProperties();

    MessagingTestConnection connect(Duration answerLimit);
}
