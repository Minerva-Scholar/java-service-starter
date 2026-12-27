package org.minervascholar.starter.messaging;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import tools.jackson.databind.json.JsonMapper;

class RecordingTransport implements MessageTransport {

    record Sent(String topic, String key, int number) {
    }

    interface Behavior {

        void before(Sent message);
    }

    final List<Sent> sent = new CopyOnWriteArrayList<>();
    final AtomicInteger simultaneous = new AtomicInteger();
    volatile int mostSimultaneous;
    volatile Behavior behavior = message -> { };

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Override
    public void send(MessageTopic topic, String key, byte[] body) {
        mostSimultaneous = Math.max(mostSimultaneous, simultaneous.incrementAndGet());
        try {
            int number = jsonMapper.readTree(body).path("payload").path("number").asInt(0);
            Sent message = new Sent(topic.name(), key, number);
            behavior.before(message);
            sent.add(message);
        } finally {
            simultaneous.decrementAndGet();
        }
    }

    List<Integer> numbers() {
        return sent.stream().map(Sent::number).toList();
    }

    List<Integer> numbers(String topic) {
        return sent.stream().filter(message -> message.topic().equals(topic)).map(Sent::number).toList();
    }
}
