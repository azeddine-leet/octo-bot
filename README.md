# OctoBot 🐙

A clean-room, anonymous Q&A app in the spirit of Connected2.me — built from scratch in
Kotlin + Jetpack Compose. Backend: Supabase (Postgres + Auth + Edge Functions). The UI
only depends on a `Repository` interface, so it also runs fully offline against a local
demo backend (`LocalRepository`) for UI development.

## Features

- **Onboarding** — create a profile: username, display name, emoji avatar, color, bio (live preview)
- **Feed** — all answered Q&As from you and the community, with likes
- **Ask** — send anonymous questions to anyone (demo bots answer back after a few seconds)
- **Search** — people search matches name, username, and interest **tags** (`#tag` filters by tag)
- **Interest tags** — up to 15 per profile, shown as chips on profiles and in the people list
- **Stories** — a 24h status on your profile: ring around your avatar, tap to read; others can like it or reply with an anonymous message
- **Inbox** — questions waiting for your answer, plus your answered history
- **Profile** — avatar, bio, tags, story, share link (`octobot.me/u/you`), stats, edit profile

Anonymity is structural: questions store the asker for integrity but no role can ever read
`asker_id` — the receiver never learns who asked. RLS scopes the inbox to the recipient.

## Privacy model (honest version)

- **What "anonymous" means:** askers are unlinkable to *users* — recipients and other users
  can never see who asked. The **operator** (project owner, with the service role) *can*
  attribute auth IDs for enforcement (blocks, quotas, suspensions) — absolute
  operator-blind anonymity is incompatible with per-user safety controls.
- **Enforced server-side:** blocking (either direction silently drops inbound questions),
  inbox pause, and rate limits (15 questions/hour/asker, 2/day per recipient, 50 pending
  inbox cap) all live in Postgres triggers — not in the client.
- **Reports:** stored insert-only, never readable by users; reporter identity is never
  revealed. Triaged via the Supabase dashboard (service role).
- **Verification:** `scripts/anonymity_check.py` asserts on every CI run that the
  authenticated role cannot SELECT `asker_id`, that no view exposes it, and that reports
  are not user-readable.

## Backend (Supabase)

- **Auth** — email/password sign-up; each profile is addressed only by username. Emails live in
  `auth.users` and are never exposed through the public schema.
- **Database** — `profiles` (public fields only), `questions` (asker identity is write-only:
  no role is ever granted SELECT on `asker_id`; reads go through `feed_questions` /
  `inbox_questions` views), `likes` (counter kept in sync by trigger). Row Level Security:
  inbox readable only by the recipient, answers editable only by the recipient, profiles
  readable by everyone signed in.
- **Edge Function `bot-answer`** — Deno cron (every minute) answers questions to demo bot
  profiles after ~15s, replacing the old local canned replies. A DB trigger seeds two welcome
  questions for every new profile.

### Schema & deploys

```sh
npx supabase@latest db push            # apply supabase/migrations to the linked project
npx supabase@latest functions deploy bot-answer --no-verify-jwt
```

The app reads `SUPABASE_URL` and `SUPABASE_ANON_KEY` from `local.properties` (gitignored).

## Install on your phone 📱

Every push to `main` auto-builds and publishes a signed APK via GitHub Actions:

- **Page:** <https://azeddine-leet.github.io/octo-bot/> — open on the phone, tap Download, install
- **Releases:** <https://github.com/azeddine-leet/octo-bot/releases> — grab `octobot.apk` from the `latest` release

All builds (local + CI) share one signing key, so updates install in place over the previous
version and your account stays signed in. First time only: allow your browser to install
unknown apps (Settings → Apps → browser → Install unknown apps).

## Build & run

```sh
./gradlew :app:assembleDebug          # needs JDK 17-21 (see gradle.properties)
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.octobot.app/.MainActivity
```

- minSdk 26, targetSdk 34, compileSdk 35
- Kotlin 2.4 · Compose (Material 3) · Navigation Compose · AGP 8.7.3 · supabase-kt 3.9.0
