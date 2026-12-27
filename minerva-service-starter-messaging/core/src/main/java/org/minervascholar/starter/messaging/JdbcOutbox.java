package org.minervascholar.starter.messaging;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.minervascholar.starter.messaging.MessagingTables.Table;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public class JdbcOutbox {

    private static final String PUBLICATION_LOCK = "outbox:publication";
    // As chaves dividem um número fixo de travas, para uma transação com milhares delas não esgotar as do banco.
    private static final int LOCKS_PER_TOPIC = 64;
    private static final int CLEANING_BATCH = 1_000;
    // Maior que qualquer lote. Sem ela, valeria o limite padrão do serviço, e um lote interrompido sairia de novo.
    private static final Duration PUBLICATION_LIMIT = Duration.ofHours(1);

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactions;
    private final TransactionTemplate publications;
    private final AdvisoryLocks locks;
    private final String table;

    public JdbcOutbox(DataSource dataSource, PlatformTransactionManager transactionManager, MessagingTables tables) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.transactions = new TransactionTemplate(transactionManager);
        this.publications = new TransactionTemplate(transactionManager);
        this.publications.setTimeout(Math.toIntExact(PUBLICATION_LIMIT.toSeconds()));
        this.locks = new AdvisoryLocks(jdbcTemplate, tables.schema());
        this.table = tables.qualifiedName(Table.OUTBOX);
    }

    public boolean hasPending(MessageTopic topic) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM " + table + " WHERE topico = ? AND dt_envio IS NULL)",
                Boolean.class, topic.name()
        ));
    }

    // Espera a publicação em andamento, para que nenhuma mensagem apagada ainda saia depois.
    void clear() {
        publications.executeWithoutResult(transaction -> {
            locks.lock(PUBLICATION_LOCK);
            jdbcTemplate.update("DELETE FROM " + table);
        });
    }

    // Apaga um lote e diz se ainda pode haver outro.
    boolean deleteSentBefore(Duration age) {
        return Boolean.TRUE.equals(transactions.execute(transaction -> jdbcTemplate.update(
                "DELETE FROM " + table + " WHERE id_outbox IN (SELECT id_outbox FROM " + table
                        + " WHERE dt_envio < now() - make_interval(secs => ?) LIMIT ?)",
                age.toSeconds(), CLEANING_BATCH
        ) == CLEANING_BATCH));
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

    <T> T publishing(Supplier<T> publication, T whenAnotherInstancePublishes) {
        return publications.execute(transaction ->
                locks.tryLock(PUBLICATION_LOCK) ? publication.get() : whenAnotherInstancePublishes);
    }

    List<String> pendingTopics() {
        return jdbcTemplate.queryForList(
                "SELECT DISTINCT topico FROM " + table + " WHERE dt_envio IS NULL ORDER BY topico", String.class
        );
    }

    List<PendingMessage> pending(String topic, Set<String> withoutKeys, int limit) {
        return jdbcTemplate.query(
                "SELECT id_outbox, id_evento, chave FROM " + table
                        + " WHERE topico = ? AND dt_envio IS NULL AND NOT (chave = ANY (?)) ORDER BY id_outbox LIMIT ?",
                (row, number) -> new PendingMessage(
                        row.getLong("id_outbox"), row.getObject("id_evento", UUID.class), row.getString("chave")
                ),
                topic, withoutKeys.toArray(String[]::new), limit
        );
    }

    byte[] body(PendingMessage message) {
        return jdbcTemplate.queryForObject(
                "SELECT conteudo FROM " + table + " WHERE id_outbox = ?", String.class, message.id()
        ).getBytes(StandardCharsets.UTF_8);
    }

    void markAsSent(PendingMessage message) {
        jdbcTemplate.update("UPDATE " + table + " SET dt_envio = clock_timestamp() WHERE id_outbox = ?", message.id());
    }

    private static String keyLock(OutboxMessage message) {
        return "outbox:key:" + message.topic() + ":" + Math.floorMod(message.key().hashCode(), LOCKS_PER_TOPIC);
    }

    record PendingMessage(long id, UUID eventId, String key) {
    }
}
