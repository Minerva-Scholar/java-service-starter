package org.minervascholar.starter.messaging.processed;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;

@Entity
@Table(name = "tb_mensagem_processada")
public class ProcessedMessageEntity {

    @Id
    @Column(name = "id_evento")
    private UUID eventId;

    @Configuration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = ProcessedMessageEntity.class)
    public static class Scan {
    }
}
