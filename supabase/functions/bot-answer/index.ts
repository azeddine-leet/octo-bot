// OctoBot bot-answer Edge Function.
// Server-side replacement for the local "demo bots" logic: every minute it
// finds questions to bot profiles that have been waiting >15s and answers
// them with a canned reply. Authenticates with the service role key.
//
// Deploy with: supabase functions deploy bot-answer --no-verify-jwt
// (required so the platform scheduler can invoke the cron handler).

import { createClient } from "npm:@supabase/supabase-js@2";

const CANNED_REPLIES = [
  "Honestly? Great question. My short take: always carry snacks.",
  "Hmm, it depends — but usually yes. And by yes I mean definitely maybe.",
  "I've thought about this a lot. The short answer is yes; the long one needs snacks and 40 minutes.",
  "Plot twist: the real answer was the friends we made along the way. Kidding. Mostly.",
  "I'm going with a solid 7/10 on that, plus a bonus point for asking nicely.",
  "Ooh, spicy. My answer: absolutely, but only on Tuesdays.",
  "Let me think… yes. No wait. Yes. Final answer. ✨",
  "That's a deep one. My take: do the thing, apologize later if needed.",
];

const ANSWER_DELAY_MS = 15_000; // bots "think" before answering

Deno.cron("bot-answer", "*/1 * * * *", async () => {
  const supabase = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  );

  const { data: bots, error: botsError } = await supabase
    .from("profiles")
    .select("id")
    .eq("is_bot", true);

  if (botsError) {
    console.error("bot-answer: failed to load bot profiles", botsError);
    return;
  }
  if (!bots?.length) {
    console.log("bot-answer: no bot profiles yet");
    return;
  }

  const cutoff = new Date(Date.now() - ANSWER_DELAY_MS).toISOString();
  const { data: pending, error: pendingError } = await supabase
    .from("questions")
    .select("id")
    .in(
      "to_user_id",
      bots.map((b) => b.id),
    )
    .is("answered_at", null)
    .lt("asked_at", cutoff)
    .order("asked_at", { ascending: true })
    .limit(20);

  if (pendingError) {
    console.error("bot-answer: failed to load pending questions", pendingError);
    return;
  }

  // Housekeeping: drop expired stories (invisible via RLS, deleted here so
  // the table doesn't accumulate dead rows).
  const { error: storyCleanupError } = await supabase
    .from("stories")
    .delete()
    .lt("created_at", new Date(Date.now() - 24 * 60 * 60 * 1000).toISOString());
  if (storyCleanupError) {
    console.error("bot-answer: failed to clean expired stories", storyCleanupError);
  }

  if (!pending?.length) return;

  console.log(`bot-answer: answering ${pending.length} question(s)`);

  for (const q of pending) {
    const reply = CANNED_REPLIES[Math.floor(Math.random() * CANNED_REPLIES.length)];
    const { error } = await supabase
      .from("questions")
      .update({ answer_text: reply, answered_at: new Date().toISOString() })
      .eq("id", q.id);
    if (error) console.error("bot-answer: failed to answer", q.id, error);
  }
});

// ---------------------------------------------------------------------------
// Room host: one icebreaker per bot-hosted room, daily (the "host" role —
// keeps young rooms alive, labeled bots, no fake engagement).
// ---------------------------------------------------------------------------

