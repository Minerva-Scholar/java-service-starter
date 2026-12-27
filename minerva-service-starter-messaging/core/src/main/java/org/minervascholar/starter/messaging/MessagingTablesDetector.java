package org.minervascholar.starter.messaging;

import java.util.Set;
import org.springframework.boot.sql.init.dependency.AbstractBeansOfTypeDatabaseInitializerDetector;

// Entre as migrations do serviço, que têm a ordem 1, e tudo o que usa o banco, como o JPA.
class MessagingTablesDetector extends AbstractBeansOfTypeDatabaseInitializerDetector {

    private static final int AFTER_THE_SERVICE_MIGRATIONS = 2;

    @Override
    protected Set<Class<?>> getDatabaseInitializerBeanTypes() {
        return Set.of(MessagingTables.class);
    }

    @Override
    public int getOrder() {
        return AFTER_THE_SERVICE_MIGRATIONS;
    }
}
