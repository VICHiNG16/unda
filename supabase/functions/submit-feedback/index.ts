// Edge Function: submit-feedback
// Persists feedback via public.submit_user_feedback (forwarding caller Authorization when present
// so user_id/username are recorded) and optionally opens a [Feedback] GitHub Issue on VICHiNG16/unda
// when GITHUB_FEEDBACK_TOKEN is configured.

import { createClient } from "npm:@supabase/supabase-js@2.49.4";

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

const VALID_CATEGORIES = new Set(["idea", "bug", "design", "match", "other"]);
const VALID_PLATFORMS = new Set(["android", "web", "unknown"]);
const GITHUB_REPO = "VICHiNG16/unda";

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

interface FeedbackBody {
  category?: string;
  message?: string;
  rating?: number | null;
  platform?: string;
  app_version?: string;
  metadata?: Record<string, unknown>;
}

interface FeedbackRow {
  id: number;
  category: string;
  rating: number | null;
  message: string;
  status: string;
  github_issue_url: string | null;
  created_at: string;
}

async function createGitHubFeedbackIssue(
  token: string,
  row: FeedbackRow,
  platform: string,
  appVersion: string,
  metadata: Record<string, unknown>,
): Promise<string | null> {
  const singleLine = row.message.replace(/\s+/g, " ").trim();
  const titleSummary = singleLine.length > 72 ? `${singleLine.slice(0, 69)}...` : singleLine;
  const title = `[Feedback] [${row.category}] ${titleSummary}`;

  const lines = [
    `### User Feedback #${row.id}`,
    "",
    `- **Category:** \`${row.category}\``,
    `- **Platform:** \`${platform}\``,
    `- **App Version:** \`${appVersion || "unknown"}\``,
    `- **Rating:** ${row.rating != null ? `${row.rating}/5` : "n/a"}`,
    `- **Submitted:** ${row.created_at}`,
    "",
    "### Message",
    "",
    "```text",
    row.message,
    "```",
  ];

  if (Object.keys(metadata).length > 0) {
    lines.push("", "### Metadata", "", "```json", JSON.stringify(metadata, null, 2), "```");
  }

  const body = lines.join("\n");
  const resp = await fetch(`https://api.github.com/repos/${GITHUB_REPO}/issues`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${token}`,
      Accept: "application/vnd.github+json",
      "Content-Type": "application/json",
      "User-Agent": "undertone-submit-feedback",
      "X-GitHub-Api-Version": "2022-11-28",
    },
    body: JSON.stringify({
      title,
      body,
      labels: ["user-feedback", row.category],
    }),
  });

  if (resp.status === 422) {
    // Retry without custom labels in case labels do not exist yet on the repo.
    const retry = await fetch(`https://api.github.com/repos/${GITHUB_REPO}/issues`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        Accept: "application/vnd.github+json",
        "Content-Type": "application/json",
        "User-Agent": "undertone-submit-feedback",
        "X-GitHub-Api-Version": "2022-11-28",
      },
      body: JSON.stringify({ title, body }),
    });
    if (!retry.ok) return null;
    const retryData = (await retry.json().catch(() => null)) as { html_url?: string } | null;
    return retryData?.html_url ?? null;
  }

  if (!resp.ok) return null;
  const issueData = (await resp.json().catch(() => null)) as { html_url?: string } | null;
  return issueData?.html_url ?? null;
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });

  try {
    if (req.method !== "POST") {
      return jsonResponse({ error: "method_not_allowed", message: "Use POST." }, 405);
    }

    const body = (await req.json().catch(() => ({}))) as FeedbackBody;
    const category = String(body.category ?? "idea").trim().toLowerCase();
    const message = String(body.message ?? "").trim();
    const platformRaw = String(body.platform ?? "unknown").trim().toLowerCase();
    const platform = VALID_PLATFORMS.has(platformRaw) ? platformRaw : "unknown";
    const appVersion = String(body.app_version ?? "").trim().slice(0, 64);
    const metadata =
      body.metadata && typeof body.metadata === "object" && !Array.isArray(body.metadata)
        ? body.metadata
        : {};

    let rating: number | null = null;
    if (body.rating !== undefined && body.rating !== null) {
      const parsed = Number(body.rating);
      if (!Number.isInteger(parsed) || parsed < 1 || parsed > 5) {
        return jsonResponse(
          { error: "invalid_rating", message: "Rating must be an integer between 1 and 5." },
          400,
        );
      }
      rating = parsed;
    }

    if (!VALID_CATEGORIES.has(category)) {
      return jsonResponse(
        { error: "invalid_category", message: "Category must be idea, bug, design, match, or other." },
        400,
      );
    }

    if (message.length < 3 || message.length > 2000) {
      return jsonResponse(
        { error: "invalid_message", message: "Message must be between 3 and 2000 characters." },
        400,
      );
    }

    const url = Deno.env.get("SUPABASE_URL")!;
    const pubKey = getKey("SUPABASE_PUBLISHABLE_KEYS", "SUPABASE_ANON_KEY");
    const secretKey = getKey("SUPABASE_SECRET_KEYS", "SUPABASE_SERVICE_ROLE_KEY");
    const authHeader = req.headers.get("Authorization");

    const client = authHeader
      ? createClient(url, pubKey, {
          global: { headers: { Authorization: authHeader } },
          auth: { autoRefreshToken: false, persistSession: false },
        })
      : createClient(url, secretKey, {
          auth: { autoRefreshToken: false, persistSession: false },
        });

    const { data, error } = await client.rpc("submit_user_feedback", {
      p_category: category,
      p_message: message,
      p_rating: rating,
      p_platform: platform,
      p_app_version: appVersion,
      p_metadata: metadata,
    });

    if (error || !data) {
      const msg = error?.message ?? "Could not save feedback.";
      const status = msg.includes("rate_limit_exceeded") ? 429 : 400;
      return jsonResponse({ error: error?.code ?? "submit_failed", message: msg }, status);
    }

    const row = data as FeedbackRow;
    const ghToken = Deno.env.get("GITHUB_FEEDBACK_TOKEN");

    if (ghToken) {
      try {
        const issueUrl = await createGitHubFeedbackIssue(
          ghToken,
          row,
          platform,
          appVersion,
          metadata,
        );
        if (issueUrl) {
          row.github_issue_url = issueUrl;
          const admin = createClient(url, secretKey, {
            auth: { autoRefreshToken: false, persistSession: false },
          });
          await admin
            .from("user_feedback")
            .update({ github_issue_url: issueUrl })
            .eq("id", row.id);
          await admin
            .from("ops_alerts")
            .update({ resolved: true })
            .eq("kind", "user_feedback")
            .contains("metadata", { feedback_id: row.id });
        }
      } catch {
        // Non-fatal: feedback is already persisted and ops_alerts cron will retry issue creation.
      }
    }

    return jsonResponse(row, 200);
  } catch (err) {
    return jsonResponse(
      { error: "internal_error", message: err instanceof Error ? err.message : String(err) },
      500,
    );
  }
});
