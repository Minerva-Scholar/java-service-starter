package org.minervascholar.starter.messaging.kafka;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.DisposableBean;

public class KafkaConnection implements DisposableBean {

    // Menor que os prazos do starter: com uma máquina do servidor fora do ar, sobra tempo para tentar outra.
    private static final int CONNECT_TIMEOUT_MS = 500;

    private final KafkaClient<Producer<String, byte[]>> producer;
    private final KafkaClient<Admin> admin;
    private final Duration publishTimeout;

    public KafkaConnection(
            Map<String, Object> producerConfig,
            Map<String, Object> adminConfig,
            Duration publishTimeout
    ) {
        this(producerFactory(producerConfig, publishTimeout), adminFactory(adminConfig), publishTimeout);
    }

    KafkaConnection(Supplier<Producer<String, byte[]>> producer, Supplier<Admin> admin, Duration publishTimeout) {
        this.producer = new KafkaClient<>("producer", producer, Producer::close);
        this.admin = new KafkaClient<>("admin", admin, Admin::close);
        this.publishTimeout = publishTimeout;
    }

    Producer<String, byte[]> producer(Deadline deadline) {
        return producer.get(deadline);
    }

    // Uma máquina que aceita a conexão e não responde pode prender o client a ela. Depois de um prazo esgotado, um
    // client novo volta a escolher entre todos os endereços.
    <T> T ask(Deadline deadline, Function<Admin, KafkaFuture<T>> question) {
        Admin client = admin.get(deadline);
        try {
            return KafkaFutures.await(question.apply(client), deadline);
        } catch (TimeoutException exception) {
            admin.discard(client);
            throw exception;
        }
    }

    // Só o fechamento garante que uma mensagem ainda na fila não seja enviada depois que quem publicou recebeu o erro.
    // Ele também recupera um produtor que o Kafka considera inutilizado, como depois de uma falha de autenticação.
    void discard(Producer<String, byte[]> failed) {
        producer.discard(failed);
    }

    Duration publishTimeout() {
        return publishTimeout;
    }

    @Override
    public void destroy() {
        producer.close();
        admin.close();
    }

    static Duration maxBlock(Duration publishTimeout) {
        return publishTimeout.multipliedBy(2).dividedBy(5);
    }

    private static Supplier<Producer<String, byte[]>> producerFactory(Map<String, Object> config, Duration timeout) {
        Map<String, Object> guaranteed = withConnectTimeout(config);
        guaranteed.put(ProducerConfig.ACKS_CONFIG, "all");
        guaranteed.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        guaranteed.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 5);
        guaranteed.put(ProducerConfig.RETRIES_CONFIG, Integer.MAX_VALUE);
        guaranteed.put(ProducerConfig.LINGER_MS_CONFIG, 0);
        guaranteed.put(ProducerConfig.PARTITIONER_IGNORE_KEYS_CONFIG, false);
        guaranteed.remove(ProducerConfig.PARTITIONER_CLASS_CONFIG);
        guaranteed.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, Math.toIntExact(maxBlock(timeout).toMillis()));
        guaranteed.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, Math.toIntExact(timeout.dividedBy(2).toMillis()));
        // Maior que o prazo do starter, que é quem desiste primeiro e fecha o produtor.
        guaranteed.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, Math.toIntExact(timeout.multipliedBy(2).toMillis()));
        return () -> new KafkaProducer<>(guaranteed, new StringSerializer(), new ByteArraySerializer());
    }

    private static Supplier<Admin> adminFactory(Map<String, Object> config) {
        Map<String, Object> adjusted = withConnectTimeout(config);
        return () -> Admin.create(adjusted);
    }

    private static Map<String, Object> withConnectTimeout(Map<String, Object> config) {
        Map<String, Object> adjusted = new HashMap<>(config);
        adjusted.putIfAbsent(CommonClientConfigs.SOCKET_CONNECTION_SETUP_TIMEOUT_MS_CONFIG, CONNECT_TIMEOUT_MS);
        adjusted.putIfAbsent(CommonClientConfigs.SOCKET_CONNECTION_SETUP_TIMEOUT_MAX_MS_CONFIG, CONNECT_TIMEOUT_MS);
        return adjusted;
    }
}
