# storefront

Storefront service: customer-facing catalog and ordering.

## API reference

Swagger UI for the current `develop` API: https://epm-demo.github.io/storefront

## Delivery

- Pull requests into `develop`: lint, unit and integration tests, coverage gate, package.
- Merges into `develop`: the same checks, then the container image, the API reference on GitHub Pages and the deployment to the single cloud environment (enabled once the AWS environment is provisioned).
- `main` is reserved for production: the same pipeline runs on every push, and the release is a manual "Run workflow" of Production. It needs a `production` environment with the `AWS_DEPLOY_ROLE_ARN`, `AWS_REGION`, `ECR_REPOSITORY`, `ECS_CLUSTER` and `ECS_SERVICE` variables. In this demo nothing is merged into `main` yet; the path is ready.

## Caching

- The folder tree cache loads once per key.
- Product pages are cached in Redis per folder. The expiry of a folder key is spread by `storefront.cache.product-page-ttl-jitter` (default `0.1`, that is +-10% of `product-page-ttl`, allowed range 0 to 0.5) so keys do not expire together.
- Concurrent misses for the same page share one database read within one running copy of the service.
- There is no lock shared between copies, so with two to four copies at most one load per copy is accepted.
- If Redis is unavailable, the service reads from the database and logs `PAGE_CACHE_UNAVAILABLE`.

## Run locally

1. From your checkout of the platform repository, start the local stack (Moto on `127.0.0.1:5000`, Redis on `127.0.0.1:6379`, PostgreSQL). It also creates the Storefront tables, queue and Cognito pool:

   ```
   docker compose up
   ```

2. Set the id of the local Cognito pool (Moto derives it from the pool settings, so it is not stored in the repository):

   ```
   export STOREFRONT_COGNITO_USER_POOL_ID=<user-pool-id>
   ```

3. Start the service:

   ```
   ./gradlew bootRun --args='--spring.profiles.active=local'
   ```

Outside the `local` profile the service needs `STOREFRONT_JWT_ISSUER_URI` and `STOREFRONT_JWT_JWK_SET_URI`, and accepts only access tokens (`token_use=access`) signed by that issuer.

With the `local` profile, bearer tokens are parsed without signature or issuer validation. This is for local development only. The caller is still resolved by the token subject.

### AWS timeouts

DynamoDB, SNS and Cognito calls are bounded so that an unreachable AWS answers quickly instead of hanging. When one of these calls cannot connect or times out, the API answers 503 with a Problem body. The SQS listener gets its own, longer attempt and call limits because of its long poll.

- `STOREFRONT_AWS_CONNECTION_TIMEOUT` - TCP connect timeout, default `2s`.
- `STOREFRONT_AWS_SOCKET_TIMEOUT` - read timeout on an open connection, default `2s`.
- `STOREFRONT_AWS_API_CALL_ATTEMPT_TIMEOUT` - limit for one attempt, default `2s`.
- `STOREFRONT_AWS_API_CALL_TIMEOUT` - limit for the whole call including retries, default `5s`.
- `STOREFRONT_AWS_MAX_ATTEMPTS` - attempts per call including the first, default `2`.
- `STOREFRONT_AWS_QUEUE_API_CALL_ATTEMPT_TIMEOUT` and `STOREFRONT_AWS_QUEUE_API_CALL_TIMEOUT` - limits for the SQS listener calls, defaults `30s` and `60s`; the attempt limit must stay above the long-poll wait.

Token signing keys (JWKS) are fetched with the same connection timeout and the attempt timeout as the read timeout, and cached for about 5 minutes. If the keys cannot be fetched, the request answers 503 with the same Problem body; an invalid token still answers 401.

### Real AI calls

Product naming and placement calls Claude through the Anthropic API with the official Java SDK, `com.anthropic:anthropic-java`. Without the key the service starts, but model calls fail and the product message is retried by SQS:

- `ANTHROPIC_API_KEY` - Anthropic API key, read by the SDK from the environment. Locally, export it in your shell; on AWS, it is injected from a secret as the same environment variable. Never put it in a file in any repository.
- `STOREFRONT_AI_MODEL` - model id, default `claude-haiku-5-5`. `claude-sonnet-5-5` also works.
- `STOREFRONT_AI_THINKING` - `off` (default) or `adaptive`. With `off`, Haiku gets `thinking: disabled` and Sonnet 5.5 gets `thinking: between_tools`, which is its way to turn thinking off.
- `STOREFRONT_AI_EFFORT` - output effort, default `low`. Keep it at `high` or lower while thinking is `off`.
- `STOREFRONT_AI_MAX_TOKENS` - answer token cap, default `1024`.
- `STOREFRONT_AI_TIMEOUT` - per-call timeout, default `30s`. The SDK does not retry; the service retries once.

Automated tests use an AI test double. Live tests are tagged `live`:

```
ANTHROPIC_API_KEY=... ./gradlew liveTest --rerun-tasks
STOREFRONT_AI_MODEL=claude-sonnet-5-5 ANTHROPIC_API_KEY=... ./gradlew liveTest --rerun-tasks
```

Run them by hand; they are skipped without `ANTHROPIC_API_KEY`, use the AI settings from `application.yaml` and the variables above, print the model, latency, input and output of each call, and are not part of `check` or CI.

## Get a customer token locally

Moto emulates Cognito. Use the user pool id and client id of the local pool; the password must satisfy the pool policy.

```
aws --endpoint-url http://127.0.0.1:5000 cognito-idp admin-set-user-password \
  --user-pool-id <user-pool-id> --username <username> --password '<password>' --permanent

aws --endpoint-url http://127.0.0.1:5000 cognito-idp initiate-auth \
  --client-id <client-id> --auth-flow USER_PASSWORD_AUTH \
  --auth-parameters USERNAME=<username>,PASSWORD='<password>'
```

Send the `AccessToken` from the response (an `IdToken` is rejected outside the `local` profile) as `Authorization: Bearer <token>`. Use dummy AWS credentials (`AWS_ACCESS_KEY_ID=test`, `AWS_SECRET_ACCESS_KEY=test`, `AWS_DEFAULT_REGION=us-east-1`) for the CLI.
