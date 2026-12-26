# java-service-starter

Bibliotecas Spring Boot compartilhadas pelos microsserviços Java do projeto **Minerva-Scholar** (Java 21 LTS, Spring Boot `4.1.3`).

## Módulos

| Módulo (`org.minervascholar`) | Quem declara |
| --- | --- |
| `minerva-service-starter` | Todos os serviços |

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
    - **`EntityManager` usado fora de um `@Repository`:** o Spring não traduz a exceção do Hibernate, e a resposta pode ser `500`.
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

## Apoio a testes

O pacote `org.minervascholar.starter.testing` é usado apenas nos testes dos serviços. As dependências dele são opcionais no starter e já fazem parte do escopo de teste dos serviços (`spring-boot-starter-test`, `spring-boot-starter-webmvc-test`, `testcontainers-postgresql` e `spring-jdbc`):

- **`AbstractPostgresIntegrationTest`:** base dos testes de integração, com `@SpringBootTest`, `@AutoConfigureMockMvc`, um container `postgres:17-alpine` estático e compartilhado, `mockMvc`, `objectMapper`, `jdbcTemplate`, `gatewayHeaders(...)` (cabeçalhos de identidade, com os perfis em `X-User-Profiles`), `authenticatedHeaders(...)` (o que o `gateway` envia numa rota autenticada: `X-User-Id`, `X-User-Email`, `X-Account-Type` e `X-User-Profiles` vazio, com `TEST_USER_ID`, `TEST_USER_EMAIL` e `TEST_ACCOUNT_TYPE` como padrão; tipo de conta `null` omite o cabeçalho, como numa conta técnica), `profileHeaders(...)` e `toJson(...)`. O serviço testado precisa de `spring.application.name`, que já vem do `application.yaml`. A limpeza do banco fica no `@BeforeEach` de cada serviço.
- **`ProblemResultMatchers.problem(status, type[, detailFragment])`:** verifica `status`, `Content-Type` `application/problem+json`, `type` exato e `detail` preenchido (opcionalmente contendo um trecho).

## Estrutura

- `pom.xml`: configuração comum do build e lista dos módulos.
- `minerva-service-starter/`: auto-configuração e utilitários web compartilhados (`web/`), política de acesso (`access/`), padrão do pool de conexões (`database/`), clients HTTP (`client/`), documentação OpenAPI (`openapi/`) e apoio a testes dos serviços (`testing/`).
- `.github/workflows/`: pipelines de CI (`ci.yml`) e publicação de pacote no GitHub Packages (`release.yml`).

## Uso local

Os testes usam containers do PostgreSQL e precisam de um daemon Docker ativo. Para compilar, executar os testes e instalar no repositório Maven local (`~/.m2`):

```bash
./mvnw install
```

No Windows (PowerShell):

```powershell
.\mvnw.cmd install
```
