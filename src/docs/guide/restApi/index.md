REST API
========

How OTP's REST API for external clients (scripts, other services) is built, secured and tested. It was worked out in
otp-3135, and the REST API for the data import ([otp-3138](https://one-touch-pipeline.myjetbrains.com/youtrack/issue/otp-3138)) is built on it.

Answers to the questions of otp-3135
------------------------------------

**Which authentication is used for scripts?**
One shared secret, configured in `otp.api.secret`, sent as `Authorization: Bearer <secret>`. No user login, no session,
no certificate. Every client presenting the secret is the same technical identity, `otp-api-client`.
See [Decisions and open questions for otp-3138](#decisions-and-open-questions-for-otp-3138) for the limits of this choice.

**How does the API work together with the existing login and CSRF protection?**
The API has its own Spring Security filter chain for all paths below `/api/`, which is checked before the GUI's chain:

- It is stateless: it never creates or reads an HTTP session. A GUI session cookie does not authenticate an API request
  (answered with 401), and the API secret does not authenticate a GUI page (the GUI still redirects to its login).
- Errors are returned as JSON (401/403) instead of as redirects to the login page.
- CSRF protection is not needed for the API: CSRF abuses credentials that the browser attaches automatically (cookies).
  The API ignores cookies and only accepts the secret in the `Authorization` header, which a browser never sends on its own.
- The GUI's chain is unchanged. Note: it already has Spring Security's CSRF protection disabled (`csrf.disable()`), and the
  class `CustomRequireCsrfProtectionMatcher` is not wired in anywhere. That is independent of the API and was not changed.

**Which role is allowed to use the API?**
A dedicated technical role, `ROLE_API_CLIENT`, held only by the API client authenticated by the secret. OTP user roles
(`ROLE_OPERATOR`, `ROLE_ADMIN`, ...) and project permissions do not apply to the API, since there is no OTP user behind
a request. Every request below `/api/` requires `ROLE_API_CLIENT`; the resource controllers check it again with `@PreAuthorize`.

Implementation: Spring MVC instead of Grails controllers
--------------------------------------------------------

The issue asked how a REST API is implemented *in Grails*. The API is deliberately built with plain Spring MVC
(`@RestController`, Bean Validation, Jackson, `@RestControllerAdvice`), which runs inside the Grails application, because
the team plans to move away from Grails. Almost all of it would work unchanged in a plain Spring Boot application.

An experiment compared it with Grails controllers + `UrlMappings`. The Spring MVC version needs no URL mappings, no Grails
command objects and no `render`, and gives better HTTP semantics (415 for wrong
content types, JSON for every error including unexpected ones). The only Grails-specific piece left are three interceptor
exclusions (see [Grails interceptors](#grails-interceptors)).

Overview
--------

A request below `/api/` passes these layers:

1. **Spring Security, API filter chain** (`SecurityConfiguration#apiSecurityFilterChain`, `@Order(1)`, `securityMatcher(ApiPaths.ALL)`):
   `ApiSecretAuthenticationFilter` checks the bearer secret with `ApiAuthenticationService` and authenticates the request
   as `otp-api-client` with `ROLE_API_CLIENT`. A wrong secret is answered with 401 right away. Every request then needs
   `ROLE_API_CLIENT`; failures are answered as JSON by `ApiErrorResponseHandler`.
2. **Spring MVC**: the `@RestController` of the resource. Grails' own URL mappings are asked first (observed in the
   otp-3135 experiment), but find no handler for `/api/...`, so Spring MVC handles the request.
3. **Service**: business logic and GORM, in a transaction; returns DTOs only.
4. **Errors**: exceptions are answered as JSON by `ApiExceptionHandler`; unknown paths and unsupported methods by
   `ApiFallbackController`.

Code (`src/main/groovy/de/dkfz/tbi/otp/api/`):

| Package    | Classes | Purpose |
|------------|---------|---------|
| `api`      | `ApiPaths` | The path pattern of the API, `/api/**`, used by the filter chain, the fallback and the interceptor exclusions |
| `security` | `ApiAuthenticationService`, `ApiSecretAuthenticationFilter`, `InvalidApiSecretException` | Shared-secret authentication |
| `error`    | `ApiErrorResponseHandler`, `ApiExceptionHandler`, `ApiFallbackController`, `ApiNotFoundException`, `ApiValidationException`, `ApiConflictException` | JSON error responses |
| `dataimport` | `DataImportApiController`, `DataImportResponseDto` (+ `DataImportRequestService` in `grails-app/services`) | Import requests for arbitrary data, `POST /api/v1/data-import/requests`. The body is not bound to a DTO, since its structure depends on the data type; the service validates the raw JSON and all errors are returned as `ApiValidationException` |

The infrastructure (`api`, `security`, `error`) is shared by all resources; each resource gets its own subpackage.

Configuration and calling the API
---------------------------------

Set the secret in the OTP properties file. While it is empty (the default), the API is disabled and every request is
answered with 401 "The OTP REST API is disabled". A secret that is set must be at least 32 characters long and contain no
whitespace, otherwise OTP does not start: the startup check names the property, but never shows its value (this holds for
every property holding a credential, see `OtpProperty.SECRETS`).

```
otp.api.secret=<random value, e.g. from: openssl rand -base64 36>
```

OTP reads the properties file only at startup, so changing the secret needs a restart; all clients then need the new value.

```bash
curl -X POST -H "Authorization: Bearer $OTP_API_SECRET" -H "Content-Type: application/json" -d @import-request.json https://<otp-host>/api/v1/data-import/requests
```

Responses and errors
--------------------

Successful responses are the JSON of the resource's DTO, list endpoints answer with a JSON array of DTOs.
Every error is answered in the format of
[RFC 9457 "Problem Details for HTTP APIs"](https://www.rfc-editor.org/rfc/rfc9457), with the content type
`application/problem+json`. Validation errors add the invalid fields in `errors`:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Validation failed",
  "instance": "/api/v1/samples",
  "errors": [{"field": "name", "code": "NotBlank"}]
}
```

- `type` is always `about:blank`: the kind of error is given by `status`, `title` is the HTTP reason phrase.
- `detail` explains this specific error, `instance` is the path of the request.
- Clients should ignore fields they do not know; new fields may be added.
- The body is built by `ApiErrorResponseHandler.errorBody`. Spring 5.3 has no support for RFC 9457; the map has the same fields
  and defaults as Spring 6's `ProblemDetail`, which can replace it after the upgrade to Grails 7 without changing the responses.

| Status | When | Produced by |
|--------|------|-------------|
| 200 / 201 / 204 | Success; 201 carries a `Location` header (a path, including the context path) | Controller |
| 400 | Request body violates Bean Validation (codes like `NotBlank`, `Size`) | `ApiExceptionHandler` |
| 400 | Business rule or domain constraint violated, e.g. unknown project (`notFound`) or GORM codes like `maxSize.exceeded` | Service throws `ApiValidationException` |
| 400 | Body is not valid JSON ("Malformed JSON request body"), or a path value has the wrong type (e.g. id `abc`) | `ApiExceptionHandler` |
| 401 | No secret, wrong secret, or API disabled; with `WWW-Authenticate: Bearer realm="otp"` | `ApiErrorResponseHandler` |
| 403 | Access denied by `@PreAuthorize` (not reachable today, since there is only one role) | `ApiExceptionHandler` / `ApiErrorResponseHandler` |
| 404 | Resource id does not exist | Controller throws `ApiNotFoundException` |
| 404 | No endpoint for this path and HTTP method (also when the path exists for other methods) | `ApiFallbackController` |
| 409 | Conflicts with existing data, e.g. a unique name is taken | Service throws `ApiConflictException`; a database constraint violation (`DataIntegrityViolationException`) gives a generic 409 without database details |
| 415 | `Content-Type` is not `application/json` | `ApiExceptionHandler` |
| 500 | Unexpected exception; logged, answered without details | `ApiExceptionHandler` |

Adding a resource
-------------------------------------

For a resource `sample`; the data import (`api.dataimport`) is a complete example. Since the structure of its body depends on the
data type, it reads the raw JSON instead of binding a request DTO:

1. **Package** `de.dkfz.tbi.otp.api.sample` in `src/main/groovy`.
2. **Controller**: `@RestController`, `@RequestMapping("/api/v1/samples")`, `@PreAuthorize("hasRole('ROLE_API_CLIENT')")`,
   constructor injection of the service. It only handles HTTP: it calls the service, returns DTOs, and throws
   `ApiNotFoundException` for unknown ids. Name a delete method e.g. `remove` (CodeNarc flags `delete`/`save` calls).
3. **Request DTO** (only for writes): plain Groovy class with Bean Validation annotations from `javax.validation`
   (`@NotBlank`, `@Size`, ...) and **`@JsonIgnoreProperties("metaClass")`**: without it, a client sending `"metaClass"`
   in the body causes a 500, since Jackson would treat the Groovy `setMetaClass` setter as a property.
   The controller parameter is `@Valid @RequestBody`.
4. **Response DTO**: the JSON contract, independent of the domain class. Never return domain objects.
5. **Mapper**: `SampleMapper` with static methods that convert the domain object to the response DTO.
6. **Service**: a Spring `@Service` with `@Transactional` (`grails.gorm.transactions.Transactional`), `readOnly = true`
   for reads. It calls the mapper inside its transaction. See [GORM](#gorm).
7. **Tests**: see [Testing](#testing).

New API paths need no further configuration: they are below `/api/`, so the API filter chain, the fallback and the
interceptor exclusions apply automatically.

GORM
----

- **Domain objects never leave the service.** The service converts them to DTOs with the mapper inside its transaction. The controller
  then never depends on an open Hibernate session to load lazy associations (like `Sample.project`).
- **Avoid N+1 queries** when the DTO reads associations of a list: fetch them in the same query,
  e.g. `Sample.list(sort: "id", fetch: [project: "join"])`.
- **Queries**: services in `src/main` are `@CompileStatic`, so dynamic finders do not compile; use `where` queries or criteria,
  e.g. `Project.where { name == projectName }.get()`.
- **Validation in two layers**: Bean Validation on the request DTO checks the shape of the request (answered with 400 before the
  service is called). The service checks what needs the database: referenced objects exist (`ApiValidationException`, 400),
  domain constraints via `validate()` (`ApiValidationException` with the GORM error codes, 400), and unique constraints
  (`ApiConflictException`, 409). Save with `save(flush: true)`, so database errors happen inside the service.
- **Migrations**: a new domain class needs a Groovy changeset in `migrations/changelogs/<year>/`, registered in
  `migrations/changelog.groovy` (see e.g. `otp-3133.groovy`). Follow the naming of existing changesets:
  primary key `<table>PK`, foreign keys `<table>_<column>_fkey`, indexes as in the domain mapping, single-column unique
  constraints `UC_<TABLE><COLUMN>_COL` (the name the CI schema check expects), timestamps `TIMESTAMP WITH TIME ZONE`.
  OTP applies pending changesets on startup in development and production (`updateOnStart`), and CI checks the changesets against the domain classes
  (`dbmUpdate` + `create-dbm-gorm-diff-without-false-changes.sh`).
  On Apple Silicon, `dbmUpdate` and `dbmGormDiff` fail locally (the Grails console's native `jansi` library has no arm64 build);
  starting OTP against a database applies the changesets as well.
- **`@ManagedEntity`**: master's CodeNarc rule `ManagedEntityAnnotationForEntity` requires it on domain classes; the Grails 7
  upgrade removes the annotation and the rule.

Grails interceptors
-------------------

Grails runs its interceptors for every request, including the Spring MVC controllers of the API. GUI interceptors that need a
logged-in OTP user or redirect to GUI pages must skip the API with `.except(uri: ApiPaths.ALL)`; the API client is no
OTP user, and without the exclusions authenticated API requests fail with 500. Currently: `PrivacyPolicyInterceptor`,
`NoProjectInterceptor`, `ProjectSelectionInterceptor`. `ApiSecurityIntegrationSpec` fails if one of them is missing.
A new GUI interceptor with `matchAll()` must be checked for the same.

Testing
-------

| Test | What it covers |
|------|----------------|
| Controller spec with MockMvc (`DataImportApiControllerSpec`, helper `ApiMockMvcFactory`) | Request mapping, JSON conversion, Bean Validation and error mapping, with the service mocked. No security, no Grails. |
| Request DTO spec (one per request DTO) | Bean Validation rules and that Jackson ignores `metaClass`. |
| Mapper spec (one per mapper) | Mapping of a domain object to the response DTO, with unsaved domain objects. |
| Service integration spec (`DataImportRequestServiceIntegrationSpec`, `@Rollback`) | GORM: persistence, associations, validation, conflicts, against the test database. |
| HTTP integration spec (`ApiSecurityIntegrationSpec`, `DataImportApiControllerIntegrationSpec`) | Real HTTP requests to the running application: the filter chain, authentication, Spring MVC inside Grails, interceptor exclusions, separation from the GUI, and the endpoint end to end. |

**Test data in HTTP integration tests:** the server processes the requests in its own threads and transactions. It only
sees committed data, and what it writes is committed and **not** undone by `@Rollback`. So commit the test data explicitly
and delete it again, e.g.:

```groovy
void setup() {
    project = SessionUtils.withNewTransaction { createProject() }
}

void cleanup() {
    SessionUtils.withNewTransaction {
        // delete what the requests created, then the committed test data, in dependency order
    }
}
```

The secret is set per test with `configService.addOtpProperty(OtpProperty.API_SECRET, ...)` and reset with `configService.clean()`.

```bash
./gradlew test --tests 'de.dkfz.tbi.otp.api.*'
```

```bash
./gradlew integrationTest --tests 'de.dkfz.tbi.otp.api.*'
```

Decisions and open questions for otp-3138
-----------------------------------------

- **Shared secret, not per-client keys.** Simple and sufficient for one trusted client. Limits: all clients share one identity,
  so there is no per-client authorization, no audit of who did what, and no revocation of a single client; rotating the secret
  affects every client. OTP's project permissions cannot be applied. If the data import needs any of this (e.g. a script that may
  only import into certain projects), otp-3138 needs per-client API keys stored in the database (each key with an owner or technical
  identity, roles/projects, expiry and revocation). The filter chain, error handling and controllers stay the same; only
  `ApiAuthenticationService` and the filter change.
- **Project deletion:** a resource that references projects must be added to `DeletionService.deleteProject`, otherwise deleting
  a project that is still referenced fails on the foreign key.
- **`Location` header** is a path relative to the host, since OTP does not evaluate `X-Forwarded-*` headers and an absolute URL
  would carry the wrong scheme and host behind a reverse proxy.
- **Fragile spots of the Spring/Grails coexistence**, observed in the otp-3135 experiment; `ApiSecurityIntegrationSpec` fails if they break:
  - Grails' URL mappings are asked before Spring MVC. A future Grails controller named `ApiController` would take over `/api/**`
    through the generic `/$controller/$action?/$id?` mapping.
  - Grails registers a second Spring MVC request handler adapter without a JSON message converter; Spring's own adapter is
    currently used for the API controllers only because of the bean registration order.
- **API versioning**: paths start with `/api/v1/`. Incompatible changes would get a new version path.
