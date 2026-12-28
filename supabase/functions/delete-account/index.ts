// Edge Function: delete-account (GDPR Art. 17)
// Deletes the authenticated caller's auth.users row; ON DELETE CASCADE removes all personal data.

import { createClient } from "npm:@supabase/supabase-js@2.49.4";

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...CORS, "Content-Type": "application/json" },
  });
}

function getKey(dictEnv: string, legacyEnv: string): string {
  const raw = Deno.env.get(dictEnv);
  if (raw) {
    try {
      const parsed = JSON.parse(raw) as Record<string, string>;
      if (parsed["default"]) return parsed["default"];
    } catch {
      // Fallback below
    }
  }
  const legacy = Deno.env.get(legacyEnv);
  if (legacy) return legacy;
  throw new Error(`Missing ${dictEnv} or ${legacyEnv}`);
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });

  try {
    const authHeader = req.headers.get("Authorization");
    if (!authHeader) {
      return jsonResponse({ error: "missing_authorization" }, 401);
    }

    const url = Deno.env.get("SUPABASE_URL")!;
    const pubKey = getKey("SUPABASE_PUBLISHABLE_KEYS", "SUPABASE_ANON_KEY");
    const secretKey = getKey("SUPABASE_SECRET_KEYS", "SUPABASE_SERVICE_ROLE_KEY");

    const callerClient = createClient(url, pubKey, {
      global: { headers: { Authorization: authHeader } },
    });
    const { data: userData, error: userErr } = await callerClient.auth.getUser();
    if (userErr || !userData.user) {
      return jsonResponse({ error: "unauthenticated" }, 401);
    }

    const admin = createClient(url, secretKey);
    const { error: delErr } = await admin.auth.admin.deleteUser(userData.user.id);
    if (delErr) {
      return jsonResponse({ error: delErr.message }, 500);
    }

    return jsonResponse({ deleted: true }, 200);
  } catch (err) {
    return jsonResponse({ error: err instanceof Error ? err.message : String(err) }, 500);
  }
});
