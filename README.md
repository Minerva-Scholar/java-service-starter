# java-service-starter

Biblioteca Spring Boot starter (`org.minervascholar:minerva-service-starter`) compartilhada pelos microsserviços Java do projeto **Minerva-Scholar** (Java 21 LTS, Spring Boot `4.1.3`).

## O que fornece

Auto-configuração ativada automaticamente em aplicações web Servlet (`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`):

- **Contexto de requisição HTTP:** `RequestContext`, `RequestContextExtractor` e `RequestContextArgumentResolver` (injeção direta de `RequestContext` em parâmetros de controllers). O contexto traz os cabeçalhos de identidade preenchidos pelo `gateway`: `userId()`, `userEmail()`, `tenantId()`, `accountType()`, `profiles()` (perfis de `X-User-Profiles`, separados por espaço) e `requestId()`, além de `requireUserIdAsUuid()`. `userId()`, `userEmail()` e `profiles()` são obrigatórios, porque toda conta tem esses dados: se o cabeçalho não veio, como ao rodar o serviço sem o `gateway`, o acesso lança `UnauthorizedException` (`401`) em vez de assumir um valor padrão. `X-User-Profiles` vazio vira lista vazia, e ausente é falha. `tenantId()` e `accountType()` devolvem `Optional`, vazio quando o cabeçalho falta ou está em branco, porque nem toda conta tem esses dados. O `requestId()` também é opcional, então uma rota pública pode receber o `RequestContext` só para lê-lo.
- **Declaração de acesso e política de acesso:** o acesso é declarado no controller, em métodos ou na classe. `@RequireScope` marca a rota protegida, e os escopos da classe e do método são combinados. `@PublicEndpoint` marca a rota pública. Um endpoint sem anotação exige só o login. O starter não verifica permissão: ele publica a regra de todos os endpoints em `GET /<service>/internal/access-policy`, e o `gateway` a aplica. A política lista cada combinação de método e caminho (`*` quando o mapeamento não restringe o método) com a regra `PUBLIC`, `AUTHENTICATED` ou `SCOPES` e os escopos exigidos. Ficam de fora os caminhos fora de `/<service>/`, os que contêm `/internal/` e os endpoints do springdoc. O starter acrescenta como públicos `GET /<service>/health` e, com o profile `dev` e o springdoc ligado, `GET /<service>/docs/**`. Os records do contrato (`AccessPolicy`, `AccessPolicyEndpoint`, `AccessRule`) e o bean `AccessPolicyProvider`, que devolve a política do próprio serviço, ficam no pacote `org.minervascholar.starter.access`. Um endpoint com `@PublicEndpoint` e `@RequireScope` ao mesmo tempo, ou com `@RequireScope` sem escopo, impede a aplicação de iniciar.
- **Paginação padronizada (`PageResponse<T>`):** envelope padrão (`content`, `page`, `size`, `totalElements`, `totalPages`) com fábricas `PageResponse.from(Page<T>)` e `PageResponse.from(Page<E>, mapper)` habilitadas opcionalmente quando o serviço utiliza Spring Data (`spring-data-commons` como dependência opcional).
- **Health check padronizado (`HealthResponse`):** envelope comum (`status`, `dependencies`) com constantes `STATUS_UP`, `STATUS_DOWN`, `STATUS_DEGRADED` e fábricas `HealthResponse.up(...)` / `HealthResponse.degraded(...)`.
- **Paginação de entrada (`PageQuery`):** record com `page` (padrão `0`, mínimo `0`) e `size` (padrão `20`, entre `1` e `100`), recebido no controller como `@Valid PageQuery` e convertido com `toPageable(Sort)`.
- **Header `Location` (`Locations`):** `Locations.of(RoomController.class, c -> c.findById(created.id()))` gera o caminho relativo a partir do `@GetMapping` do recurso criado, inclusive quando a criação é aninhada em outro recurso.
- **Normalização de texto de entrada (`TextNormalizer`):** `TextNormalizer.trim(...)` para campos obrigatórios (remove espaços nas pontas e preserva `null`) e `TextNormalizer.trimToNull(...)` para campos opcionais (texto vazio ou em branco vira `null`).
- **Documentação OpenAPI (springdoc-openapi):** ativa apenas com o profile `dev` do Spring. Publica a especificação de cada versão da API em `/<service>/docs/openapi/v<N>` (caminhos `/<service>/v<N>/**`, sem as rotas `/internal/`) e o Swagger UI em `/<service>/docs/swagger-ui`, com o esquema de autenticação Bearer e os escopos exigidos de cada operação na descrição e na extensão `x-required-scopes`. As operações com `@PublicEndpoint` saem sem o requisito Bearer. O `<service>` vem de `spring.application.name`, e as versões, de `minerva.openapi.api-versions` (padrão `v1`). Cada especificação traz a versão da API em `info.version`. Objetos recebidos como parâmetros de query, como o `PageQuery`, aparecem como parâmetros separados: `page` e `size` são opcionais e trazem os limites e os valores padrão. Sem o profile `dev`, a especificação e o Swagger UI ficam desligados.
- **Observabilidade (OpenTelemetry + MDC):** integra `spring-boot-starter-opentelemetry` (traces, métricas e logs via OTLP) e registra automaticamente `ObservabilityContextFilter`, propagando `X-Request-Id` (`requestId` / `http.request.id`) e `X-User-Id` (`userId` / `enduser.id`, em rotas autenticadas) no MDC e no span OpenTelemetry atual.
- **Tratamento padrão de erros (RFC 9457):** `DefaultProblemExceptionHandler`, `DomainException` (base das exceções de domínio dos serviços, convertida com o próprio `status`, `type`, `title` e `detail`), `DataIntegrityProblemExceptionHandler` (`DataIntegrityViolationException` vira `409 conflict` sem expor a *constraint*; registrado quando há `spring-tx` no classpath), `UnauthorizedException` e utilitário `ProblemDetails.of(...)` com `ProblemDetail` (`application/problem+json`) para erros de validação, autenticação (`401`), argumentos inválidos e falhas inesperadas (sem expor *stacktrace*). Configurado com `@Order(Ordered.HIGHEST_PRECEDENCE + 100)`, permitindo que handlers específicos de domínio com `@Order(Ordered.HIGHEST_PRECEDENCE)` tenham precedência.

