package org.minervascholar.starter.messaging.testing;

import org.minervascholar.starter.messaging.MessageTopic;

// O que o serviço testado guarda no banco. Sem as tabelas de mensageria, não há nada a esperar nem a limpar.
interface StoredMessages {

    StoredMessages NONE = new StoredMessages() {

        @Override
        public boolean hasPending(MessageTopic topic) {
            return false;
        }

        @Override
        public void clear() {
        }
    };

    boolean hasPending(MessageTopic topic);

    void clear();
}
