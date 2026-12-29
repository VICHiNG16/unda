import { createClient, SupabaseClient } from '@supabase/supabase-js';

export const SUPABASE_URL = (import.meta.env.VITE_SUPABASE_URL as string | undefined)?.trim() ?? '';
export const SUPABASE_KEY = (import.meta.env.VITE_SUPABASE_PUBLISHABLE_KEY as string | undefined)?.trim() ?? '';

export const isSupabaseConfigured = Boolean(SUPABASE_URL && SUPABASE_KEY);

/**
 * Capture URL parameters BEFORE createClient(...) runs so detectSessionInUrl
 * never strips the hash/query before React inspects recovery or bridge params.
 */
export const INITIAL_URL_INFO = (() => {
  const search = new URLSearchParams(window.location.search);
  const rawHash = window.location.hash.replace(/^#/, '');
  const hashParams = new URLSearchParams(rawHash);
  return {
    rawHash,
    client: search.get('client'),
    mode: search.get('mode') || hashParams.get('type') || search.get('type'),
    accessToken: hashParams.get('access_token'),
    refreshToken: hashParams.get('refresh_token'),
    errorDescription:
      hashParams.get('error_description')
      || search.get('error_description')
      || hashParams.get('error')
      || search.get('error'),
  };
})();

export function getWebAuthRedirectUrl(params?: Record<string, string>): string {
  const cleanPath = window.location.pathname
    .replace(/\/index\.html$/i, '')
    .replace(/\/i\/[^?#]*$/i, '')
    .replace(/\/+$/, '');
  const base = `${window.location.origin}${cleanPath}/`;
  if (!params || Object.keys(params).length === 0) return base;
  const qs = new URLSearchParams(params).toString();
  return `${base}?${qs}`;
}

export const supabase: SupabaseClient | null = isSupabaseConfigured
  ? createClient(SUPABASE_URL, SUPABASE_KEY, {
      auth: {
        persistSession: true,
        autoRefreshToken: true,
        detectSessionInUrl: true,
      },
    })
  : null;

export async function isGoogleProviderEnabled(): Promise<boolean> {
  if (!isSupabaseConfigured) return false;
  try {
    const res = await fetch(`${SUPABASE_URL}/auth/v1/settings`, {
      headers: { apikey: SUPABASE_KEY },
    });
    if (!res.ok) return false;
    const data = await res.json();
    return Boolean(data?.external?.google);
  } catch {
    return false;
  }
}

export async function extractFunctionError(
  err: unknown,
): Promise<{ code?: string; message: string }> {
  const fallback = String((err as { message?: string })?.message ?? err ?? '');
  const ctx = (err as { context?: unknown })?.context;
  if (ctx instanceof Response) {
    try {
      const text = await ctx.clone().text();
      if (text) {
        try {
          const parsed = JSON.parse(text) as { error?: unknown; message?: unknown; msg?: unknown };
          const code = typeof parsed.error === 'string' && parsed.error.trim()
            ? parsed.error.trim()
            : undefined;
          const message = typeof parsed.message === 'string' && parsed.message.trim()
            ? parsed.message.trim()
            : typeof parsed.msg === 'string' && parsed.msg.trim()
              ? parsed.msg.trim()
              : code ?? text;
          return { code, message };
        } catch {
          return { message: text };
        }
      }
    } catch {
      // Fall through to fallback
    }
  }
  return { message: fallback };
}

export function mapAuthError(raw: unknown): string {
  const msg = String((raw as { message?: string })?.message ?? raw ?? '');
  const low = msg.toLowerCase();
  if (low.includes('same_password') || low.includes('different from the old password')) {
    return 'New password must be different from your current password.';
  }
  if (low.includes('otp_expired') || low.includes('expired')) {
    return 'This link has expired or was already used. Request a new one.';
  }
  if (low.includes('already_registered') || low.includes('email_exists') || low.includes('already registered')) {
    return 'An account with this email already exists. Switch to Sign in.';
  }
  if (low.includes('username_taken')) {
    return 'This username is already taken.';
  }
  if (low.includes('invalid_username')) {
    return 'Invalid username (3-24 characters: letters, numbers, _ or .).';
  }
  if (low.includes('invalid login credentials') || low.includes('invalid_credentials')) {
    return 'Incorrect email/username or password.';
  }
  if (low.includes('rate_limit') || low.includes('too many')) {
    return 'Too many email requests. Wait a minute and try again.';
  }
  if (low.includes('password should be at least')) {
    return 'Password must be at least 6 characters.';
  }
  if (low.includes('cannot_friend_self')) {
    return 'You cannot send a friend request to yourself.';
  }
  if (low.includes('already_friends')) {
    return 'You are already friends.';
  }
  if (low.includes('cannot_accept_own_request')) {
    return 'You sent this request. Waiting for your friend to accept.';
  }
  if (low.includes('invalid_or_expired_invite')) {
    return 'This invite code is invalid or has expired.';
  }
  if (low.includes('user_not_found')) {
    return 'User not found.';
  }
  if (low.includes('blocked')) {
    return 'Action unavailable.';
  }
  return msg.slice(0, 180) || 'Something went wrong. Please try again.';
}
