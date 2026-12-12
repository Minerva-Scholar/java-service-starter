# java-service-starter

Biblioteca Spring Boot starter (`org.minervascholar:minerva-service-starter`) compartilhada pelos microsserviços Java do projeto **Minerva-Scholar** (Java 21 LTS, Spring Boot `4.1.3`).

## O que fornece

Auto-configuração ativada automaticamente em aplicações web Servlet (`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`):

- **Contexto de requisição HTTP:** `RequestContext`, `RequestContextExtractor` e `RequestContextArgumentResolver` (injeção direta de `RequestContext` em parâmetros de controllers, além de `requireUserIdAsUuid()` que valida `X-User-Id` e lança `UnauthorizedException`).
- **Autorização declarativa por escopo (`@RequireScope`):** anotação aplicável em métodos ou classes de controllers, validada automaticamente pelo `RequireScopeInterceptor` contra os escopos do `RequestContext` (retornando `403 Forbidden` em RFC 9457 quando algum escopo exigido está ausente).
- **Paginação padronizada (`PageResponse<T>`):** envelope padrão (`content`, `page`, `size`, `totalElements`, `totalPages`) com fábricas `PageResponse.from(Page<T>)` e `PageResponse.from(Page<E>, mapper)` habilitadas opcionalmente quando o serviço utiliza Spring Data (`spring-data-commons` como dependência opcional).
- **Health check padronizado (`HealthResponse`):** envelope comum (`status`, `dependencies`) com constantes `STATUS_UP`, `STATUS_DOWN`, `STATUS_DEGRADED` e fábricas `HealthResponse.up(...)` / `HealthResponse.degraded(...)`.
- **Paginação de entrada (`PageQuery`):** record com `page` (padrão `0`, mínimo `0`) e `size` (padrão `20`, entre `1` e `100`), recebido no controller como `@Valid PageQuery` e convertido com `toPageable(Sort)`.
- **Header `Location` (`Locations`):** `Locations.of(RoomController.class, c -> c.findById(created.id()))` gera o caminho relativo a partir do `@GetMapping` do recurso criado, inclusive quando a criação é aninhada em outro recurso.
- **Normalização de texto de entrada (`TextNormalizer`):** `TextNormalizer.trim(...)` para campos obrigatórios (remove espaços nas pontas e preserva `null`) e `TextNormalizer.trimToNull(...)` para campos opcionais (texto vazio ou em branco vira `null`).
- **Documentação OpenAPI (springdoc-openapi):** ativa apenas com o profile `dev` do Spring. Publica a especificação de cada versão da API em `/<service>/docs/openapi/v<N>` (caminhos `/<service>/v<N>/**`, sem as rotas `/internal/`) e o Swagger UI em `/<service>/docs/swagger-ui`, com o esquema de autenticação Bearer e os escopos de cada `@RequireScope` na descrição da operação e na extensão `x-required-scopes`. O `<service>` vem de `spring.application.name`, e as versões, de `minerva.openapi.api-versions` (padrão `v1`). Cada especificação traz a versão da API em `info.version`. Objetos recebidos como parâmetros de query, como o `PageQuery`, aparecem como parâmetros separados: `page` e `size` são opcionais e trazem os limites e os valores padrão. Sem o profile `dev`, a especificação e o Swagger UI ficam desligados.
- **Observabilidade (OpenTelemetry + MDC):** integra `spring-boot-starter-opentelemetry` (traces, métricas e logs via OTLP) e registra automaticamente `ObservabilityContextFilter`, propagando `X-Request-Id` (`requestId` / `http.request.id`) e `X-User-Id` (`userId` / `enduser.id`, em rotas autenticadas) no MDC e no span OpenTelemetry atual.
- **Tratamento padrão de erros (RFC 9457):** `DefaultProblemExceptionHandler`, `DomainException` (base das exceções de domínio dos serviços, convertida com o próprio `status`, `type`, `title` e `detail`), `DataIntegrityProblemExceptionHandler` (`DataIntegrityViolationException` vira `409 conflict` sem expor a *constraint*; registrado quando há `spring-tx` no classpath), `UnauthorizedException`, `ForbiddenScopeException` e utilitário `ProblemDetails.of(...)` com `ProblemDetail` (`application/problem+json`) para erros de validação, autenticação (`401`), escopo ausente (`403`), argumentos inválidos e falhas inesperadas (sem expor *stacktrace*). Configurado com `@Order(Ordered.HIGHEST_PRECEDENCE + 100)`, permitindo que handlers específicos de domínio com `@Order(Ordered.HIGHEST_PRECEDENCE)` tenham precedência.

Todos os beans são registrados com `@ConditionalOnMissingBean` e podem ser substituídos pelo serviço consumidor.

## Apoio a testes

O pacote `org.minervascholar.starter.testing` é usado apenas nos testes dos serviços. As dependências dele são opcionais no starter e já fazem parte do escopo de teste dos serviços (`spring-boot-starter-test`, `spring-boot-starter-webmvc-test`, `testcontainers-postgresql` e `spring-jdbc`):

- **`AbstractPostgresIntegrationTest`:** base dos testes de integração, com `@SpringBootTest`, `@AutoConfigureMockMvc`, um container `postgres:17-alpine` estático e compartilhado, `mockMvc`, `objectMapper`, `jdbcTemplate`, `gatewayHeaders(...)`, `scopeHeaders(...)` e `toJson(...)`. A limpeza do banco fica no `@BeforeEach` de cada serviço.
- **`ProblemResultMatchers.problem(status, type[, detailFragment])`:** verifica `status`, `Content-Type` `application/problem+json`, `type` exato e `detail` preenchido (opcionalmente contendo um trecho).

## Estrutura

- `src/main/java/`: código da auto-configuração e utilitários web compartilhados (`web/`), documentação OpenAPI (`openapi/`) e apoio a testes dos serviços (`testing/`).
- `src/main/resources/`: registro de auto-configuração e do `EnvironmentPostProcessor` do Spring Boot.
- `src/test/java/`: testes de auto-configuração, extração de cabeçalhos, RFC 9457 e precedência de handlers.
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
