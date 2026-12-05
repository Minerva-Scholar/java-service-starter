# java-service-starter

Biblioteca Spring Boot starter (`org.minervascholar:minerva-service-starter`) compartilhada pelos microsserviços Java do projeto **Minerva-Scholar** (Java 21 LTS, Spring Boot `4.1.3`).

## O que fornece

Auto-configuração ativada automaticamente em aplicações web Servlet (`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`):

- **Contexto de requisição HTTP:** `RequestContext`, `RequestContextExtractor` e `RequestContextArgumentResolver` (injeção direta de `RequestContext` em parâmetros de controllers, além de `requireUserIdAsUuid()` que valida `X-User-Id` e lança `UnauthorizedException`).
- **Autorização declarativa por escopo (`@RequireScope`):** anotação aplicável em métodos ou classes de controllers, validada automaticamente pelo `RequireScopeInterceptor` contra os escopos do `RequestContext` (retornando `403 Forbidden` em RFC 9457 quando algum escopo exigido está ausente).
- **Paginação padronizada (`PageResponse<T>`):** envelope padrão (`content`, `page`, `size`, `totalElements`, `totalPages`) com fábricas `PageResponse.from(Page<T>)` e `PageResponse.from(Page<E>, mapper)` habilitadas opcionalmente quando o serviço utiliza Spring Data (`spring-data-commons` como dependência opcional).
- **Health check padronizado (`HealthResponse`):** envelope comum (`status`, `dependencies`) com constantes `STATUS_UP`, `STATUS_DOWN`, `STATUS_DEGRADED` e fábricas `HealthResponse.up(...)` / `HealthResponse.degraded(...)`.
- **Observabilidade (OpenTelemetry + MDC):** integra `spring-boot-starter-opentelemetry` (traces, métricas e logs via OTLP) e registra automaticamente `ObservabilityContextFilter`, propagando `X-Request-Id` (`requestId` / `http.request.id`) e `X-User-Id` (`userId` / `enduser.id`, em rotas autenticadas) no MDC e no span OpenTelemetry atual.
- **Tratamento padrão de erros (RFC 9457):** `DefaultProblemExceptionHandler`, `UnauthorizedException`, `ForbiddenScopeException` e utilitário `ProblemDetails.of(...)` com `ProblemDetail` (`application/problem+json`) para erros de validação, autenticação (`401`), escopo ausente (`403`), argumentos inválidos e falhas inesperadas (sem expor *stacktrace*). Configurado com `@Order(Ordered.HIGHEST_PRECEDENCE + 100)`, permitindo que handlers específicos de domínio com `@Order(Ordered.HIGHEST_PRECEDENCE)` tenham precedência.

Todos os beans são registrados com `@ConditionalOnMissingBean` e podem ser substituídos pelo serviço consumidor.

## Estrutura

- `src/main/java/`: código da auto-configuração e utilitários web compartilhados.
- `src/main/resources/`: registro de auto-configuração do Spring Boot.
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
