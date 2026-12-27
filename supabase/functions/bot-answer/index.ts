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
