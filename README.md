# java-service-starter

Bibliotecas Spring Boot compartilhadas pelos microsserviços Java do projeto **Minerva-Scholar** (Java 21 LTS, Spring Boot `4.1.3`).

## Módulos

| Módulo (`org.minervascholar`) | Pasta | Quem declara |
| --- | --- | --- |
| `minerva-service-starter` | `minerva-service-starter/` | Todos os serviços |
| `minerva-service-starter-messaging` | `minerva-service-starter-messaging/starter/` | Só quem publica ou consome mensagens. Não tem código: traz a API e, só em execução, a ferramenta de mensageria |
| `minerva-service-starter-messaging-test` | `minerva-service-starter-messaging/test/` | Quem declara o de mensageria, com `scope` `test`. Traz as classes base dos testes de integração |
| `minerva-service-starter-messaging-core` | `minerva-service-starter-messaging/core/` | Nenhum serviço diretamente. É a API usada pelo código dos serviços, igual em qualquer ferramenta |
| `minerva-service-starter-messaging-kafka` | `minerva-service-starter-messaging/kafka/implementation/` | Nenhum serviço diretamente. É a implementação da API no Kafka |
| `minerva-service-starter-messaging-kafka-test` | `minerva-service-starter-messaging/kafka/test/` | Nenhum serviço diretamente. É o servidor do Kafka usado pelas classes base dos testes |

Os módulos saem na mesma release, sempre com a mesma versão. O `minerva-service-starter-parent` guarda a configuração comum do build e não é declarado pelos serviços.

## O que o `minerva-service-starter` fornece

Auto-configuração ativada automaticamente em aplicações web Servlet (`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`):

- **Contexto de requisição HTTP:** `RequestContext`, `RequestContextExtractor` e `RequestContextArgumentResolver` (injeção direta de `RequestContext` em parâmetros de controllers). O contexto traz os cabeçalhos de identidade preenchidos pelo `gateway`: `userId()`, `userEmail()`, `accountType()`, `profiles()` (perfis de `X-User-Profiles`, separados por espaço) e `requestId()`, além de `requireUserIdAsUuid()`. `userId()`, `userEmail()` e `profiles()` são obrigatórios, porque toda conta tem esses dados: se o cabeçalho não veio, como ao rodar o serviço sem o `gateway`, o acesso lança `UnauthorizedException` (`401`) em vez de assumir um valor padrão. `X-User-Profiles` vazio vira lista vazia, e ausente é falha. `accountType()` devolve `Optional`, vazio quando o cabeçalho falta ou está em branco, porque nem toda conta tem esse dado. O `requestId()` também é opcional, então uma rota pública pode receber o `RequestContext` só para lê-lo.
- **Declaração de acesso e política de acesso:** o acesso é declarado no controller, em métodos ou na classe. `@RequireScope` marca a rota protegida, e os escopos da classe e do método são combinados. `@PublicEndpoint` marca a rota pública. Um endpoint sem anotação exige só o login. O starter não verifica permissão: ele publica a regra de todos os endpoints em `GET /<service>/internal/access-policy`, e o `gateway` a aplica. A política lista cada combinação de método e caminho (`*` quando o mapeamento não restringe o método) com a regra `PUBLIC`, `AUTHENTICATED` ou `SCOPES` e os escopos exigidos. Ficam de fora os caminhos fora de `/<service>/`, os que contêm `/internal/` e os endpoints do springdoc. O starter acrescenta como públicos `GET /<service>/health` e, com o profile `dev` e o springdoc ligado, `GET /<service>/docs/**`. Os records do contrato (`AccessPolicy`, `AccessPolicyEndpoint`, `AccessRule`) e o bean `AccessPolicyProvider`, que devolve a política do próprio serviço, ficam no pacote `org.minervascholar.starter.access`. Um endpoint com `@PublicEndpoint` e `@RequireScope` ao mesmo tempo, ou com `@RequireScope` sem escopo, impede a aplicação de iniciar.
- **Paginação padronizada (`PageResponse<T>`):** envelope padrão (`content`, `page`, `size`, `totalElements`, `totalPages`) com fábricas `PageResponse.from(Page<T>)` e `PageResponse.from(Page<E>, mapper)` habilitadas opcionalmente quando o serviço utiliza Spring Data (`spring-data-commons` como dependência opcional).
- **Health check padronizado (`HealthResponse`):** envelope comum (`status`, `dependencies`) com constantes `STATUS_UP`, `STATUS_DOWN`, `STATUS_DEGRADED` e fábricas `HealthResponse.up(...)` / `HealthResponse.degraded(...)`.
- **Paginação de entrada (`PageQuery`):** record com `page` (padrão `0`, mínimo `0`) e `size` (padrão `20`, entre `1` e `100`), recebido no controller como `@Valid PageQuery` e convertido com `toPageable(Sort)`.
- **Header `Location` (`Locations`):** `Locations.of(RoomController.class, c -> c.findById(created.id()))` gera o caminho relativo a partir do `@GetMapping` do recurso criado, inclusive quando a criação é aninhada em outro recurso.
- **Normalização de texto de entrada (`TextNormalizer`):** `TextNormalizer.trim(...)` para campos obrigatórios (remove espaços nas pontas e preserva `null`) e `TextNormalizer.trimToNull(...)` para campos opcionais (texto vazio ou em branco vira `null`).
- **Documentação OpenAPI (springdoc-openapi):** ativa apenas com o profile `dev` do Spring. Publica a especificação de cada versão da API em `/<service>/docs/openapi/v<N>` (caminhos `/<service>/v<N>/**`, sem as rotas `/internal/`) e o Swagger UI em `/<service>/docs/swagger-ui`, com o esquema de autenticação Bearer e os escopos exigidos de cada operação na descrição e na extensão `x-required-scopes`. As operações com `@PublicEndpoint` saem sem o requisito Bearer. O `<service>` vem de `spring.application.name`, e as versões, de `minerva.openapi.api-versions` (padrão `v1`). Cada especificação traz a versão da API em `info.version`. Objetos recebidos como parâmetros de query, como o `PageQuery`, aparecem como parâmetros separados: `page` e `size` são opcionais e trazem os limites e os valores padrão. Sem o profile `dev`, a especificação e o Swagger UI ficam desligados.
- **Observabilidade (OpenTelemetry + MDC):** integra `spring-boot-starter-opentelemetry` (traces, métricas e logs via OTLP) e registra dois filtros, que levam os identificadores da requisição ao MDC e ao span atual.
    - **`RequestIdFilter` (`HIGHEST_PRECEDENCE + 5`):** propaga o `X-Request-Id` (`requestId` no MDC e `http.request.id` no span) e o devolve na resposta. Vem antes da autenticação do gateway, para que o identificador já esteja disponível durante ela e apareça nas respostas de erro dela.
    - **`UserIdFilter` (`HIGHEST_PRECEDENCE + 20`):** propaga o `X-User-Id` (`userId` no MDC e `enduser.id` no span) em rotas autenticadas. Vem depois da autenticação do gateway, que é quem preenche esse cabeçalho.
