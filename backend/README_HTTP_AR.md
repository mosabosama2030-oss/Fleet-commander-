# HTTP API — FC-API-01 / FC-API-02 (development slice)

**Status: Draft / development only.** This API uses an in-memory FleetService and a configured single-captain bearer token. It is not production authentication and has no persistence.

## Install and run

Requires Node.js >=22.18. From this directory:

```sh
npm install
FC_AUTH_TOKEN='<at-least-32-character-secret>' FC_OWNER_ID='captain-local' npm start
```

The server binds to `0.0.0.0` by default for container compatibility and listens on `PORT` (default `3000`). Set `HOST` to override the bind address. `PORT` must be an integer from 0 to 65535; zero requests an ephemeral port and is intended for tests.

`FC_AUTH_TOKEN` must contain at least 32 characters and `FC_OWNER_ID` must be non-empty. Both are read only from the process environment. The process exits with a startup error if either is missing or invalid. Never commit real credentials.

The executable handles `SIGINT` and `SIGTERM` by closing Fastify gracefully. Tests start a real local HTTP listener on an ephemeral port and close it after the assertion.

## Routes

- `GET /health` public.
- `POST /api/vehicles`, `GET /api/vehicles`.
- `POST /api/shifts`, `GET /api/shifts`, `POST /api/shifts/:id/end`, `POST /api/shifts/:id/cancel`.
- `GET /api/shifts/:id/trips`, `POST /api/trips`, `POST /api/trips/:id/void`.
- `POST /api/shifts/:id/corrections`.

Mutating routes require `Idempotency-Key`. Owner identity is server-configured, not read from the client body. Health labels memory storage explicitly.

## Safety boundary

- Single captain only; not multi-user/multi-tenant production authentication.
- The shared bearer token is development-only, not production login/session authentication.
- Storage is memory-only and is lost on restart.
- No expenses, financial reports, fare calculations, GPS, external AI, database, or migrations.
- DEC-03 remains blocking for financial metrics.
- No hosting account, secrets manager, production settings, or deployment is configured by this change.
