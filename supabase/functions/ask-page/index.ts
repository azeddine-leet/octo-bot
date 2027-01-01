// OctoBot ask-page Edge Function.
// Public profile page: renders a shareable, preview-friendly ask page for a
// user (`?u=username`) and serves the ask form. Question submission happens
// CLIENT-SIDE via Supabase anonymous sign-in + PostgREST, so the existing
// RLS + enforce_ask_guard (blocks, pause, rate limits) apply unchanged —
// askers are anonymous, and the anonymity contract is structural.
//
// Deploy with: supabase functions deploy ask-page --no-verify-jwt
// (public GET — the browser calls it with only the anon key, no JWT).

import { createClient } from "npm:@supabase/supabase-js@2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

function escapeHtml(s: string): string {
  return s.replace(/[&<>"']/g, (c) =>
    ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]!,
  );
}

function pageHtml(p: {
  displayName: string; username: string; emoji: string; colorHex: string;
  bio: string; tags: string[]; answers: { text: string; answer: string; likes: number }[];
  askUrl: string;
}): string {
  const title = `${p.displayName} (@${p.username}) on OctoBot — ask me anything`;
  const desc = p.bio || "Ask anonymously. They'll never know it was you.";
  const answersHtml = p.answers.length
    ? p.answers.map((a) => `
      <div class="card">
        <div class="q">${escapeHtml(a.text)}</div>
        <div class="a">${escapeHtml(a.answer)}</div>
        <div class="likes">❤️ ${a.likes}</div>
      </div>`).join("")
    : `<div class="empty">No answered questions yet — be the first! 🐙</div>`;

  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${escapeHtml(title)}</title>
<meta name="description" content="${escapeHtml(desc)}">
<meta property="og:title" content="${escapeHtml(title)}">
<meta property="og:description" content="${escapeHtml(desc)}">
<meta property="og:type" content="website">
<link rel="icon" href="data:image/svg+xml,<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 100 100'><text y='.9em' font-size='90'>🐙</text></svg>">
<style>
  :root { color-scheme: light dark;
    --bg:#F6F4FE; --surface:#FFFFFF; --fg:#1B1A22; --muted:#4A4658;
    --primary:#6A4DF4; --primary-soft:#E9E2FF; --blush:#F9E8ED; --rose:#E84C7B; }
  @media (prefers-color-scheme: dark) {
    :root { --bg:#14121D; --surface:#1C1A26; --fg:#E6E3EF; --muted:#C9C4DA;
      --primary:#C9BCFF; --primary-soft:#4B35C0; --blush:#3A2A2F; --rose:#FFB1C7; }
  }
  * { box-sizing:border-box; margin:0; padding:0; }
  body { font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;
    background:var(--bg); color:var(--fg); min-height:100vh; padding:24px 16px 48px; }
  main { max-width:440px; margin:0 auto; }
  .hero { text-align:center; margin-bottom:22px; }
  .avatar { width:84px; height:84px; margin:0 auto 10px; border-radius:50%;
    background:${escapeHtml(p.colorHex)}; display:flex; align-items:center; justify-content:center;
    font-size:42px; box-shadow:0 0 0 6px var(--primary-soft); }
  h1 { font-size:24px; } .handle { color:var(--primary); font-size:15px; margin-top:2px; }
  .bio { color:var(--muted); font-size:14px; margin-top:8px; }
  .tags { display:flex; flex-wrap:wrap; gap:6px; justify-content:center; margin-top:10px; }
  .tag { background:var(--primary-soft); border-radius:999px; padding:4px 10px; font-size:12px; }
  .ask-card { background:var(--surface); border-radius:22px; padding:18px; margin-bottom:26px;
    box-shadow:0 2px 14px rgba(106,77,244,.08); }
  .ask-card h2 { font-size:16px; margin-bottom:4px; }
  .hint { color:var(--muted); font-size:13px; margin-bottom:12px; }
  textarea { width:100%; min-height:96px; border-radius:16px; border:2px solid var(--primary-soft);
    background:var(--bg); color:var(--fg); padding:12px; font:inherit; font-size:15px; resize:vertical; }
  textarea:focus { outline:none; border-color:var(--primary); }
  .row { display:flex; align-items:center; gap:10px; margin-top:10px; }
  .count { color:var(--muted); font-size:12px; flex:1; }
  button { background:var(--primary); color:#fff; border:none; border-radius:999px;
    padding:12px 22px; font:inherit; font-weight:600; font-size:15px; cursor:pointer; }
  button:disabled { opacity:.55; cursor:default; }
  #thanks { display:none; background:var(--blush); border-radius:16px; padding:14px;
    margin-top:12px; font-size:14px; text-align:center; }
  .cards { display:flex; flex-direction:column; gap:10px; }
  .card { background:var(--surface); border-radius:18px; padding:14px; }
  .q { color:var(--muted); font-size:13px; margin-bottom:6px; }
  .a { font-size:15px; line-height:1.5; }
  .likes { color:var(--rose); font-size:12px; margin-top:6px; }
  .empty { color:var(--muted); text-align:center; font-size:14px; padding:16px; }
  footer { text-align:center; margin-top:28px; font-size:13px; color:var(--muted); }
  footer a { color:var(--primary); font-weight:600; text-decoration:none; }
  .covenant { margin-top:8px; font-size:12px; opacity:.8; }
</style>
</head>
<body>
<main>
  <div class="hero">
    <div class="avatar">${escapeHtml(p.emoji)}</div>
    <h1>${escapeHtml(p.displayName)}</h1>
    <div class="handle">@${escapeHtml(p.username)}</div>
    ${p.bio ? `<div class="bio">${escapeHtml(p.bio)}</div>` : ""}
    ${p.tags.length ? `<div class="tags">${p.tags.map((t) => `<span class="tag">${escapeHtml(t)}</span>`).join("")}</div>` : ""}
  </div>
  <div class="ask-card">
    <h2>Ask me anything</h2>
    <div class="hint">100% anonymous — structurally. I can never see who asked. 🤫</div>
    <textarea id="q" maxlength="200" placeholder="Type your question…"></textarea>
    <div class="row">
      <span class="count" id="count">200</span>
      <button id="send">Ask anonymously</button>
    </div>
    <div id="thanks">Sent! They'll never know it was you. 🐙<br><small>Get your own page — see the footer.</small></div>
  </div>
  <div class="cards">${answersHtml}</div>
  <footer>
    <a href="https://azeddine-leet.github.io/octo-bot/">Get your own OctoBot page →</a>
    <div class="covenant">Anonymity is enforced by the database, not by a promise. No reveal. Ever.</div>
  </footer>
</main>
<script type="module">
  import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
  const supabase = createClient("${Deno.env.get("SUPABASE_URL")!}", "${Deno.env.get("SUPABASE_ANON_KEY")!}");
  const askUrl = "${p.askUrl}";
  const q = document.getElementById("q");
  const count = document.getElementById("count");
  const send = document.getElementById("send");
  const thanks = document.getElementById("thanks");
  q.addEventListener("input", () => {
    count.textContent = String(200 - q.value.length);
    send.disabled = q.value.trim().length < 2;
  });
  send.addEventListener("click", async () => {
    send.disabled = true; send.textContent = "Sending…";
    try {
      const { data: anon, error: anonErr } = await supabase.auth.signInAnonymously();
      if (anonErr) throw anonErr;
      const { error } = await supabase.from("questions").insert({ to_user_id: "${p.username}", text: q.value.trim() });
      if (error) throw error;
      // Gate metrics: a web ask is a real activation signal (write-only events).
      supabase.from("events").insert({
        user_id: anon.user.id,
        name: "question_asked",
      }).then(() => {});
      thanks.style.display = "block";
      q.value = ""; count.textContent = "200";
    } catch (e) {
      alert("Couldn't send: " + (e?.message || "try again"));
    }
    send.disabled = true; send.textContent = "Ask anonymously";
  });
</script>
</body>
</html>`;
}

Deno.serve(async (req) => {
  try {
    return await handle(req);
  } catch (e) {
    console.error("ask-page error:", e);
    return new Response("ask-page error: " + (e?.message || e), {
      status: 500,
      headers: { "Content-Type": "text/plain", ...corsHeaders },
    });
  }
});

async function handle(req: Request): Promise<Response> {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeaders });
  }
  const url = new URL(req.url);
  const username = (url.searchParams.get("u") || "").trim().toLowerCase();
  if (!username) {
    return new Response(
      `<h2>OctoBot ask pages</h2><p>Visit <code>?u=username</code> to see a profile's ask page.</p>`,
      { headers: { "Content-Type": "text/html", ...corsHeaders } },
    );
  }

  const supabase = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  );

  const { data: profile, error: profileError } = await supabase
    .from("profiles")
    .select("id, username, display_name, emoji, color_hex, bio, tags")
    .eq("username", username)
    .maybeSingle();

  if (profileError) {
    const qProbe = await supabase.from("questions").select("id").limit(1);
    const authProbe = await supabase.auth.admin.listUsers({ perPage: 1 });
    return new Response(
      "Error loading profile: " + profileError.message +
        " [debug: questions=" + (qProbe.error ? qProbe.error.message : "ok") +
        ", authAdmin=" + (authProbe.error ? authProbe.error.message : "ok") + "]",
      { status: 500, headers: corsHeaders },
    );
  }
  if (!profile) {
    return new Response(
      `<h2>No OctoBot here yet 🐙</h2><p>@${escapeHtml(username)} doesn't have a page. <a href="https://azeddine-leet.github.io/octo-bot/">Get yours</a></p>`,
      { status: 404, headers: { "Content-Type": "text/html", ...corsHeaders } },
    );
  }

  // Public, answered questions for this profile (feed content = page content).
  const { data: answers } = await supabase
    .from("questions")
    .select("text, answer_text, likes")
    .eq("to_user_id", profile.id)
    .not("answered_at", "is", null)
    .order("answered_at", { ascending: false })
    .limit(5);

  const html = pageHtml({
    displayName: profile.display_name,
    username: profile.username,
    emoji: profile.emoji,
    colorHex: profile.color_hex,
    bio: profile.bio || "",
    tags: profile.tags || [],
    answers: (answers || []).map((a) => ({ text: a.text, answer: a.answer_text, likes: a.likes })),
    askUrl: url.toString(),
  });

  return new Response(html, {
    headers: { "Content-Type": "text/html; charset=utf-8", ...corsHeaders },
  });
}
