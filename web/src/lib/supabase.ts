import { createClient, SupabaseClient } from '@supabase/supabase-js';

export const SUPABASE_URL = (import.meta.env.VITE_SUPABASE_URL as string | undefined)?.trim() ?? '';
export const SUPABASE_KEY = (import.meta.env.VITE_SUPABASE_PUBLISHABLE_KEY as string | undefined)?.trim() ?? '';

export const isSupabaseConfigured = Boolean(SUPABASE_URL && SUPABASE_KEY);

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

export function mapAuthError(raw: unknown): string {
  const msg = String((raw as { message?: string })?.message ?? raw ?? '');
  const low = msg.toLowerCase();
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
    return 'Incorrect email or password.';
  }
  if (low.includes('rate_limit') || low.includes('too many')) {
    return 'Too many attempts. Please wait a moment and try again.';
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
