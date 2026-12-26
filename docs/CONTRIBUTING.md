# Guia de Implementação e Testes (`java-service-starter`)

Este documento define as convenções obrigatórias específicas do repositório **`java-service-starter`** (`org.minervascholar:minerva-service-starter` e os módulos dele). As regras comuns a todos os repositórios backend (estilo Java, erros RFC 9457, observabilidade, testes etc.) estão na página [Engenharia Backend](https://minerva-scholar.github.io/platform-docs/engineering/backend/) e não são repetidas aqui.

---

## 1. Auto-configuração

- **Beans substituíveis:** todo bean registrado pela auto-configuração usa `@ConditionalOnMissingBean`, permitindo que o serviço consumidor o substitua por uma implementação própria.

---

## 2. Módulos

- **Dependências:** uma biblioteca que só parte dos serviços usa fica em um módulo próprio ou é opcional, para não pesar nos demais.
- **Versão única:** todos os módulos têm a versão do `minerva-service-starter-parent`. A release publica todos juntos, depois que os testes de todos passam.
