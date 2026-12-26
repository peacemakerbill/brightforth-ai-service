# AI Service: all routes

25 routes, read from the controllers of this service. The same list is in the Postman collection in [`postman/`](../postman/) and, with a request form for each route, in the **All endpoints** tab of the console at `http://localhost:9106/console`.

How to read the tables:

- **Access** says who may call the route. *Public* needs no sign-in. *Signed in* needs a bearer token from the auth service. A role name (for example `ADMIN` or `MODERATOR`) needs a token that carries it. *Internal* is for other Brightforth services and needs the `X-Internal-Api-Key` header.
- **Body** lists the top-level fields of a JSON request. Routes that take a file use `multipart/form-data` and say so.
- A path part in braces, such as `{userId}`, is replaced by an id. A query parameter shows its default in brackets, and optional ones say so.

## Contents

- [Ai](#ai) (5)
- [Chat](#chat) (9)
- [Settings](#settings) (7)
- [Voice](#voice) (2)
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

## Chat

| Method | Path | Access | What it does | Body |
|---|---|---|---|---|
| `GET` | `/api/v1/ai/chats?q=` | signed in | Saved chats, optionally searched. |  |
| `GET` | `/api/v1/ai/chats/{id}` | signed in | One chat with its messages. |  |
| `PUT` | `/api/v1/ai/chats/{id}` | signed in | Rename or pin a chat. | `title`, `pinned` |
| `DELETE` | `/api/v1/ai/chats/{id}` | signed in | Delete one chat. |  |
| `DELETE` | `/api/v1/ai/chats` | signed in | Delete every saved chat. |  |
| `POST` | `/api/v1/ai/chats/{id}/rating` | signed in | Thumbs up or down. | `index`, `rating` |
| `POST` | `/api/v1/ai/chats/send` | signed in | Send a message and start the answer. | `text` |
| `GET` | `/api/v1/ai/runs/{id}` | signed in | The answer as it grows. |  |
| `POST` | `/api/v1/ai/runs/{id}/stop` | signed in | Stop writing. |  |

## Settings

| Method | Path | Access | What it does | Body |
|---|---|---|---|---|
| `GET` | `/api/v1/ai/settings` | signed in | The person's choices. |  |
| `PUT` | `/api/v1/ai/settings` | signed in | Change the fields sent. | `tone` |
| `POST` | `/api/v1/ai/logo` | signed in | A picture for documents, sent as the body. |  |
| `DELETE` | `/api/v1/ai/logo` | signed in | Remove the logo. |  |
| `GET` | `/api/v1/ai/schedules` | signed in | Statements emailed on a schedule. |  |
| `POST` | `/api/v1/ai/schedules` | signed in | Weekly or monthly, to your own email. | `period`, `format` |
| `DELETE` | `/api/v1/ai/schedules/{id}` | signed in | Stop one. |  |

## Voice

| Method | Path | Access | What it does | Body |
|---|---|---|---|---|
| `POST` | `/api/v1/ai/speech/words` | signed in | A WAV recording, sent as the body. |  |
| `POST` | `/api/v1/ai/speech/aloud` | signed in | Text to MP3. | `text` |

## Health

| Method | Path | Access | What it does | Body |
|---|---|---|---|---|
| `GET` | `/health` | public | Health. |  |

## Privacy

| Method | Path | Access | What it does | Body |
|---|---|---|---|---|
| `GET` | `/api/v1/privacy/export` | signed in | Export. |  |
