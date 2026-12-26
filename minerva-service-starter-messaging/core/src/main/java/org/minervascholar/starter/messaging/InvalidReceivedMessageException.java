package org.minervascholar.starter.messaging;

// A mensagem vai para o log e para a DLT, então nunca cita o conteúdo recebido.
class InvalidReceivedMessageException extends RuntimeException {

    InvalidReceivedMessageException(String message) {
        super(message);
    }
}
