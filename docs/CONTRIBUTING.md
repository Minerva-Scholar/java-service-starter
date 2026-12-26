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
- **Conteúdo protegido:** a criptografia fica no core, e a ferramenta só recebe a mensagem pronta. Nenhum erro ou log do starter cita o conteúdo ou uma chave, nem na causa da exceção. O formato do `ciphertext` faz parte do contrato, e um teste o compara com um exemplo gerado fora do Java.
- **O que o módulo de uma ferramenta cumpre:**
    - registra um `MessageTransport`, que só termina com a mensagem guardada, mantém a ordem por chave, respeita o `minerva.messaging.publish-timeout` e não envia nada depois de lançar um erro;
    - registra um `MessagingAvailability`, que responde em até 2 segundos e antes confere a chave do tópico com `PayloadProtection.requireConsistent`;
    - transforma as falhas da ferramenta em `ServiceUnavailableException`;
    - cria os tópicos de `TopicDeclarations` em segundo plano, até conseguir, sem impedir a subida do serviço, com o paralelismo declarado e sem apagar nenhuma mensagem não consumida antes da retenção;
    - usa no servidor os nomes dados por `TopicNames`, para respeitar o prefixo da instalação.
- **Pasta por ferramenta:** cada ferramenta tem uma pasta em `minerva-service-starter-messaging/`, com o módulo da implementação em `implementation/` e o servidor dos testes em `test/`.
- **Testes da mensageria:** nenhum módulo mistura testes de ferramentas diferentes.
    - **Garantias:** usam só a API sempre que possível, para servirem a outra ferramenta. Ficam no `minerva-service-starter-messaging` e herdam da mesma classe base oferecida aos serviços.
    - **Mecanismo:** fica no módulo da ferramenta, que tem o próprio container, para testar configurações diferentes e a queda do servidor.
    - **Servidor usado pelos serviços:** cada ferramenta tem um módulo próprio, terminado em `-test`, que implementa o `MessagingTestServer` do core e o registra em `META-INF/services`. O `minerva-service-starter-messaging-test` usa o que estiver no classpath e não cita nenhuma ferramenta no código.
- **O que o servidor de testes de uma ferramenta cumpre:**
    - `connectionProperties` devolve tudo o que o serviço precisa para conectar, sem depender das variáveis do ambiente;
    - `startTest` recebe os tópicos conhecidos e passa a guardar as mensagens deles a partir desse momento. As de um tópico criado depois também são guardadas;
    - `messagesOfTheTest` pode ser chamado várias vezes, e devolve sempre todas as mensagens desde o `startTest`, em ordem por chave. Um tópico que não existe devolve uma lista vazia;
    - a leitura não tira mensagens dos consumidores do serviço;
    - `createTopic` aceita um tópico que já existe, e `send` só termina com a mensagem guardada;
    - sem resposta do servidor dentro do prazo recebido em `connect`, lança `AssertionError`.
