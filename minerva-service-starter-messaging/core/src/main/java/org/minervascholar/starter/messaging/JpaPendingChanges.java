package org.minervascholar.starter.messaging;

import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import org.springframework.dao.support.DataAccessUtils;
import org.springframework.orm.jpa.EntityManagerFactoryInfo;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class JpaPendingChanges implements PendingChanges {

    private final List<EntityManagerFactory> factories;

    JpaPendingChanges(List<EntityManagerFactory> factories) {
        this.factories = factories;
    }

    @Override
    public void flush() {
        factories.forEach(JpaPendingChanges::flush);
    }

    private static void flush(EntityManagerFactory factory) {
        if (TransactionSynchronizationManager.getResource(factory) instanceof EntityManagerHolder holder
                && holder.isSynchronizedWithTransaction()) {
            try {
                holder.getEntityManager().flush();
            } catch (RuntimeException exception) {
                throw translated(factory, exception);
            }
        }
    }

    // O serviço recebe a mesma exceção que receberia do Spring no commit.
    private static RuntimeException translated(EntityManagerFactory factory, RuntimeException exception) {
        return factory instanceof EntityManagerFactoryInfo info && info.getJpaDialect() != null
                ? DataAccessUtils.translateIfNecessary(exception, info.getJpaDialect())
                : exception;
    }
}
