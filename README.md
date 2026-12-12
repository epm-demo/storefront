# storefront

Storefront service: customer-facing catalog and ordering.

## API reference

Swagger UI for the current `develop` API: https://epm-demo.github.io/storefront

## Delivery

- Pull requests into `develop`: lint, unit and integration tests, coverage gate, package.
- Merges into `develop`: the same checks, then the container image, the API reference on GitHub Pages and the deployment to the single cloud environment (enabled once the AWS environment is provisioned).
- `main` is reserved for production: the same pipeline runs on every push, and the release is a manual "Run workflow" of Production. It needs a `production` environment with the `AWS_DEPLOY_ROLE_ARN`, `AWS_REGION`, `ECR_REPOSITORY`, `ECS_CLUSTER` and `ECS_SERVICE` variables. In this demo nothing is merged into `main` yet; the path is ready.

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