const ROOM_PROMPT_BANKS: Record<string, string[]> = {
  books: [
    "Tonight's prompt: a book that changed how you see someone you love. No spoilers, just feelings.",
    "Tonight's prompt: the last sentence of a book that has never left you. Paste it, no context.",
    "Tonight's prompt: a book you judged by its cover — and were completely wrong about.",
    "Tonight's prompt: which fictional character would survive your life for a week?",
    "Tonight's prompt: a book you would gift a stranger at 2 AM and why.",
    "Tonight's prompt: what are you rereading, and what did you miss the first time?",
  ],
  music: [
    "Tonight's prompt: the track you would play for someone you just met, to skip ten conversations.",
    "Tonight's prompt: a song you can't listen to in public because it does something to you.",
    "Tonight's prompt: the album that belongs to a specific year of your life. Which year?",
    "Tonight's prompt: one lyric you have quoted more than you should have.",
    "Tonight's prompt: the song your parents played that you secretly still love.",
    "Tonight's prompt: your 2 AM song — the one that only sounds right after midnight.",
  ],
  thoughts: [
    "Tonight's prompt: what is a thought you have never said out loud?",
    "Tonight's prompt: something you believed as a kid that still quietly runs your life.",
    "Tonight's prompt: the compliment you remember years later. What was it?",
    "Tonight's prompt: what would you do differently if nobody would ever know?",
    "Tonight's prompt: a question you are afraid to answer honestly. Ask it anyway.",
    "Tonight's prompt: what does 2 AM know about you that noon does not?",
  ],
  life: [
    "Tonight's prompt: a small ritual that keeps you sane. Share it.",
    "Tonight's prompt: the best advice you got that sounded useless at the time.",
    "Tonight's prompt: what did this week teach you that you did not ask to learn?",
    "Tonight's prompt: a fear you made peace with. How?",
    "Tonight's prompt: the moment you realized you were an adult (and what it cost).",
    "Tonight's prompt: what are you quietly proud of right now?",
  ],
  tech: [
    "Tonight's prompt: what did you build or break this week? Both stories welcome.",
    "Tonight's prompt: the tool that feels like cheating. Name it shamelessly.",
    "Tonight's prompt: a bug that nearly broke you — and the one-line fix.",
    "Tonight's prompt: what would you build if failure were free?",
    "Tonight's prompt: the worst tech prediction you ever made, confessed.",
    "Tonight's prompt: what is something everyone in tech pretends to understand?",
  ],
};

const GENERIC_ROOM_PROMPTS = [
  "Tonight's prompt: introduce yourself with one true sentence and one almost-true sentence.",
  "Tonight's prompt: what brought you here tonight?",
  "Tonight's prompt: a question you wish someone would ask you. Ask it here.",
];

Deno.cron("bot-room-prompts", "0 9 * * *", async () => {
  const supabase = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  );

  const { data: bots, error: botsError } = await supabase
    .from("profiles")
    .select("id")
    .eq("is_bot", true);
  if (botsError || !bots?.length) {
    console.error("bot-room-prompts: no bot profiles", botsError);
    return;
  }
  const botIds = bots.map((b) => b.id);

  const { data: rooms, error: roomsError } = await supabase
    .from("rooms")
    .select("id, name, tags")
    .in("creator_id", botIds);
  if (roomsError) {
    console.error("bot-room-prompts: failed to load bot rooms", roomsError);
    return;
  }
  if (!rooms?.length) return;

  const startOfDay = new Date();
  startOfDay.setUTCHours(0, 0, 0, 0);
  const dayIndex = Math.floor(Date.now() / 86_400_000);

  for (const room of rooms) {
    // Idempotent: skip rooms already prompted today.
    const { data: todays, error: todayError } = await supabase
      .from("room_posts")
      .select("id")
      .eq("room_id", room.id)
      .in("author_id", botIds)
      .gt("created_at", startOfDay.toISOString())
      .limit(1);
    if (todayError || todays?.length) continue;

    const tags: string[] = room.tags ?? [];
    const bankKey = tags.find((t) => t.toLowerCase() in ROOM_PROMPT_BANKS);
    const bank = (bankKey && ROOM_PROMPT_BANKS[bankKey.toLowerCase()]) || GENERIC_ROOM_PROMPTS;
    const prompt = bank[dayIndex % bank.length];

    const bot = bots[0]; // each room is hosted by exactly one bot
    const { error: postError } = await supabase.from("room_posts").insert({
      room_id: room.id,
      author_id: bot.id,
      text: prompt,
    });
    if (postError) console.error("bot-room-prompts: failed to post", room.id, postError);
    else console.log("bot-room-prompts: posted to", room.name);
  }
});
