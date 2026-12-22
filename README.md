# order-dispatch-live-tracking

## Backend foundation

The Spring Boot project is in `order-dispatch-live-tracking/`.

### Local configuration

Configure these Windows user environment variables before starting the app:

- `DB_PASSWORD`: password for the local PostgreSQL user.
- `JWT_SECRET`: Base64-encoded random secret containing at least 32 bytes.
- `EVAL_ACTORS_ENABLED`: set to `true` to expose the evaluation actor fixture endpoint locally. It defaults to `false`.

Restart VS Code or the terminal after changing environment variables. Do not commit secret values.

### Run and test

From the Maven project folder:

```cmd
mvnw.cmd spring-boot:run
```

Run the test suite with:

```cmd
mvnw.cmd test
```

### Authentication currently implemented

`POST /api/eval/actors` is available only when `EVAL_ACTORS_ENABLED=true`. It creates temporary customer, restaurant, and rider identities and returns signed JWTs. Its request includes `riders`, `restaurants`, `customers`, `near` (`lat` and `lng`), and `rider_capacity`.

Order endpoints require a customer JWT in the `Authorization: Bearer <token>` header. Create-order requests use `restaurantId` and `total` in the JSON body, plus an `Idempotency-Key` header. The customer ID comes from the JWT subject rather than from client-provided JSON. Customers can retrieve only orders associated with their token identity.

The evaluation actor identities are currently generated for the response and are not yet persisted as customer, restaurant, or rider records. Persistence and location use will be added with the corresponding domain modules.