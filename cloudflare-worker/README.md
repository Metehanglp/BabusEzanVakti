# Ezan Vakti Cloudflare Worker

Backend proxy for the Ezan Vakti Android app. Secrets stay in Cloudflare and must never be placed in the APK or committed to Git.

## Cloudflare secrets

Add these under Worker Settings → Variables and Secrets as **Secret** values in the Production environment:

- `GEMINI_API_KEY`
- `QF_CLIENT_ID`
- `QF_CLIENT_SECRET`

Optional plain-text variable:

- `GEMINI_MODEL`: exact model ID available to the Google AI Studio key. If omitted, the Worker checks the model list and selects an available model supporting `generateContent`.

The Quran Foundation integration uses the Production OAuth host and granular scopes for Quran, translations, and audio. It caches the access token in Worker memory and retries once after a 401.

## Routes

- `GET /health`
- `POST /ai` with JSON: `{"message":"..." ,"history":[{"role":"user","text":"..."},{"role":"model","text":"..."}]}`
- `GET /quran/chapters?language=tr`
- `GET /quran/translations?language=tr`
- `GET /quran/verses?chapter=1&page=1&per_page=50&words=true&language=tr&translations=ID`

The translation ID must be selected from the live `/quran/translations` response. Do not assume a particular publisher's resource ID.

## Deploy from GitHub

Connect this repository in Cloudflare Workers & Pages and set the deployment command to `cd cloudflare-worker && npx wrangler deploy`. The Wrangler configuration is in this directory and points to `src/index.js`.

## Security notes

The API applies basic per-IP in-memory throttling and input limits. This is a lightweight starting guard, not a substitute for a Cloudflare rate-limiting rule or account-level abuse monitoring. Add a Cloudflare rate limiting rule before a public production launch. Do not expose Quran Foundation or Gemini credentials to the Android client.
