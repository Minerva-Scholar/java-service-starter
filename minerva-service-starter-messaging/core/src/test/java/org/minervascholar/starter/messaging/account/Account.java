package org.minervascholar.starter.messaging.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "tb_conta")
public class Account {

    @Id
    @Column(name = "id_conta")
    public Long id;

    @Column(name = "nome")
    public String name;

    @Column(name = "saldo")
    public int balance;
}
