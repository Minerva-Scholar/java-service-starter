CREATE TABLE tb_conta (
    id_conta BIGINT PRIMARY KEY,
    nome VARCHAR(50) NOT NULL UNIQUE,
    saldo INTEGER NOT NULL DEFAULT 0
);

INSERT INTO tb_conta (id_conta, nome) VALUES (1, 'first'), (2, 'second');
