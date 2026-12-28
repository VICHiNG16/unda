// Edge Function: register-account
// Creates a confirmed email+password account (bypassing Supabase Free Tier 2/hr SMTP limit
// and avoiding silent user_repeated_signup responses) and optionally sets the initial username.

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

interface RegisterBody {
  email?: string;
  password?: string;
  username?: string;
  display_name?: string;
}

const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const USERNAME_REGEX = /^[a-zA-Z0-9_.]{3,24}$/;

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });

  try {
    if (req.method !== "POST") {
      return jsonResponse({ error: "method_not_allowed", message: "Folosește POST." }, 405);
    }

    const body = (await req.json().catch(() => ({}))) as RegisterBody;
    const normalizedEmail = (body.email ?? "").trim().toLowerCase();
    const password = body.password ?? "";
    const trimmedUsername = (body.username ?? "").trim();
    const trimmedDisplayName = (body.display_name ?? "").trim().slice(0, 50);

    if (!EMAIL_REGEX.test(normalizedEmail) || normalizedEmail.length > 254) {
      return jsonResponse(
        { error: "invalid_email", message: "Introdu o adresă de email validă." },
        400,
      );
    }

    if (password.length < 6 || password.length > 128) {
      return jsonResponse(
        { error: "invalid_password", message: "Parola trebuie să aibă cel puțin 6 caractere." },
        400,
      );
    }

    if (trimmedUsername.length > 0 && !USERNAME_REGEX.test(trimmedUsername)) {
      return jsonResponse(
        {
          error: "invalid_username",
          message: "Username-ul poate conține doar litere, cifre, punct sau underscore (3–24 caractere).",
        },
        400,
      );
    }

    const url = Deno.env.get("SUPABASE_URL")!;
    const secretKey = getKey("SUPABASE_SECRET_KEYS", "SUPABASE_SERVICE_ROLE_KEY");
    const admin = createClient(url, secretKey, {
      auth: { autoRefreshToken: false, persistSession: false },
    });

    if (trimmedUsername.length > 0) {
      const { data: existingProfile } = await admin
        .from("profiles")
        .select("id")
        .eq("username", trimmedUsername)
        .maybeSingle();
      if (existingProfile) {
        return jsonResponse(
          { error: "username_taken", message: "Acest username este deja folosit. Alege altul." },
          409,
        );
      }
    }

    // Never modify or overwrite an existing account.
    const { data: created, error: createErr } = await admin.auth.admin.createUser({
      email: normalizedEmail,
      password,
      email_confirm: true,
      user_metadata: trimmedUsername ? { username: trimmedUsername } : {},
    });

    if (createErr || !created?.user) {
      const msgLower = (createErr?.message ?? "").toLowerCase();
      if (
        msgLower.includes("already") ||
        msgLower.includes("registered") ||
        msgLower.includes("exists")
      ) {
        return jsonResponse(
          {
            error: "email_exists",
            message: "Există deja un cont cu acest email. Comută pe «Conectare».",
          },
          409,
        );
      }
      return jsonResponse(
        {
          error: "signup_failed",
          message: createErr?.message ?? "Nu s-a putut crea contul.",
        },
        400,
      );
    }

    if (trimmedUsername.length > 0) {
      const patch: Record<string, string> = { username: trimmedUsername };
      if (trimmedDisplayName.length > 0) patch["display_name"] = trimmedDisplayName;
      const { error: profErr } = await admin
        .from("profiles")
        .update(patch)
        .eq("id", created.user.id);
      if (profErr) {
        await admin.auth.admin.deleteUser(created.user.id);
        return jsonResponse(
          { error: "username_taken", message: "Acest username este deja folosit. Alege altul." },
          409,
        );
      }
    }

    return jsonResponse(
      { ok: true, user_id: created.user.id, email: created.user.email },
      200,
    );
  } catch (err) {
    return jsonResponse(
      { error: "internal_error", message: err instanceof Error ? err.message : String(err) },
      500,
    );
  }
});
