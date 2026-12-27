package org.minervascholar.starter.messaging.testing;

import java.util.List;
import java.util.ServiceLoader;
import java.util.UUID;
import org.springframework.test.context.DynamicPropertyRegistry;

final class MessagingTestEnvironment {

    private static final MessagingTestServer SERVER = single(
            ServiceLoader.load(MessagingTestServer.class).stream().map(ServiceLoader.Provider::get).toList()
    );

    private static final String OUTBOX_POLL_INTERVAL = "50ms";

    private MessagingTestEnvironment() {
    }

    static MessagingTestServer server() {
        return SERVER;
    }

    // O Spring mantém vários contextos abertos durante a suíte. Com um prefixo para cada um, eles dividem o servidor sem
    // ler as mensagens uns dos outros.
    static void register(DynamicPropertyRegistry registry) {
        String prefix = "test-" + UUID.randomUUID().toString().substring(0, 8);
        SERVER.connectionProperties().forEach((name, value) -> registry.add(name, () -> value));
        registry.add("minerva.messaging.topic-prefix", () -> prefix);
        registry.add("minerva.messaging.outbox.poll-interval", () -> OUTBOX_POLL_INTERVAL);
    }

    static MessagingTestServer single(List<MessagingTestServer> servers) {
        if (servers.size() != 1) {
            throw new IllegalStateException("The tests need exactly one messaging tool, but found "
                    + servers.stream().map(server -> server.getClass().getName()).toList() + ".");
        }
        return servers.getFirst();
    }
}