Todos os beans são registrados com `@ConditionalOnMissingBean` e podem ser substituídos pelo serviço consumidor.

## Apoio a testes

O pacote `org.minervascholar.starter.testing` é usado apenas nos testes dos serviços. As dependências dele são opcionais no starter e já fazem parte do escopo de teste dos serviços (`spring-boot-starter-test`, `spring-boot-starter-webmvc-test`, `testcontainers-postgresql` e `spring-jdbc`):

- **`AbstractPostgresIntegrationTest`:** base dos testes de integração, com `@SpringBootTest`, `@AutoConfigureMockMvc`, um container `postgres:17-alpine` estático e compartilhado, `mockMvc`, `objectMapper`, `jdbcTemplate`, `gatewayHeaders(...)` (cabeçalhos de identidade, com os perfis em `X-User-Profiles`), `authenticatedHeaders(...)` (o que o `gateway` envia numa rota autenticada: `X-User-Id`, `X-User-Email`, `X-Tenant-Id`, `X-Account-Type` e `X-User-Profiles` vazio, com `TEST_USER_ID`, `TEST_USER_EMAIL`, `TEST_TENANT_ID` e `TEST_ACCOUNT_TYPE` como padrão; tenant e tipo de conta `null` omitem os cabeçalhos, como numa conta técnica), `profileHeaders(...)` e `toJson(...)`. O serviço testado precisa de `spring.application.name`, que já vem do `application.yaml`. A limpeza do banco fica no `@BeforeEach` de cada serviço.
- **`ProblemResultMatchers.problem(status, type[, detailFragment])`:** verifica `status`, `Content-Type` `application/problem+json`, `type` exato e `detail` preenchido (opcionalmente contendo um trecho).

## Estrutura

- `src/main/java/`: código da auto-configuração e utilitários web compartilhados (`web/`), política de acesso (`access/`), documentação OpenAPI (`openapi/`) e apoio a testes dos serviços (`testing/`).
- `src/main/resources/`: registro de auto-configuração e do `EnvironmentPostProcessor` do Spring Boot.
- `src/test/java/`: testes de auto-configuração, extração de cabeçalhos, política de acesso, OpenAPI, RFC 9457 e precedência de handlers.
- `.github/workflows/`: pipelines de CI (`ci.yml`) e publicação de pacote no GitHub Packages (`release.yml`).

## Uso local

Para compilar, executar os testes e instalar no repositório Maven local (`~/.m2`):

```bash
./mvnw install
```

No Windows (PowerShell):

```powershell
.\mvnw.cmd install
```
