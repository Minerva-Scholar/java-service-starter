# Guia de Implementação e Testes (`java-service-starter`)

Este documento define as convenções obrigatórias específicas do repositório **`java-service-starter`** (`org.minervascholar:minerva-service-starter` e os módulos dele). As regras comuns a todos os repositórios backend (estilo Java, erros RFC 9457, observabilidade, testes etc.) estão na página [Engenharia Backend](https://minerva-scholar.github.io/platform-docs/engineering/backend/) e não são repetidas aqui.

---

## 1. Auto-configuração

- **Beans substituíveis:** todo bean registrado pela auto-configuração usa `@ConditionalOnMissingBean`, permitindo que o serviço consumidor o substitua por uma implementação própria.

---

## 2. Módulos

- **Dependências:** uma biblioteca que só parte dos serviços usa fica em um módulo próprio ou é opcional, para não pesar nos demais.
- **Versão única:** todos os módulos têm a versão do `minerva-service-starter-parent`. A release publica todos juntos, depois que os testes de todos passam.
- **Ferramenta de mensageria isolada:** o `minerva-service-starter-messaging-core` define a API e as garantias, sem nenhuma biblioteca de mensageria, nem nos testes. O mecanismo que cumpre cada garantia fica no módulo da ferramenta, com a própria auto-configuração, que pode ser desligada sem mudar o core.
- **O que o módulo de uma ferramenta cumpre:**
    - registra um `MessageTransport`, que só termina com a mensagem guardada, mantém a ordem por chave, respeita o `minerva.messaging.publish-timeout` e não envia nada depois de lançar um erro;
    - registra um `MessagingAvailability`, que responde em até 2 segundos;
    - transforma as falhas da ferramenta em `ServiceUnavailableException`;
    - cria os tópicos de `TopicDeclarations` em segundo plano, até conseguir, sem impedir a subida do serviço, com o paralelismo declarado e sem apagar nenhuma mensagem não consumida antes da retenção;
    - usa no servidor os nomes dados por `TopicNames`, para respeitar o prefixo da instalação.
- **Testes da mensageria:** os testes das garantias usam só a API sempre que possível, para servirem a outra ferramenta. Os do mecanismo ficam no módulo da ferramenta.
