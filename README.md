<img src="docs/assets/banner.svg" width="100%" alt="Brightforth AI Service">

# <img src="docs/assets/icons/target.svg" width="28" height="28" alt="">&nbsp;Brightforth AI Service

[![CI](https://github.com/peacemakerbill/brightforth-ai-service/actions/workflows/ci.yml/badge.svg)](https://github.com/peacemakerbill/brightforth-ai-service/actions/workflows/ci.yml) ![Java 21](https://img.shields.io/badge/Java-21-FF5A36?labelColor=101014) ![Spring Boot 4.2](https://img.shields.io/badge/Spring%20Boot-4.2-1F7A4D?labelColor=101014) ![MongoDB database](https://img.shields.io/badge/MongoDB-database-1F7A4D?labelColor=101014) ![Port 9106](https://img.shields.io/badge/Port-9106-4B4B57?labelColor=101014)

The assistant behind Brightforth AI: saved chats, documents, charts, email drafts, scheduled statements and voice, on top of a language model. It is advisory only: nothing here can move money, approve KYC or ban anyone.

It works with the Anthropic API, the OpenAI API, or any server that speaks the OpenAI chat completions format, including a local Ollama.

Java 21, Spring Boot 4.2, MongoDB. Runs on port `9106`.

## <img src="docs/assets/icons/bolt.svg" width="22" height="22" alt="">&nbsp;Contents

- [What it does](#what-it-does)
- [How it works](#how-it-works)
- [Getting started](#getting-started)
- [Configuration](#configuration)
- [API](#api)
- [The console and Postman](#the-console-and-postman)
- [Project layout](#project-layout)
- [Testing](#testing)
- [Deployment](#deployment)
- [Troubleshooting](#troubleshooting)

## <img src="docs/assets/icons/target.svg" width="22" height="22" alt="">&nbsp;What it does

<img src="docs/assets/flow.svg" width="100%" alt="How the AI Service works">

- Chats that are saved, searched, renamed, pinned and deleted, with answers that appear as they are written and can be stopped
- Reads the person's own records, within the privacy switches they set
- Makes PDF, Word, Excel and CSV documents with themes, charts and the person's logo
- Drafts emails and emails wallet statements on a weekly or monthly schedule
- Personal settings: tone, length, language, instructions and memory
- Optional voice typing, reading aloud and web search
- Campaign coach, translation and scam screening

<img src="docs/assets/divider.svg" width="100%" alt="">

## <img src="docs/assets/icons/map.svg" width="22" height="22" alt="">&nbsp;How it works

The service checks who is asking, applies a limit, and passes the conversation to a language model. The model can call tools that read records, make files and offer buttons. Chats, settings, files (for seven days) and schedules are kept in this service's database. Answers are advice for people to weigh, never decisions.

<img src="docs/assets/seq-ai.svg" width="100%" alt="Sequence: campaign coach, translate and scam check">

| Route | The person sends | The person gets |
|---|---|---|
| `/api/v1/ai/campaign-coach` | A draft campaign | Feedback on the draft |
| `/api/v1/ai/translate` | Text and a language | The translation |
| `/api/v1/ai/scam-check` | Text to check | A risk level and the warning signs |

### What the chat can do

The app sends a message to `/api/v1/ai/chats/send` and then asks `/api/v1/ai/runs/{id}` for the answer as it grows. The model reads the signed-in person's records from the other services with their token, so it sees only what they can see. Fields that look secret are removed first, and each group of records has its own privacy switch. Messages and calls are off until the person switches them on. It cannot move money, post or change settings: a button opens the right screen of the app and the person completes it there. What it reads is sent to the AI provider you configure.

A message can carry up to five attachments. Pictures and PDFs are sent to the provider as they are, and Word, Excel and text files as their words. Pictures need a model that can see, and PDFs need the `anthropic` provider.

PDF files use the built-in fonts, which cover Latin letters. Word and Excel files keep every script.

### Choosing a model

Set `AI_PROVIDER` to `anthropic`, or to `openai` for OpenAI and any compatible server such as Ollama, and name the model in `AI_MODEL`. Changing provider needs no code change. Without `AI_API_KEY` the endpoints return `503`. The getting started section has the exact values.

## <img src="docs/assets/icons/rocket.svg" width="22" height="22" alt="">&nbsp;Getting started

To run the whole platform at once, start with the [root repository](https://github.com/peacemakerbill/brightforth). The steps below run this service by itself.

### 1. Install the requirements

- JDK 21 (`java -version` should say 21)
- MongoDB 7 or 8, as a replica set
- Git

Maven is not needed. The wrapper (`./mvnw`) downloads it.

### 2. Start MongoDB

Brightforth needs MongoDB running as a replica set (a single node is fine). If you do not have one, Docker is the quickest way:

```bash
docker run -d --name brightforth-mongo -p 27017:27017 -v brightforth-mongo:/data/db mongo:8 --replSet rs0
sleep 5
docker exec brightforth-mongo mongosh --quiet --eval 'rs.initiate()'
```

If you already run `mongod` yourself, add `replication: { replSetName: rs0 }` to `/etc/mongod.conf`, restart it and run `mongosh --eval 'rs.initiate()'` once.

### 3. Create the keys

```bash
git clone https://github.com/peacemakerbill/brightforth-ai-service.git
cd brightforth-ai-service
cp .env.example .env
```

Copy `JWT_PUBLIC_KEY` and `INTERNAL_API_KEY` from the auth service's `.env`. They must be identical. If you have not created them yet, the commands are in the [auth service setup](https://github.com/peacemakerbill/brightforth-auth-service#3-create-the-keys).

### 4. Point it at your database

In `.env`, set `JWT_PUBLIC_KEY` and `INTERNAL_API_KEY` as above. `MONGODB_URI` already points at the MongoDB from step 2:

```
MONGODB_URI=mongodb://localhost:27017/brightforth_ai?replicaSet=rs0&directConnection=true
```

Pick a provider in `.env`:

```bash
# Anthropic
AI_PROVIDER=anthropic
AI_API_KEY=your-key
AI_MODEL=claude-sonnet-5-5

# Or a local model with Ollama (any non-empty key)
AI_PROVIDER=openai
AI_API_KEY=ollama
AI_MODEL=llama3.1
AI_BASE_URL=http://localhost:11434/v1
```

### 5. Run it

```bash
./mvnw spring-boot:run
```

On Windows use `mvnw.cmd spring-boot:run`. Check that it is up:

```bash
curl http://localhost:9106/health
```

Then open **http://localhost:9106/console** to try the API from the browser. The same page is also served on its own at **http://localhost:9206** by `./dev.sh start` (Python's `http.server` on the console folder).

## <img src="docs/assets/icons/sliders.svg" width="22" height="22" alt="">&nbsp;Configuration

Settings are read from environment variables, or from `.env` in the project root. `.env` is git-ignored.

| Variable | Required | Default | Description |
|---|---|---|---|
| `MONGODB_URI` | yes | `mongodb://localhost:27017/brightforth_ai?replicaSet=rs0&directConnection=true` | MongoDB connection string. Must be a replica set |
| `JWT_PUBLIC_KEY` | yes |  | RSA public key that verifies tokens. Base64 DER. Same value in all six services |
| `INTERNAL_API_KEY` | yes |  | Key for service-to-service calls. At least 32 characters. Same value in all six services |
| `SERVER_PORT` | no | `9106` | HTTP port |
| `ALLOWED_ORIGINS` | production | `http://localhost:*,http://127.0.0.1:*` | Origins allowed by CORS, comma separated |
| `CONSOLE_ENABLED` | no | `true` | Serves the test console at `/console`. **Set to `false` in production** |
| `AUTH_SERVICE_URL` | production | `http://localhost:9101` | Base URL of the auth service, polled for logged-out sessions |
| `AI_PROVIDER` | no | `anthropic` | `anthropic`, or `openai` for OpenAI and compatible APIs |
| `AI_API_KEY` | yes |  | Provider API key. Without it, endpoints return `503` |
| `AI_MODEL` | no | `claude-sonnet-5-5` | Model name as your provider spells it |
| `AI_BASE_URL` | no |  | Override the API base URL, for example `http://localhost:11434/v1` for Ollama |
| `AI_MESSAGES_PER_MINUTE` | no | `12` | Requests allowed per user per minute |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` | for email | port `587` | SMTP account, the same as the auth service |
| `AI_WEB_SEARCH` | no | `false` | Web search, `anthropic` only. The provider charges per search |
| `AI_REPORT_TIME_ZONE` | no | `Africa/Nairobi` | When scheduled statements are sent |
| `SPEECH_API_KEY` | no |  | Switches on voice typing and reading aloud |
| `SPEECH_BASE_URL`, `SPEECH_MODEL`, `SPEECH_TTS_MODEL`, `SPEECH_VOICE` | no | OpenAI | The speech service and models |
| `SOCIAL_SERVICE_URL`, `MESSENGER_SERVICE_URL`, `FUNDING_SERVICE_URL`, `WALLET_SERVICE_URL` | production | local ports | Where the assistant reads the person's records |

## <img src="docs/assets/icons/route.svg" width="22" height="22" alt="">&nbsp;API

All `/api/v1` endpoints expect `Authorization: Bearer <access token>` unless they are part of signing in. `/internal` endpoints are for other Brightforth services and must not be exposed to the internet.

The endpoints you will use most:

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/v1/ai/campaign-coach` | Feedback on a campaign draft |
| `POST` | `/api/v1/ai/translate` | Translate text |
| `POST` | `/api/v1/ai/scam-check` | Risk level and warning signs |
| `POST` | `/api/v1/ai/chats/send` | Send a message and start the answer |
| `GET` | `/api/v1/ai/runs/{id}` | The answer so far |
| `POST` | `/api/v1/ai/runs/{id}/stop` | Stop it |
| `GET` | `/api/v1/ai/chats?q=` | Saved chats, searched |
| `GET`, `PUT`, `DELETE` | `/api/v1/ai/chats/{id}` | Read, rename, pin or delete one |
| `GET`, `PUT` | `/api/v1/ai/settings` | The person's choices |
| `GET`, `POST`, `DELETE` | `/api/v1/ai/schedules` | Scheduled statements |
| `POST` | `/api/v1/ai/speech/words`, `/speech/aloud` | Voice typing and reading aloud |
| `GET` | `/api/v1/ai/themes` | Document themes |
| `GET` | `/api/v1/ai/files` | The person's documents from the last seven days |
| `GET` | `/api/v1/ai/files/{id}` | Download one |
| `POST` | `/api/v1/ai/uploads?name=` | Attach a file, sent as the request body: picture (5 MB), PDF, Word or Excel (10 MB), text or CSV (2 MB) |
| `POST` | `/api/v1/ai/files/{id}/restyle` | The same content in another theme or format |
| `POST` | `/api/v1/ai/emails` | Send an email the person has reviewed, with their documents |

All routes are in [docs/api.md](docs/api.md), with who may call each one and the fields of its request body. Each can also be tried from the **All endpoints** tab of the [console](#the-console-and-postman), and a Postman collection with a request for every route is in [`postman/`](postman/).

## <img src="docs/assets/icons/monitor.svg" width="22" height="22" alt="">&nbsp;The console and Postman

There are two ways to try this service without the app.

### The console

The console is a small web page that talks to the service the way the app does. `./dev.sh start` serves it on its own at **http://localhost:9206**, and the service serves the same files at **http://localhost:9106/console** unless `CONSOLE_ENABLED=false`. It is for development only. Do not publish it.

**Signing in and signing up.** Every step is its own page with its own address, the same steps as the app: sign in (`#/signin`), create account in two steps (`#/signup`, then `#/signup/details`), check your email (`#/sent`), forgot password (`#/forgot`), set a new password with the 6 digit code (`#/reset`), resend the activation link (`#/resend`) and the second step for accounts that use an authenticator app, an OTP or a prompt (`#/verify`). The sign in page also offers a passkey. Google, GitHub and Facebook appear under sign in and under create account with their own logos, which follow the light or dark look. A provider works when its client ID and secret are in the auth service `.env` and the administrator has switched it on. Until then pressing it explains what is missing. Signing in with a provider for the first time creates the account, so it is also the way to sign up. If the auth service on port 9101 is not running, the page says so.

**Appearance.** The palette button in the top bar opens the same choices as the app: light, dark or the device setting, four styles (Gallery, Ledger, Stream and Network, each with a light and a dark version), eight fonts and four text sizes. The change applies at once and is remembered by the browser for that console's address, so each console on its own port keeps its own choice. Fonts are loaded from Google Fonts when chosen; without a connection a system font is used.

**Tabs.** Campaign coach, Translate, Scam check, Chat and Status.

**All endpoints.** The last tab, under the Developer heading, lists every route of this service, grouped by area and searchable. Each route shows who may call it, then a form with its path values, query parameters, a sample JSON body or a file picker, and a Send button. The answer appears under the form and in the traffic panel on the right. Deleting and money-moving routes ask first. Routes that need the internal API key have a field for it. Nothing is saved in the page; the list is generated from the controllers when the console is built.

### Postman

[`postman/Brightforth-AI.postman_collection.json`](postman/Brightforth-AI.postman_collection.json) holds a request for every route of the service, in folders that follow the paths. Import it, then:

1. Open the collection variables. Set `email` and `password` to an account that exists. `baseUrl` is `http://localhost:9106` and `authUrl` is `http://localhost:9101`.
2. Run **Login (run this first)**. Its test script stores `token` and `userId` for the other requests.
3. Call anything. A request's description says who may call it. Admin requests need an account with that role.

Path values such as `{{postId}}` are collection variables too: fill them in from earlier answers. Keep `internalApiKey` in your own copy of the collection and never commit it.

## <img src="docs/assets/icons/folder.svg" width="22" height="22" alt="">&nbsp;Project layout

```text
src/main/java/com/brightforth/ai/
├── controllers/     HTTP endpoints
├── services/        business logic
├── models/          MongoDB documents, with enums in models/enums/
├── repositories/    database access
├── dto/             request and response types
├── clients/         calls to other services
├── config/          Spring configuration
├── security/        token checks and access rules
├── exceptions/      error types and handlers
├── events/          application events
└── utils/           stateless helpers
```

A package appears only when the service has something to put in it.

- Text sent to these endpoints is forwarded to the provider you configure. Choose one whose data terms suit your users.
- The rate limiter is in memory, so each instance counts separately.

## <img src="docs/assets/icons/flask.svg" width="22" height="22" alt="">&nbsp;Testing

```bash
./mvnw verify
```

This is the same command CI runs on every push and pull request. This service has no automated tests yet, so the build verifies compilation and packaging.

## <img src="docs/assets/icons/cloud.svg" width="22" height="22" alt="">&nbsp;Deployment

### Docker

```bash
docker build -t brightforth-ai-service .
cp deploy/env/production.env.example production.env   # fill this in, do not commit it
docker run -d --name brightforth-ai-service --restart unless-stopped \
  --env-file production.env -p 127.0.0.1:9106:9106 brightforth-ai-service
```

The port is bound to `127.0.0.1` on purpose. Put a reverse proxy with TLS in front of it. The [root repository](https://github.com/peacemakerbill/brightforth#deploying-to-a-server) has a complete walkthrough for running all services on one server.

### Hosting platforms

Starting configurations are included. They have not all been exercised against the live platforms, so read them before you rely on them.

| Platform | File | Command or step |
|---|---|---|
| Render | [`deploy/render.yaml`](deploy/render.yaml) | New Blueprint, with blueprint path `deploy/render.yaml` |
| Fly.io | [`deploy/fly.toml`](deploy/fly.toml) | `fly deploy -c deploy/fly.toml` |
| Railway | [`deploy/railway.json`](deploy/railway.json) | Set the config file path to `deploy/railway.json` |
| Coolify or a VPS | [`deploy/docker-compose.coolify.yml`](deploy/docker-compose.coolify.yml) | Fill in `deploy/env/production.env`, then `docker compose -f deploy/docker-compose.coolify.yml up -d --build` |

### Before going live

- [ ] New keys and secrets, none reused from development
- [ ] `ALLOWED_ORIGINS` set to your real frontend address
- [ ] `CONSOLE_ENABLED=false`
- [ ] `/internal/**` blocked at the proxy
- [ ] MongoDB has authentication enabled and is backed up

## <img src="docs/assets/icons/bug.svg" width="22" height="22" alt="">&nbsp;Troubleshooting

| Problem | What to check |
|---|---|
| `503 AI is not configured` | `AI_API_KEY` is empty |
| `502` or an error in the chat | The AI log records the provider's status and reason. Check the key, model name, credit and `AI_BASE_URL` |
| `401` on every request | The token has expired, or `JWT_PUBLIC_KEY` does not match the key pair the auth service signs with |
| CORS error in the browser | Add the frontend origin to `ALLOWED_ORIGINS` and restart |
| Port 9106 already in use | Find the process with `lsof -i :9106`, or set `SERVER_PORT` |

## <img src="docs/assets/icons/link.svg" width="22" height="22" alt="">&nbsp;Other repositories

| Repository | Contents |
|---|---|
| [brightforth](https://github.com/peacemakerbill/brightforth) | Start here: architecture, local setup, production deployment |
| [brightforth-auth-service](https://github.com/peacemakerbill/brightforth-auth-service) | Accounts, sign-in, 2FA, passkeys, KYC, roles |
| [brightforth-social-service](https://github.com/peacemakerbill/brightforth-social-service) | Profiles, feed, follows, reviews, reports |
| [brightforth-messenger-service](https://github.com/peacemakerbill/brightforth-messenger-service) | Chats, groups, statuses, files, voice and video calls |
| [brightforth-funding-service](https://github.com/peacemakerbill/brightforth-funding-service) | Campaigns, contributions, milestone releases, refunds |
| [brightforth-wallet-service](https://github.com/peacemakerbill/brightforth-wallet-service) | Double-entry ledger, M-Pesa deposits, withdrawals |
| **brightforth-ai-service** (this repository) | The assistant: chats, documents, reports, translation |
| [brightforth-flutter-frontend](https://github.com/peacemakerbill/brightforth-flutter-frontend) | The app, for web, Android, iOS and desktop |

---

Built in Nairobi by [Bill Graham Peacemaker](https://github.com/peacemakerbill).
