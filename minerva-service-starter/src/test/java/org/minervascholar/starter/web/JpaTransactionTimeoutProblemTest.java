package org.minervascholar.starter.web;

import static org.minervascholar.starter.testing.ProblemResultMatchers.problem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Id;
import jakarta.persistence.PersistenceContext;
import java.time.Duration;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.minervascholar.starter.testing.AbstractPostgresIntegrationTest;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.annotation.PersistenceExceptionTranslationPostProcessor;
import org.springframework.http.HttpStatus;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.stereotype.Repository;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@TestPropertySource(properties = {"spring.application.name=database", "spring.flyway.enabled=false"})
class JpaTransactionTimeoutProblemTest extends AbstractPostgresIntegrationTest {

    private static final String READ_ENDPOINT = "/jpa-timeout/read";
    private static final String FLUSH_ENDPOINT = "/jpa-timeout/flush";
    private static final String COMMIT_ENDPOINT = "/jpa-timeout/commit";

    private static final String TYPE_GATEWAY_TIMEOUT = "gateway-timeout";
    private static final String DETAIL_MAY_HAVE_BEEN_COMPLETED = "may have been completed";
    private static final int SERVICE_LIMIT_SECONDS = 1;
    private static final int ITEM_ID = 1;
    private static final Map<String, String> CREATE_TABLES = Map.of("hibernate.hbm2ddl.auto", "create");

    @ParameterizedTest
    @ValueSource(strings = {READ_ENDPOINT, FLUSH_ENDPOINT, COMMIT_ENDPOINT})
    void respondsGatewayTimeoutWhenTheTransactionLimitIsExceeded(String endpoint) throws Exception {
        mockMvc.perform(get(endpoint))
                .andExpect(problem(HttpStatus.GATEWAY_TIMEOUT, TYPE_GATEWAY_TIMEOUT, DETAIL_MAY_HAVE_BEEN_COMPLETED));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import({ItemRepository.class, SlowController.class})
    static class TestApplication {

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
            LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setManagedTypes(PersistenceManagedTypes.of(Item.class.getName()));
            factory.setJpaPropertyMap(CREATE_TABLES);
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory entityManagerFactory) {
            return new JpaTransactionManager(entityManagerFactory);
        }

        @Bean
        static PersistenceExceptionTranslationPostProcessor exceptionTranslation() {
            return new PersistenceExceptionTranslationPostProcessor();
        }
    }

    @RestController
    static class SlowController {

        private final ItemRepository items;
        private final TransactionTemplate limitedTransaction;

        SlowController(ItemRepository items, PlatformTransactionManager transactionManager) {
            this.items = items;
            this.limitedTransaction = new TransactionTemplate(transactionManager);
            this.limitedTransaction.setTimeout(SERVICE_LIMIT_SECONDS);
        }

        @GetMapping(READ_ENDPOINT)
        void read() {
            limitedTransaction.executeWithoutResult(status -> {
                waitForServiceLimit();
                items.find(ITEM_ID);
            });
        }

        @GetMapping(FLUSH_ENDPOINT)
        void flush() {
            limitedTransaction.executeWithoutResult(status -> {
                items.save(new Item(ITEM_ID));
                waitForServiceLimit();
                items.flush();
            });
        }

        @GetMapping(COMMIT_ENDPOINT)
        void commit() {
            limitedTransaction.executeWithoutResult(status -> {
                items.save(new Item(ITEM_ID));
                waitForServiceLimit();
            });
        }

        private static void waitForServiceLimit() {
            try {
                Thread.sleep(Duration.ofSeconds(SERVICE_LIMIT_SECONDS).plusMillis(100));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Repository
    static class ItemRepository {

        @PersistenceContext
        private EntityManager entityManager;

        void save(Item item) {
            entityManager.persist(item);
        }

        Item find(int id) {
            return entityManager.find(Item.class, id);
        }

        void flush() {
            entityManager.flush();
        }
    }

    @Entity(name = "jpa_timeout_item")
    static class Item {

        @Id
        private Integer id;

        protected Item() {
        }

        Item(Integer id) {
            this.id = id;
        }
    }
}
