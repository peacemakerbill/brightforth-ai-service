# AI Service: all routes

7 routes, read from the controllers of this service. The same list is in the Postman collection in [`postman/`](../postman/) and, with a request form for each route, in the **All endpoints** tab of the console at `http://localhost:9106/console`.

How to read the tables:

- **Access** says who may call the route. *Public* needs no sign-in. *Signed in* needs a bearer token from the auth service. A role name (for example `ADMIN` or `MODERATOR`) needs a token that carries it. *Internal* is for other Brightforth services and needs the `X-Internal-Api-Key` header.
- **Body** lists the top-level fields of a JSON request. Routes that take a file use `multipart/form-data` and say so.
- A path part in braces, such as `{userId}`, is replaced by an id. A query parameter shows its default in brackets, and optional ones say so.

## Contents

- [Ai](#ai) (5)
- [Health](#health) (1)
- [Privacy](#privacy) (1)

## Ai

| Method | Path | Access | What it does | Body |
|---|---|---|---|---|
| `POST` | `/api/v1/ai/campaign-coach` | signed in | Coach. | `text` |
| `POST` | `/api/v1/ai/chat` | signed in | A conversation. | `messages` |
| `POST` | `/api/v1/ai/scam-check` | signed in | Scam. | `text` |
| `GET` | `/api/v1/ai/status` | signed in | Lets the app say whether the assistant is switched on, without showing anything about the key. |  |
| `POST` | `/api/v1/ai/translate` | signed in | Translate. | `text`, `language` |

## Health

| Method | Path | Access | What it does | Body |
|---|---|---|---|---|
| `GET` | `/health` | public | Health. |  |

## Privacy

| Method | Path | Access | What it does | Body |
|---|---|---|---|---|
| `GET` | `/api/v1/privacy/export` | signed in | Export. |  |
