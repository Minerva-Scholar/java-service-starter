package org.minervascholar.starter.messaging;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.stream.LongStream;
import org.springframework.jdbc.core.JdbcTemplate;

// Travas do PostgreSQL que valem até o fim da transação. Os números são do banco inteiro, que os serviços dividem, então
// cada um vem do schema e do que é travado.
class AdvisoryLocks {

    private final JdbcTemplate jdbcTemplate;
    private final String schema;

    AdvisoryLocks(JdbcTemplate jdbcTemplate, String schema) {
        this.jdbcTemplate = jdbcTemplate;
        this.schema = schema;
    }

    boolean tryLock(String subject) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT pg_try_advisory_xact_lock(?)", Boolean.class, number(subject)
        ));
    }

    void lock(String subject) {
        lock(number(subject));
    }

    // Todas as transações travam na mesma ordem, e por isso nenhuma espera por outra que espera por ela.
    void lockAll(Iterable<String> subjects) {
        LongStream.Builder numbers = LongStream.builder();
        subjects.forEach(subject -> numbers.add(number(subject)));
        numbers.build().distinct().sorted().forEach(this::lock);
    }

    private void lock(long number) {
        jdbcTemplate.query("SELECT pg_advisory_xact_lock(?)", row -> { }, number);
    }

    private long number(String subject) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((schema + "\n" + subject).getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.wrap(hash).getLong();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }
}
