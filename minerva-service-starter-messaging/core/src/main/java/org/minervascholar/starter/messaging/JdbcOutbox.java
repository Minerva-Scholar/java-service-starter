package org.minervascholar.starter.messaging;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.minervascholar.starter.messaging.MessagingTables.Table;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcOutbox {

    // As chaves dividem um número fixo de travas, para uma transação com milhares delas não esgotar as do banco.
    private static final int LOCKS_PER_TOPIC = 64;

    private final JdbcTemplate jdbcTemplate;
    private final AdvisoryLocks locks;
    private final String table;

    public JdbcOutbox(DataSource dataSource, MessagingTables tables) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.locks = new AdvisoryLocks(jdbcTemplate, tables.schema());
        this.table = tables.qualifiedName(Table.OUTBOX);
    }

    // As travas duram até o commit. Assim, entre duas transações com a mesma chave, a primeira a gravar é a primeira a
    // terminar, e a ordem da tabela é a ordem dos fatos.
    void add(List<OutboxMessage> messages) {
        locks.lockAll(messages.stream().map(JdbcOutbox::keyLock).collect(Collectors.toSet()));
        jdbcTemplate.batchUpdate(
                "INSERT INTO " + table + " (id_evento, topico, chave, conteudo) VALUES (?, ?, ?, ?)",
                messages.stream().map(message -> new Object[]{
                        message.eventId(),
                        message.topic(),
                        message.key(),
                        new String(message.body(), StandardCharsets.UTF_8)
                }).toList()
        );
    }

    private static String keyLock(OutboxMessage message) {
        return "outbox:key:" + message.topic() + ":" + Math.floorMod(message.key().hashCode(), LOCKS_PER_TOPIC);
    }
}
