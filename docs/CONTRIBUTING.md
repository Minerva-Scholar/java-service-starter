# Guia de Implementação e Testes (`java-service-starter`)

Este documento define as convenções obrigatórias específicas do repositório **`java-service-starter`** (`org.minervascholar:minerva-service-starter`). As regras comuns a todos os repositórios backend (estilo Java, erros RFC 9457, observabilidade, testes etc.) estão na página [Engenharia Backend](https://minerva-scholar.github.io/platform-docs/engineering/backend/) e não são repetidas aqui.

---

## 1. Auto-configuração

- **Beans substituíveis:** todo bean registrado pela auto-configuração usa `@ConditionalOnMissingBean`, permitindo que o serviço consumidor o substitua por uma implementação própria.
