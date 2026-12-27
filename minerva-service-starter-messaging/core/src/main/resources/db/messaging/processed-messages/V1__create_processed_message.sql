CREATE TABLE tb_mensagem_processada (
    id_evento UUID PRIMARY KEY,
    dt_processamento TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_mensagem_processada_dt_processamento
    ON tb_mensagem_processada (dt_processamento);
