# storefront

Storefront service: customer-facing catalog and ordering.

## API reference

Swagger UI for the current `develop` API: https://epm-demo.github.io/storefront

## Run locally

1. From your checkout of the platform repository, start the local stack (Moto on `127.0.0.1:5000`, Redis on `127.0.0.1:6379`, PostgreSQL). It also creates the Storefront tables, queue and Cognito pool:

   ```
   docker compose up
   ```

2. Start the service:

   ```
   ./gradlew bootRun --args='--spring.profiles.active=local'
   ```

With the `local` profile, bearer tokens are parsed without signature or issuer validation. This is for local development only. The caller is still resolved by the token subject.

### Real AI calls

Without these variables the service starts, but calls to Vertex AI are not possible:

- `GOOGLE_APPLICATION_CREDENTIALS` - path to a service account key file. Keep the file outside every repository.
- `STOREFRONT_VERTEX_PROJECT_ID` - `<project-id>` of your Google Cloud project.
- `STOREFRONT_VERTEX_LOCATION` - Vertex AI location, default `global`.

Automated tests use an AI test double. Live tests are tagged `live`:

```
./gradlew liveTest
```

Run it by hand; it is not part of `check` or CI.

## Get a customer token locally

Moto emulates Cognito. Use the user pool id and client id of the local pool; the password must satisfy the pool policy.

```
aws --endpoint-url http://127.0.0.1:5000 cognito-idp admin-set-user-password \
  --user-pool-id <user-pool-id> --username <username> --password '<password>' --permanent

aws --endpoint-url http://127.0.0.1:5000 cognito-idp initiate-auth \
  --client-id <client-id> --auth-flow USER_PASSWORD_AUTH \
  --auth-parameters USERNAME=<username>,PASSWORD='<password>'
```

Send the `IdToken` or `AccessToken` from the response as `Authorization: Bearer <token>`. Use dummy AWS credentials (`AWS_ACCESS_KEY_ID=test`, `AWS_SECRET_ACCESS_KEY=test`, `AWS_DEFAULT_REGION=us-east-1`) for the CLI.
