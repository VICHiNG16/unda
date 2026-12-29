// Edge Function: login-account
// Allows signing in with either username or email + password without exposing user emails (zero PII enumeration).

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

interface LoginBody {
  identifier?: string;
  password?: string;
}

const USERNAME_REGEX = /^[a-z0-9_.]{3,24}$/;

function invalidCredentials(status = 401): Response {
  return jsonResponse(
    {
      error: "invalid_credentials",
      message: "Incorrect email/username or password.",
    },
    status,
  );
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });

  try {
    if (req.method !== "POST") {
      return jsonResponse({ error: "method_not_allowed", message: "Use POST." }, 405);
    }

    const body = (await req.json().catch(() => ({}))) as LoginBody;
    const rawIdentifier = (body.identifier ?? "").trim();
    const password = body.password ?? "";

    if (!rawIdentifier || !password || password.length > 128) {
      return invalidCredentials(400);
    }

    const url = Deno.env.get("SUPABASE_URL")!;
    let email: string;

    if (rawIdentifier.includes("@") && !rawIdentifier.startsWith("@")) {
      email = rawIdentifier.toLowerCase();
    } else {
      const username = rawIdentifier.replace(/^@/, "").toLowerCase();
      if (!USERNAME_REGEX.test(username)) {
        return invalidCredentials(401);
      }

      const secretKey = getKey("SUPABASE_SECRET_KEYS", "SUPABASE_SERVICE_ROLE_KEY");
      const admin = createClient(url, secretKey, {
        auth: { autoRefreshToken: false, persistSession: false },
      });

      const { data: profile } = await admin
        .from("profiles")
        .select("id")
        .eq("username", username)
        .maybeSingle();

      if (!profile?.id) {
        return invalidCredentials(401);
      }

      const { data: userData, error: userErr } = await admin.auth.admin.getUserById(profile.id);
      if (userErr || !userData?.user?.email) {
        return invalidCredentials(401);
      }

      email = userData.user.email;
    }

    const pubKey = getKey("SUPABASE_PUBLISHABLE_KEYS", "SUPABASE_ANON_KEY");
    const pubClient = createClient(url, pubKey, {
      auth: { autoRefreshToken: false, persistSession: false },
    });

    const { data: authData, error: signInErr } = await pubClient.auth.signInWithPassword({
      email,
      password,
    });

    if (signInErr || !authData?.session) {
      return invalidCredentials(401);
    }

    return jsonResponse(
      {
        access_token: authData.session.access_token,
        refresh_token: authData.session.refresh_token,
      },
      200,
    );
  } catch (err) {
    return jsonResponse(
      { error: "internal_error", message: err instanceof Error ? err.message : String(err) },
      500,
    );
  }
});
