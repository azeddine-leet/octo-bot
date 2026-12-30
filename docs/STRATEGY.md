# OctoBot — Product Strategy

*Living document. Owner: the founder. Updated 2026-12-29. Goal: 100K+ users.*

## 1. Direction

**OctoBot is the privacy-first social messenger where the anonymous ask is the door — not the destination.**

- The wedge is **provable anonymity**: the database schema cannot read who asked, CI fails if that ever changes, and the open repo lets anyone audit the claim. "You don't have to take our word for it."
- Messaging is the retention engine; the ask moment is the brand and the acquisition loop.
- **Covenant (never break, written into ToS + repo):** no reveal-who-asked (ever, not even paid), no who-viewed-me, no fake engagement, no data sales on ask content. The refusal is the brand.

## 2. Product shape (founder's vision, v2)

1. **Rooms** — public, interest-based anonymous conversations. An anonymous question starts a public thread anyone can join; comments flow anonymously; rooms are organized by interest tags (books, music, tech, …). The ask becomes a conversation starter, and the public feed becomes a community, not a broadcast. Room creators can **cap membership** (exclusive rooms — scarcity makes them feel like clubs).
2. **Anonymous chats (C2M-style)** — start a DM anonymously; the recipient never learns who you are unless you choose to reveal yourself later. The classic ask → anonymous conversation → optional reveal arc.
3. **Private named DMs** — the existing chat, kept as the trusted retention core. Make it *perfect*.
4. **The classic 1:1 ask inbox** — the original loop, unchanged.

Deep-connection design: rooms seeded by thoughtful AI prompts, a culture of real answers (labeled bots, no fake engagement), and the answerer's persistent username as their reputation.

## 3. AI's three roles (ranked)

1. **The invisible moderator** — ask-time content classification, spam/abuse detection. *Required before seeding; not optional.*
2. **The answer-rate engine** — AI answer drafting for inbox owners ("write my answer"). Attacks our #1 metric (answer rate >70%) directly; no rival has it.
3. **The host** — per-interest daily prompts, room icebreakers, keeping young rooms alive. Solves the empty-room cold start.

Not building: a standalone AI chatbot. AI serves the product's loops, it is not the product.

## 4. Discovery model

**Inputs (two, never a gate):**

1. **Tags — explicit, user-owned.** People choose how they're found. `#tag` search already exists; Clubs are tags at scale. The primary signal.
2. **Geo — implicit, private, soft.** No country picker, no country on profiles, nothing displayed. An approximate region is derived silently at signup, stored privately (never in any view or grant), and used ONLY as a ranking prior: the feed *tends* toward same-country by default, but everyone is findable everywhere via search/tags/clubs. No walls, no labels.

**Surfaces:**
- **Feed** — transparent ranking: recency + answer rate + shared interests + (soft) geo prior, with a "why" chip on every card ("same country · answers fast", "shared interest: books"). Degrades gracefully (country → region → world) with honest labels; never an empty feed.
- **People (Ask tab)** — `#tag` search, an **"Answering now"** rail (activity-based: answered/replied in the last ~30 min or live story — never raw presence), and clubs.
- **Clubs** — interest-first rooms; the club IS the filter.

**Recipient-side opt-in (the anti-gate):** Settings → *"Prefer questions from people near me"* — off by default. The recipient chooses; the platform never imposes. Combined with rate limits, silent blocks, and inbox pause, this handles cross-region friction without gating anyone.

**Ranking philosophy:** transparent, explainable, no ML until scale forces it — and the "why" chips stay even then.

## 6. Growth engine

**The ask-link loop, ignited by micro-creators.** `octobot.me/u/username` is a real web page: ask without the app, claim your own page, every answer becomes a shareable card. Lever = share rate and claim rate, not more features.

- **Ignition (30 days):** "Ask Me Anything" tour — 30 micro-creators, custom pages + story stickers, top answers posted as cards. Founder is creator zero: *"I built an anonymous Q&A app — ask me anything. I structurally cannot see who asked."*
- **Market:** international (Android + web). Morocco is the test market — cheap, Android-heavy, WhatsApp-status-native — not the revenue target.
- **Monetization (post-PMF):** self-expression and utility only — cosmetics, themes, profile upgrades, supporter badge, and an **AI premium tier**: image generation (room covers, story art, avatar art) and AI write-polish. **AI answer drafting stays FREE** — it feeds the answer-rate metric; we never paywall the loop. Never charge for identity, reach, or data.

## 7. Build order (next 6–8 weeks)

1. **Public ask web page** (`octobot.me/u/you`) — the loop's missing half; covers iOS friends pre-native-iOS
2. **Push notifications + deep links** — "your question got answered" is the reward loop
3. **Rooms v1** — interest-based public anonymous threads (comments = the public chat)
4. **Anonymous DM mode** — C2M-style, with optional reveal
5. **Answer cards** (9:16 shareable images)
6. **Safety pre-conditions** (before ANY seeding): 17+ positioning, ask-time content filter, report→auto-hide <1h, public safety page, device/IP limits
7. **AI premium tier** (post-PMF gates): image generation + write-polish; answer drafting stays free

**Deferred:** native iOS, follows, discover (as a separate surface), paid ads, cash referrals.

## 8. Gates (when do we scale?)

Hand-recruit **100 activated users** first. Then, before spending on growth:

- Answer rate >70% without the founder answering personally
- ≥35% of new users ask or share their page within 24h
- D7 ≥10%, D30 ≥7% for users answered within 48h
- k ≥0.3; ≥30% of new users from user links

If answer rate <60% or D7 <10%: **stop seeding — the bucket leaks.** 100K is a 12–18 month compounding goal.

## 9. Risks & counter-moves

- **Copycats** — schema is copyable; the trust record isn't. Publish the audit, the CI badge, the covenant.
- **Platform policy (anonymous apps)** — lead with "accountable anonymity" (email auth, server-side limits, reports, operator attribution for enforcement). 17+ positioning. Safety-by-design dossier for stores.
- **"Anonymous = toxic"** — design against it (per-recipient rate limits, silent block drops, no anonymous broadcast without rooms moderation) and publish a transparency report.
- **Retention cliff (NGL's fate)** — gate creator launches on cohort D7 + answer rate; cap incoming asks per creator; promise "first answer in 24h."