- **Tratamento padrão de erros (RFC 9457):** `DefaultProblemExceptionHandler`, `DomainException` (base das exceções de domínio dos serviços, convertida com o próprio `status`, `type`, `title` e `detail`), `DataIntegrityProblemExceptionHandler` (`DataIntegrityViolationException` vira `409 conflict` sem expor a *constraint*; registrado quando há `spring-tx` no classpath), `UnauthorizedException` e utilitário `ProblemDetails.of(...)` com `ProblemDetail` (`application/problem+json`) para erros de validação, autenticação (`401`), argumentos inválidos e falhas inesperadas (sem expor *stacktrace*). Configurado com `@Order(Ordered.HIGHEST_PRECEDENCE + 100)`, permitindo que handlers específicos de domínio com `@Order(Ordered.HIGHEST_PRECEDENCE)` tenham precedência.
- **Dependências fora do ar ou lentas:** o starter converte as falhas abaixo e as registra no log. A resposta não traz endereço, porta nem mensagem da exceção, e um handler do próprio serviço com `@Order(Ordered.HIGHEST_PRECEDENCE)` tem precedência.
    - **`503 service-unavailable`:** chamada do `RestClient` que não conseguiu conectar (conexão recusada, host não encontrado ou tempo de conexão esgotado) e falha de conexão com o banco, inclusive a espera por uma conexão do pool e a conexão que cai no meio da operação (`DatabaseProblemExceptionHandler`, que assume o lugar do `DefaultProblemExceptionHandler` quando há `spring-tx` no classpath). Erro de SQL continua `500`.
    - **`504 gateway-timeout`:** chamada do `RestClient` que conectou e não recebeu a resposta a tempo, e operação no banco que passou do limite, seja o do driver, o `statement_timeout` ou o `timeout` do `@Transactional`. A mensagem avisa que a operação pode ter sido concluída.
    - **`EntityManager` usado, ou associação *lazy* carregada, fora de um `@Repository`:** o Spring não traduz a exceção do Hibernate, e a resposta pode ser `500`.
    - **`ServiceUnavailableException`:** para a falha que não chega como uma dessas, como a verificação da mensageria. Aceita a causa, que vai só para o log.
    - **Limites do cliente HTTP do JDK, usado por padrão:** o tempo de leitura conta desde o início da conexão, então precisa ser maior que o de conexão para que a falha ao conectar vire `503`. Quando o tempo acaba com o corpo da resposta já em andamento, o cliente não informa que foi o tempo, e a resposta é `502`.
