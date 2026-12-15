// delete-account: permanently deletes the signed-in user and every row they own.
//
// Called by NexCut Mobile, NexCut Studio and /delete-account on the website with the
// user's own access token (Authorization: Bearer <jwt>). The service role key is only
// available here, inside Supabase, from the function's environment. It is never in a client.
import { createClient } from "npm:@supabase/supabase-js@2.120.1";

// Browser origins allowed to call this function (the apps don't send an Origin header).
const allowedOrigins = (Deno.env.get("ALLOWED_ORIGINS") ?? "https://nexcutstudio.vercel.app")
  .split(",").map((o) => o.trim()).filter(Boolean);

// Every table with a user_id column that references auth.users. Keep in sync with migrations.
const ownedTables = ["user_preferences"];

function corsHeaders(origin: string | null): Record<string, string> {
  const headers: Record<string, string> = { "Vary": "Origin" };
  if (origin && allowedOrigins.includes(origin)) {
    headers["Access-Control-Allow-Origin"] = origin;
    headers["Access-Control-Allow-Methods"] = "POST, OPTIONS";
    headers["Access-Control-Allow-Headers"] = "authorization, apikey, content-type, x-client-info";
    headers["Access-Control-Max-Age"] = "600";
  }
  return headers;
}

function json(status: number, body: unknown, headers: Record<string, string>) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...headers, "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}

Deno.serve(async (req) => {
  const cors = corsHeaders(req.headers.get("Origin"));
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: cors });
  if (req.method !== "POST") return json(405, { error: "method_not_allowed" }, cors);

  const jwt = (req.headers.get("Authorization") ?? "").replace(/^Bearer\s+/i, "");
  if (!jwt) return json(401, { error: "not_signed_in" }, cors);

  const url = Deno.env.get("SUPABASE_URL");
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !serviceKey) return json(500, { error: "server_not_configured" }, cors);

  const admin = createClient(url, serviceKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  // Ask Auth who this token belongs to. Expired, revoked or forged tokens fail here.
  const { data, error } = await admin.auth.getUser(jwt);
  if (error || !data.user) return json(401, { error: "invalid_session" }, cors);
  const userId = data.user.id;

  // Rows are also removed by ON DELETE CASCADE; deleting them first makes failures visible.
  for (const table of ownedTables) {
    const { error: rowError } = await admin.from(table).delete().eq("user_id", userId);
    if (rowError) return json(500, { error: "delete_rows_failed" }, cors);
  }

  // Hard delete: removes the user, their identities and all refresh tokens (sessions).
  const { error: deleteError } = await admin.auth.admin.deleteUser(userId, false);
  if (deleteError) return json(500, { error: "delete_user_failed" }, cors);

  return json(200, { deleted: true }, cors);
});
