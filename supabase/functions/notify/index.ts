// OctoBot notify Edge Function.
// Invoked by Supabase database webhooks (see 20261230120000_push.sql) for
// question/message/like events. Resolves recipient device tokens with the
// service role and sends FCM DATA-ONLY messages — the app renders the
// notification locally (honoring the user's notification toggles), and no
// identity ever appears in a payload. Askers are notified about their own
// answers via the service role; the identity never leaves the server.
//
// Deploy: supabase functions deploy notify --no-verify-jwt
// Secrets: FIREBASE_SERVICE_ACCOUNT_JSON (Firebase console -> service account)

import { createClient } from "npm:@supabase/supabase-js@2";
import { initializeApp, cert, getApps } from "npm:firebase-admin/app";
import { getMessaging, Message } from "npm:firebase-admin/messaging";

const supabase = createClient(
  Deno.env.get("SUPABASE_URL")!,
  Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
);

function initFirebase() {
  if (getApps().length === 0) {
    const sa = JSON.parse(Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON")!);
    initializeApp({ credential: cert(sa) });
  }
  return getMessaging();
}

async function sendToUser(userId: string, data: Record<string, string>) {
  const { data: tokens, error } = await supabase
    .from("push_tokens")
    .select("fcm_token")
    .eq("user_id", userId);
  if (error || !tokens?.length) return;

  const messaging = initFirebase();
  const messages: Message[] = tokens.map((t) => ({
    token: t.fcm_token,
    data,
  }));

  const results = await Promise.allSettled(
    messages.map((m) => messaging.send(m)),
  );
  // Clean up dead tokens so the table doesn't grow stale.
  results.forEach((r, i) => {
    if (r.status === "rejected") {
      const err = String(r.reason || "");
      if (err.includes("not-found") || err.includes("unregistered")) {
        supabase.from("push_tokens").delete().eq("fcm_token", tokens[i].fcm_token)
          .then(() => {});
      }
    }
  });
}

Deno.serve(async (req) => {
  try {
    const payload = await req.json();
    const table = payload?.table;
    const record = payload?.record;
    const oldRecord = payload?.old_record;

    if (table === "questions" && record) {
      if (!oldRecord) {
        // New question -> notify the recipient.
        await sendToUser(record.to_user_id, {
          kind: "question",
          question_id: record.id,
        });
      } else if (!oldRecord.answered_at && record.answered_at) {
        // Answered -> notify the ASKER (service-role-only knowledge; the
        // identity never leaves this function).
        if (record.asker_id) {
          await sendToUser(record.asker_id, {
            kind: "answered",
            question_id: record.id,
          });
        }
      }
    } else if (table === "messages" && record) {
      // New DM -> notify the conversation peer (not the sender).
      const { data: conv } = await supabase
        .from("conversations")
        .select("user_a, user_b")
        .eq("id", record.conversation_id)
        .maybeSingle();
      if (conv) {
        const peer = conv.user_a === record.sender_id ? conv.user_b : conv.user_a;
        await sendToUser(peer, {
          kind: "message",
          conversation_id: record.conversation_id,
        });
      }
    } else if (table === "likes" && record) {
      // Like on an answer -> notify the answerer.
      const { data: q } = await supabase
        .from("questions")
        .select("to_user_id")
        .eq("id", record.question_id)
        .maybeSingle();
      if (q && q.to_user_id !== record.user_id) {
        await sendToUser(q.to_user_id, {
          kind: "like",
          question_id: record.question_id,
        });
      }
    }

    return new Response("ok", { status: 200 });
  } catch (e) {
    console.error("notify error:", e);
    return new Response("notify error: " + (e?.message || e), { status: 500 });
  }
});