- **Tempos do pool de conexões:** 5 segundos de espera por uma conexão, em vez dos 30 do Hikari, e 1 segundo para validar cada conexão parada, em vez de 5, para que uma conexão perdida não consuma toda a espera. O serviço muda os valores em `spring.datasource.hikari.connection-timeout` e `spring.datasource.hikari.validation-timeout`, em milissegundos.
- **Limite de uma consulta no banco:** 20 segundos sem resposta (`socketTimeout` do driver do PostgreSQL), para que um banco que parou de responder não prenda a requisição nem a conexão do pool. As migrations do Flyway não têm esse limite.
    - **Para o serviço todo:** `spring.datasource.hikari.data-source-properties.socketTimeout`, em segundos, com o nome escrito exatamente assim. `0` desliga o limite.
    - **Para uma operação longa, como uma carga:** dentro da transação, `jdbcTemplate.execute((ConnectionCallback<Void>) connection -> { connection.setNetworkTimeout(Runnable::run, millis); return null; })`. Vale também para os repositórios JPA da mesma transação, e o pool devolve o limite padrão à conexão no fim. Numa requisição, continua valendo o tempo máximo do gateway.
    - **Para um limite menor:** `@Transactional(timeout = ...)`, em segundos.
    - **Gancho do pool:** o starter usa o `spring.datasource.hikari.exception-override-class-name` para reconhecer o tempo esgotado dentro de uma transação. Um serviço que defina o próprio gancho recebe `503` no lugar de `504` quando a falha do rollback esconde a original.
- **Clients HTTP (`RestClientFactory`):** cria o `RestClient` a partir de um builder que o serviço completa com a URL base e o tratamento de erros próprio, como em `factory.internal(builder -> builder.baseUrl(url))`. O serviço pede cada client de forma explícita, uma vez, no construtor da classe que o usa, porque cada chamada à fábrica cria um cliente HTTP novo. O `RestClient.Builder` do Spring continua como estava.
    - **`internal(...)`:** para chamar outro serviço do Minerva. Repassa o `X-Request-Id` e a identidade da requisição em andamento (`X-User-Id`, `X-User-Email`, `X-Account-Type` e `X-User-Profiles`) como chegaram, no lugar de um valor que o serviço tenha definido para o mesmo cabeçalho. O que não chegou não é enviado. O `X-Request-Id` vem do `requestId` do MDC, e a identidade, da requisição: os dois só existem na thread dela, então não são enviados em uma tarefa em outra thread. Uma resposta de erro lança `InternalServiceException`. **Limite:** o cliente HTTP do JDK troca por `?` os caracteres não ASCII dos cabeçalhos, como um acento em `X-User-Email`. O encaminhamento do gateway tem o mesmo limite.
    - **`external(...)`:** para chamar qualquer sistema fora do Minerva, inclusive o provedor de identidade. Não envia `X-Request-Id` nem identidade. Uma resposta de erro lança as exceções do Spring (`HttpClientErrorException` e `HttpServerErrorException`, ou `RestClientResponseException` num redirecionamento), e o serviço converte as relevantes para exceções próprias.
    - **Nos dois:** `traceparent` propagado e timeouts de 3 segundos para conectar e 5 para responder, ajustáveis em `minerva.http-client.connect-timeout` e `minerva.http-client.read-timeout`. `internal(connectTimeout, readTimeout, ...)` e `external(connectTimeout, readTimeout, ...)` definem os de um client específico. As propriedades `spring.http.clients.*` não mudam esses timeouts.
    - **Redirecionamento:** nenhum dos dois o segue, para que a identidade ou o corpo da requisição não vá para outro endereço, e a resposta é tratada como fora do padrão. O serviço que precisar dele em um client externo define a própria `requestFactory(...)` no builder, com `HttpRedirects.FOLLOW` e os timeouts, porque ela substitui a da fábrica.
    - **Conversão de erros pelo serviço:** com `defaultStatusHandler(...)` no builder, `onStatus(...)` na chamada ou `catch` da exceção. Numa chamada com `exchange(...)`, o tratamento da fábrica não se aplica, e o serviço trata a resposta por completo.
    - **Corpo da requisição:** fica inteiro em memória antes do envio, então os clients não servem para enviar arquivos grandes.
    - **Dependência:** o bean é registrado quando o serviço tem o `spring-boot-starter-restclient`, que é opcional no starter.
- **Erros respondidos por outro serviço:** valem quando o serviço que fez a chamada não trata o erro.
    - **Erro interno em `application/problem+json`:** é propagado com o mesmo `status`, `type`, `title`, `detail` e `errors`. O `instance` é o da rota que o usuário chamou. `InternalServiceException.problem()` devolve o erro recebido para o serviço que quiser tratá-lo.
    - **Erro interno que não deve aparecer para o usuário:** o serviço captura a `InternalServiceException` e lança `new BadGatewayException(exception)`. A resposta é `502 bad-gateway`, genérica, e o original vai para o log.
    - **`502 bad-gateway`:** último recurso, para erro externo que ninguém converteu e para resposta interna fora do padrão. O status e o corpo originais vão só para o log.
    - **Corpo no log:** limitado a 1000 caracteres, com os campos mais comuns de senha, token e segredo mascarados. O mascaramento reconhece nomes de campos, então não cobre todo formato. Num erro respondido e tratado pela fábrica, o corpo também fica fora do trace, porque a mensagem da exceção não o traz. Isso não vale para `createException()` dentro de `exchange(...)`, cuja mensagem traz o corpo, nem para uma resposta de sucesso ilegível, cuja falha pode citar um trecho.

