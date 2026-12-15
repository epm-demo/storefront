# Storefront

Customer catalog and ordering API. Customers browse folders and products, place and track orders, and request reports. Products, prices and clients arrive from the supply service as events; orders and report requests leave as events. The service never calls other services. Platform rules (events only, outbox, idempotent consumers, API-first) are in the platform repository's CLAUDE.md; the event contract is `docs/events.md` there.

## Structure

Spring Boot, DynamoDB, Redis, Cognito JWT. Root package `com.platform.storefront`:

- `api` - generated-interface controllers and `ApiExceptionHandler` (problem details).
- `service` - business logic by area (`catalog`, `folder`, `client`, `order`, `report`), exceptions, event payloads and the `OutboxWriter`.
- `event` - SQS listener, dispatcher and handlers for incoming events (`ProductChanged`, `ClientChanged`, `OrderAccepted`, `OrderRejected`).
- `event/outbox` - the scheduled publisher that sends outbox items to SNS.
- `ai` - Claude adapter (Anthropic Java SDK) for product placement: prompt, response schema and answer validation.
- `repositories`, `domain` (DynamoDB items), `cache`, `config`, `logging`.

## Rules

- API-first: change `src/main/resources/openapi.yaml` first, generate the interfaces, then implement. Never edit generated code.
- Outbox: events are written to the outbox table in the same operation as the state change. Business code never publishes to SNS directly.
- Idempotent writes: every write that an event or a retry can repeat uses a DynamoDB conditional expression on a natural key or a version (see `ConditionalWrites`). There is no processed-events table.
- AI: each new product is sent to Claude once, behind a port. Tests use a test double. No Anthropic API key in tests or CI; the SDK reads `ANTHROPIC_API_KEY` from the environment.

## Outbox

The outbox publisher scans, publishes and deletes items; two copies may occasionally publish the same item, which is acceptable because every consumer is idempotent. Only an item SNS refuses for its own content (an invalid parameter that is not about the topic) is marked failed; every other error keeps it pending with `attempts` and `nextAttemptAt`, backing off from `storefront.outbox.retry.initial-delay` (5s) doubling to `max-delay` (5m). Items without these attributes count as due.

## Caches

- The folder tree and client-by-subject lookups are local Caffeine caches with no invalidation; they expire by TTL.
- Product pages per folder live in Redis with all price types, are evicted when a product in the folder is written, and fall back to DynamoDB when Redis is unavailable. A failed read, write or eviction logs `PAGE_CACHE_UNAVAILABLE`.
- Stored pages are shared by all callers and filtered per caller after the read, so `CatalogService` reads on through the next stored pages until a page has items or the folder ends. The API never returns an empty page with a `nextCursor`.

## Catalog listing

A product is listed only if it has a price of the default price type; the client's own price type only overrides the amount. An unlisted product is missing from its folder, answers 404 by id, and an order line for it is refused with the 400 `error.bad-request.product-not-listed`.

## AWS failures

The sync DynamoDB, SNS and Cognito clients get connection, socket, attempt and call timeouts and a retry count from `storefront.aws.client` (`STOREFRONT_AWS_*`). A network or timeout failure (an `SdkClientException` that is a call or attempt timeout or has an I/O cause) becomes a 503 Problem in `ApiExceptionHandler`; any other client failure is logged at ERROR and answers the generic 500, and service errors from AWS are not mapped. The SQS async client gets a connection timeout and longer queue attempt and call timeouts because of its long poll. The JWKS fetch uses the same connection and attempt timeouts; when it fails, `KeySourceAwareFailureHandler` hands the `RemoteKeySourceException` to `ApiExceptionHandler` for the same 503, and every other token failure stays a 401.

## DynamoDB tables

Names come from `storefront.dynamodb.tables` (defaults `storefront-<name>`). Local tables are created by `docker/init-storefront.sh` in the platform repository.

- `folders` - hash `pk` (constant `FOLDER`), range `folderId`.
- `products` - hash `productId`; index `by-folder`: hash `browseFolderId`, range `browseName`.
- `clients` - hash `clientId`; index `by-subject`: hash `subjectId`.
- `orders` - hash `clientId`, range `orderId`.
- `outbox` - hash `outboxId`.

## Build and test

- `./gradlew test` - unit tests.
- `./gradlew integrationTest` - integration tests against the local stack.
- `./gradlew liveTest` - tests tagged `live`; real Claude calls, run by hand with `ANTHROPIC_API_KEY` set.
- `./gradlew check` - unit and integration tests plus coverage verification.