Todos os beans são registrados com `@ConditionalOnMissingBean` e podem ser substituídos pelo serviço consumidor. Um serviço com banco que queira o próprio handler padrão de erros estende o `DatabaseProblemExceptionHandler`, e não o `DefaultProblemExceptionHandler`, para manter o `503` das falhas de conexão.

## O que o `minerva-service-starter-messaging` fornece

As regras estão em [Mensageria](https://minerva-scholar.github.io/platform-docs/engineering/messaging/). Por enquanto, o módulo cobre a declaração de tópicos, o consumo, a publicação direta e, com as [tabelas de mensageria](#tabelas-de-mensageria), a publicação junto com uma mudança no banco e o descarte das mensagens repetidas. Sem elas, o tratamento precisa aceitar a mesma mensagem mais de uma vez. O código do serviço usa só o pacote `org.minervascholar.starter.messaging` e, fora dos testes, não compila contra a ferramenta, que pode ser trocada sem mudar esse código.

```java
public static final MessageTopic TOPIC = MessageTopic.events("people.affiliation.v1");

@Bean
TopicDeclaration affiliationTopic() {
    return TopicDeclaration.of(TOPIC);
}

messagePublisher.publish(TOPIC, Message.of("people.affiliation.activated", personId, payload));
```

- **Tópico (`MessageTopic`):** `events(...)` ou `commands(...)`, com o nome no formato `<service>.<entity>.v<N>`. Quem publica e quem consome usam o mesmo. Com `.protectedContent()`, o conteúdo das mensagens é [criptografado](#mensagens-protegidas).
- **Declaração (`TopicDeclaration`):** um bean, só no serviço dono do contrato.
    - **`withParallelism(...)`:** quantas instâncias de um serviço leem o tópico ao mesmo tempo, sem perder a ordem por chave. O padrão é 3.
    - **`withRetention(...)`:** por quanto tempo, no mínimo, uma mensagem pode esperar para ser consumida. O padrão é 7 dias.
    - **Criação:** ocorre em segundo plano e é repetida até conseguir, sem impedir a subida do serviço. Dois beans para o mesmo tópico impedem a subida.
- **Mensagem (`Message`):** `Message.of(eventType, key, payload)` gera o `eventId` e usa o momento atual como `occurredAt`, que muda com `withOccurredAt(...)`. `withKey(...)` e `withPayload(...)` mantêm o `eventId`, para publicar a mesma mensagem em duas versões de um tópico. O `producer` é o `spring.application.name`, e o `correlationId`, o `requestId` da requisição em andamento, ou um novo sem ela.
- **Publicação direta (`MessagePublisher`):** só termina quando a mensageria confirma que guardou a mensagem. As mensagens de uma chave mantêm a ordem em que foram publicadas. Dentro de uma transação de banco, lança `IllegalStateException`.
    - **`InvalidMessageException`:** falta um campo, o `eventType` não é do tópico, o `payload` não é um objeto JSON ou a mensagem passa de 1.000.000 bytes. É um erro do código, e a resposta é `500`.
    - **`ServiceUnavailableException` (`503`):** a mensageria está fora do ar, não confirmou a tempo ou o tópico não existe. O starter para de tentar antes de responder, mas a mensageria ainda pode ter guardado uma mensagem cuja confirmação se perdeu.
- **Verificação (`MessagingAvailability`):** `requireAvailable(topic)` lança a mesma `ServiceUnavailableException` quando o tópico não existe ou não está em condições de aceitar mensagens. Serve para responder antes de começar uma operação que depende da publicação. A espera máxima é de 2 segundos.

| Propriedade | Padrão | Efeito |
| --- | --- | --- |
| `minerva.messaging.topic-prefix` | vazio | Separa as instalações que dividem um servidor. Com `insta`, o tópico `people.affiliation.v1` é `insta.people.affiliation.v1` no servidor. O nome no código e nas mensagens não muda. Aceita letras minúsculas, números e hífen |
| `minerva.messaging.publish-timeout` | `5s` | Tempo máximo da publicação direta, com mínimo de 1 segundo |
| `minerva.messaging.consumer.enabled` | `true` | Liga o consumo de mensagens nesta instância |
| `minerva.messaging.consumer.concurrency` | `1` | Mensagens de cada tópico tratadas ao mesmo tempo nesta instância, com mínimo de 1 |
| `minerva.messaging.processed-messages.enabled` | `false` | Descarta as mensagens repetidas. Cria a `tb_mensagem_processada` |
| `minerva.messaging.outbox.enabled` | `false` | Liga a publicação pela Outbox. Cria a `tb_outbox` |
| `minerva.messaging.outbox.poll-interval` | `1s` | Intervalo entre as buscas por mensagens a publicar na Outbox |
| `minerva.messaging.secret-keys` | vazio | Chaves dos tópicos protegidos, por nome de tópico |

### Consumo

Um bean por tópico, com um tratamento para cada `eventType`:

```java
@Bean
MessageConsumer affiliationConsumer(AccountSynchronizer accounts) {
    return MessageConsumer.of(MessageTopic.events("people.affiliation.v1"))
            .on("people.affiliation.activated", AffiliationChanged.class,
                    message -> accounts.synchronize(message.payload().personId()))
            .on("people.affiliation.deactivated", AffiliationChanged.class,
                    message -> accounts.synchronize(message.payload().personId()));
}
```

- **Consumidor:** é identificado pelo `spring.application.name`, que deve ser o nome técnico curto do serviço (`auth`). Mudar esse nome cria um consumidor novo, que recebe de novo as mensagens guardadas. As instâncias do serviço dividem o trabalho, e cada mensagem é confirmada depois de tratada.
- **Escala por instância:** duas propriedades ajustam o consumo sem mudar o código.
    - **`minerva.messaging.consumer.enabled`:** com `false`, a instância não lê nenhum tópico, e as outras tratam as mensagens. A publicação, a criação dos tópicos declarados, as tabelas de mensageria e as validações da subida continuam iguais. Serve para separar as instâncias que atendem o HTTP das que consomem.
    - **`minerva.messaging.consumer.concurrency`:** quantas mensagens de cada tópico a instância trata ao mesmo tempo. As de uma mesma chave continuam em ordem, uma de cada vez. O limite, somadas todas as instâncias, é o paralelismo do tópico, e o que passar disso fica parado, sem erro. Cada mensagem simultânea pode ocupar uma conexão do banco: some as de todos os tópicos consumidos às das requisições ao definir `spring.datasource.hikari.maximum-pool-size`. O tratamento precisa aceitar ser chamado por mais de uma thread.
- **Tópico:** o consumidor nunca o cria. Se ele ainda não existe, ou se a mensageria está fora do ar, o serviço sobe e o consumo começa quando for possível.
- **`ReceivedMessage<T>`:** o `payload`, a chave, o `eventId`, o `occurredAt`, o `producer` e o `correlationId`. Durante o tratamento, o `correlationId` é o `requestId` dos logs, dos clients internos e das mensagens publicadas.
- **Resultado do tratamento:**
    - **Sem erro:** a mensagem é confirmada.
    - **Qualquer exceção:** são até 5 tentativas, com esperas de 2, 4, 8 e 16 segundos. Depois da última, a mensagem vai para a DLT.
    - **`RejectedMessageException`:** a mensagem vai direto para a DLT, para uma falha que não adianta repetir.
    - **`RetryLaterException`:** o tratamento é repetido depois do tempo informado, sem contar como tentativa e sem limite. Serve para esperar a volta de outro sistema. As mensagens seguintes também esperam, então quem lança decide quando desistir.
- **`retry(...)`:** troca as esperas daquele consumidor. `retry(Duration.ofSeconds(1), Duration.ofSeconds(5))` faz até 3 tentativas, e `retry()`, uma só.
- **Mensagem inválida:** JSON malformado, campo do envelope ausente, mensagem sem chave, `payload` recusado pelo Bean Validation ou comando desconhecido vai direto para a DLT. Campos desconhecidos e eventos com `eventType` sem tratamento são ignorados.
- **DLT:** o starter a cria com o nome `<tópico>.<consumidor>.dlt` e a retenção do tópico de origem. A mensagem é guardada sem mudança, com o motivo, o momento e a posição de origem à parte, e cada envio gera um log de erro. Por enquanto, ela só pode ser vista no servidor.
- **Tópico protegido:** o log e a DLT levam só o tipo da exceção, porque a mensagem dela pode citar o conteúdo. Uma mensagem aberta que chegue nele vai para a DLT.
- **Encerramento:** o serviço espera até 15 segundos, no total, pelos tratamentos em andamento. Os que não terminarem são interrompidos, e as mensagens deles chegam de novo depois.
- **Configuração errada:** o serviço não sobe com dois `MessageConsumer` para o mesmo tópico, um `eventType` repetido ou de outro tópico, ou um consumidor sem tratamentos.

### Tabelas de mensageria

Um serviço com banco liga cada tabela pela própria propriedade, em `minerva.messaging`. O starter a cria no schema do serviço, depois das migrations dele e antes do JPA, então a tabela pode ser ligada a qualquer momento, inclusive em um serviço que já tem dados. O histórico de cada uma é separado (`flyway_schema_history_mensagem_processada` e `flyway_schema_history_outbox`), e o serviço não cria migrations para elas. Sem banco ou com o Flyway desligado, o serviço não sobe.

**Mensagens repetidas (`processed-messages`):** o starter abre a transação, grava o `eventId` e chama o tratamento. Uma mensagem já registrada é confirmada sem ser tratada.

- **Falha:** desfaz também o registro, e a nova tentativa trata a mensagem. O mesmo vale para a que vai para a DLT.
- **Mesma mensagem em duas instâncias:** a segunda espera, sem contar tentativas, até a primeira terminar.
- **O que fica fora da transação:** um tratamento com `REQUIRES_NEW`, em outra thread ou que chama outro sistema. Esse efeito pode se repetir e não é desfeito em uma falha.
- **Publicação no tratamento:** só pela Outbox, porque a direta recusa uma transação aberta.
- **Duração:** a transação ocupa uma conexão do banco durante todo o tratamento.
- **Limpeza:** os registros com mais de 30 dias são apagados.

**Outbox (`outbox`):** grava a mensagem na mesma transação que muda o banco, e uma tarefa a publica depois do commit.

```java
@Transactional
public void activate(UUID personId) {
    // mudança no banco
    outboxPublisher.publish(TOPIC, Message.of("people.affiliation.activated", personId.toString(), payload));
}
```

- **`OutboxPublisher`:** precisa de uma transação aberta no banco do serviço, que não seja só de leitura. Fora dela, lança `IllegalStateException`. A mensagem é validada, e a de um tópico protegido, criptografada, já na chamada. Se a transação for desfeita, inclusive por passar do `timeout`, nada é publicado.
- **Callback de entidade do JPA (`@PreUpdate` e semelhantes):** não publique nele. O JPA pode chamá-lo só no commit, tarde demais para gravar a mensagem, e a operação falha.
- **Mensageria fora do ar:** a operação termina normalmente, e as mensagens esperam na tabela, sem prazo. O mesmo vale para um tópico que ainda não existe.
- **Ordem:** as mensagens de uma chave saem na ordem dos commits. Para isso, as transações que publicam na mesma chave terminam uma de cada vez. Chaves diferentes às vezes também esperam, porque dividem 64 travas por tópico.
- **Falha ao publicar:** um tópico que falha não atrasa os outros e é tentado de novo em intervalos de 1 a 30 segundos. Uma mensagem recusada pela mensageria segura só as da mesma chave e gera um log de erro.
- **Uma instância por vez:** só uma instância do serviço publica em cada momento. Se ela cair no meio de um lote de até 100 mensagens ou 10 segundos, outra continua, e as do lote podem sair repetidas, com o mesmo `eventId`.
- **Conexões do banco:** a publicação usa uma enquanto envia um lote. Some-a ao definir `spring.datasource.hikari.maximum-pool-size`.
- **Limpeza:** as mensagens enviadas são apagadas depois de 1 dia. As não enviadas nunca são.
- **Gerenciador de transações:** as duas tabelas usam o único `PlatformTransactionManager` do serviço, do JPA ou do JDBC.

### Mensagens protegidas

Em um tópico protegido, o `payload` inteiro é criptografado antes de sair do serviço. A chave da mensagem e os demais campos do envelope continuam legíveis.

```java
public static final MessageTopic TOPIC = MessageTopic.commands("notification.email.v1").protectedContent();
```

```yaml
minerva:
  messaging:
    secret-keys:
      "[notification.email.v1]":
        current: ${NOTIFICATION_EMAIL_KEY_ID}   # 2026-12
        keys: ${NOTIFICATION_EMAIL_KEYS}        # 2026-12=<base64>,2027-03=<base64>
```

- **Quem configura:** todo serviço que publica ou consome o tópico, com o nome sem o prefixo da instalação e entre colchetes. A configuração fica no `application.yaml`, porque uma variável de ambiente não consegue representar os pontos do nome. As chaves vêm sempre de variáveis, como no exemplo: escrita direto no arquivo, uma chave também apareceria em alguns erros de configuração do Spring.
- **`keys`:** as chaves aceitas, no formato `<id>=<base64>`, separadas por vírgula. O id tem até 32 letras, números, pontos, hífens ou sublinhados. Cada uma tem 32 bytes aleatórios, como os gerados por `openssl rand -base64 32`.
- **`current`:** o id da chave usada para publicar. Para trocar a chave, primeiro inclua a nova em `keys` em todos os serviços, depois mude o `current` de quem publica e só então retire a antiga, quando nenhuma mensagem a usar.
- **Retenção:** a declaração de um tópico protegido precisa de `withRetention(...)` menor que os 7 dias do padrão.
- **Configuração errada:** o serviço não sobe com uma chave inválida, um nome de tópico sem colchetes, a declaração ou o consumo de um tópico protegido sem chave, a declaração dele com a retenção padrão, ou a declaração ou o consumo de um tópico que tem chave e não é protegido.
- **Tópico de outro serviço:** quem só publica nele não o declara, e o starter só o confere no uso. Se ele for protegido e não tiver chave, ou tiver chave e não for protegido, `requireAvailable(...)` e `publish(...)` lançam `IllegalStateException`. Sem a marca e sem a chave, a mensagem sai aberta, porque nada indica que o tópico é protegido.
- **Logs:** o starter não registra o conteúdo nem as chaves, nem mesmo em erros. O que o serviço registra por conta própria não é filtrado.
- **Tamanho:** o limite de 1.000.000 bytes vale depois da criptografia, que aumenta o conteúdo em cerca de um terço.

### Com o Kafka

- **Conexão:** o endereço e as credenciais vêm das propriedades `spring.kafka.*` do Spring, passadas por variáveis de ambiente, como `SPRING_KAFKA_BOOTSTRAP_SERVERS`. O `application.yaml` do serviço não cita o Kafka, e o serviço não declara beans próprios de `ProducerFactory`, `ConsumerFactory` nem de `KafkaAdmin`, que mudariam o servidor de destino.
- **Garantias:** a confirmação por todas as réplicas em sincronia, o produtor idempotente e a partição escolhida pela chave são fixos.
- **Tópicos:** a criação é repetida a cada 5 segundos. O paralelismo é o número de partições. A retenção define `retention.ms`, a remoção por tempo (`cleanup.policy`), blocos curtos (`segment.ms`), para que as mensagens vencidas saiam perto do prazo, e nenhum limite de tamanho (`retention.bytes`), que as apagaria antes. Em um tópico que já existe, essas configurações são ajustadas e as partições são mantidas, com um aviso no log quando a quantidade é diferente do paralelismo declarado.
- **Tamanho das mensagens:** o limite de 1.000.000 bytes fica abaixo do padrão do Kafka (1 MiB). Um servidor com limite menor recusa a mensagem, e a resposta também é `500`.
- **Falha em uma publicação:** o produtor é trocado por um novo, e as publicações em andamento no mesmo instante também recebem `503`.
- **Consumo:** o consumidor é um grupo com o nome do serviço, precedido do prefixo da instalação (`insta.auth`). Cada mensagem simultânea de um tópico (`concurrency`) usa um membro do grupo, com uma thread de leitura e outra de tratamento, e as partições de um membro são tratadas uma de cada vez. Uma mensagem lenta não tira o membro do grupo. Quando as partições são redistribuídas, ele termina o tratamento em andamento antes de entregá-las, por até 80% de `max.poll.interval.ms` (5 minutos por padrão). Como o grupo é um só, os outros tópicos do serviço também podem parar nesse intervalo.
- **DLT:** tem uma só partição, e a cada 10 minutos o starter confere se a retenção do tópico de origem mudou. O limite de tamanho é maior que o da origem, porque uma mensagem recebida com outra compressão pode ocupar mais espaço. O motivo, o momento e a posição ficam nos cabeçalhos `dead-letter-reason`, `dead-letter-at` e `dead-letter-source` (`<partição>:<posição>` no tópico de origem). Se ela não puder ser gravada, a mensagem não é confirmada, e o consumo do tópico espera.
- **Permissões:** a credencial do serviço precisa publicar nos tópicos que ele usa e consultar os tópicos e a configuração deles. A do dono de um tópico precisa também criá-lo e alterar a configuração dele. A de quem consome precisa ler o tópico, usar o grupo do serviço e criar a DLT, publicar nela e alterar a configuração dela.
- **Desligar:** `spring.autoconfigure.exclude` com `org.minervascholar.starter.messaging.kafka.KafkaMessagingAutoConfiguration`. Sem outra ferramenta no lugar, o serviço não sobe.

## Apoio a testes

O pacote `org.minervascholar.starter.testing` é usado apenas nos testes dos serviços. As dependências dele são opcionais no starter e já fazem parte do escopo de teste dos serviços (`spring-boot-starter-test`, `spring-boot-starter-webmvc-test`, `testcontainers-postgresql` e `spring-jdbc`):

- **`AbstractIntegrationTest`:** base dos testes de integração, com `@SpringBootTest`, `@AutoConfigureMockMvc`, `mockMvc`, `objectMapper`, `gatewayHeaders(...)` (cabeçalhos de identidade, com os perfis em `X-User-Profiles`), `authenticatedHeaders(...)` (o que o `gateway` envia numa rota autenticada: `X-User-Id`, `X-User-Email`, `X-Account-Type` e `X-User-Profiles` vazio, com `TEST_USER_ID`, `TEST_USER_EMAIL` e `TEST_ACCOUNT_TYPE` como padrão; tipo de conta `null` omite o cabeçalho, como numa conta técnica), `profileHeaders(...)` e `toJson(...)`. O serviço testado precisa de `spring.application.name`, que já vem do `application.yaml`.
- **`AbstractPostgresIntegrationTest`:** a mesma base, com um container `postgres:17-alpine` estático e compartilhado e o `jdbcTemplate`. A limpeza do banco fica no `@BeforeEach` de cada serviço e preserva toda tabela cujo nome começa com `flyway_schema_history`: sem o histórico, o starter tentaria criar de novo uma tabela de mensageria que já existe.
- **`ProblemResultMatchers.problem(status, type[, detailFragment])`:** verifica `status`, `Content-Type` `application/problem+json`, `type` exato e `detail` preenchido (opcionalmente contendo um trecho).

### Mensageria

O `minerva-service-starter-messaging-test` traz o pacote `org.minervascholar.starter.messaging.testing`, com a mensageria real em um container compartilhado por toda a suíte. O serviço não configura nada:

- **`AbstractMessagingIntegrationTest` e `AbstractPostgresMessagingIntegrationTest`:** as bases acima, sem banco e com PostgreSQL, com a mensageria e o `messaging`. Antes de cada teste, esperam a criação dos tópicos declarados, criam os consumidos e esperam as DLTs. Com `minerva.messaging.consumer.enabled` desligado, só os declarados são criados. Também esvaziam as tabelas de mensageria.
- **`messaging` (`MessagingTestClient`):**
    - **`awaitMessages(topic, count)`:** espera até 10 segundos por pelo menos `count` mensagens e devolve as publicadas desde o início do teste. As de uma mesma chave vêm na ordem em que foram publicadas.
    - **`messages(topic)`:** devolve as publicadas desde o início do teste. Serve para conferir que nada foi publicado. Com a Outbox, antes espera até 10 segundos que ela publique tudo o que as transações concluídas gravaram para o tópico, então uma lista vazia significa mesmo que nada foi publicado. Se a Outbox não conseguir, como quando o tópico não existe, o teste falha.
    - **`awaitDeadLetters(topic, count)` e `deadLetters(topic)`:** o mesmo para a DLT do serviço naquele tópico, com a chave e o conteúdo guardados. O conteúdo de um tópico protegido continua criptografado.
    - **`createTopic(topic)`:** cria o tópico de outro serviço em que o serviço testado publica, como o de um comando. Sem ele, a publicação recebe `503`, porque só o dono declara o tópico.
    - **`publish(topic, message)` e `publishJson(topic, key, envelope)`:** fazem o papel de outro serviço, com o `producer` `test` ou com um JSON de exemplo do contrato. Criam o tópico, se ele não existir.
    - **Tópico protegido:** o teste publica e lê o conteúdo aberto, inclusive o JSON de exemplo, e o auxiliar o criptografa com as chaves do serviço testado. A configuração de teste precisa ter uma chave, que não pode ser a de um ambiente real.
- **Isolamento:** cada contexto do Spring usa um prefixo próprio nos tópicos. Os testes que dividem um contexto veem só as mensagens publicadas desde o início de cada um, então não podem rodar em paralelo. Uma publicação que termine depois do fim de um teste aparece no seguinte: espere por ela antes de terminar. O mesmo vale para um tratamento em andamento. Para testar as falhas sem esperar 30 segundos, o serviço pode ler as esperas do `retry(...)` de uma propriedade.

## Estrutura

- `pom.xml`: configuração comum do build e lista dos módulos.
- `minerva-service-starter/`: auto-configuração e utilitários web compartilhados (`web/`), política de acesso (`access/`), padrão do pool de conexões (`database/`), clients HTTP (`client/`), documentação OpenAPI (`openapi/`) e apoio a testes dos serviços (`testing/`).
- `minerva-service-starter-messaging/`: agrupa os módulos de mensageria, sem `pom.xml` próprio.
    - `starter/`: módulo declarado pelos serviços, só com o `pom.xml` e os testes das garantias.
    - `core/`: API de mensageria, envelope, validações e o contrato do servidor usado nos testes.
    - `test/`: classes base e auxiliar dos testes de mensageria dos serviços, iguais em qualquer ferramenta.
    - `kafka/`: tudo o que é próprio do Kafka, com a implementação da API em `implementation/` e o servidor em container para os testes dos serviços em `test/`.

    As pastas `test/` são módulos publicados para os serviços. Os testes do próprio starter ficam no `src/test/` de cada módulo.
- `.github/workflows/`: pipelines de CI (`ci.yml`) e publicação de pacote no GitHub Packages (`release.yml`).

## Uso local

Os testes usam containers do PostgreSQL e do Kafka e precisam de um daemon Docker ativo. Para compilar, executar os testes e instalar no repositório Maven local (`~/.m2`):

```bash
./mvnw install
```

No Windows (PowerShell):

```powershell
.\mvnw.cmd install
```
