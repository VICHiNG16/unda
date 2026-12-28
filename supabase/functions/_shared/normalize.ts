// Server-side metadata normalization (single source of truth for all clients).
// Carefully preserves "&"/"+" in artist names and "With" at the start of titles ("With or Without You").
// Also cleans anime/soundtrack tie-in brackets, voice-actor tags (CV:...), and extracts CJK/Romaji variants.

const NOISE_BRACKETED =
  /\s*[\(\[](?:official\s*(?:music\s*)?(?:video|audio|lyric\s*video|visuali[sz]er)|lyrics?|audio|video|hd|hq|4k|mv|m\/v)[\)\]]/gi;

const YT_CHANNEL_SUFFIX = /\s*(?:-\s*topic|vevo|official)$/i;

const REMASTER =
  /\s*(?:[-–]\s*(?:\d{4}\s*)?remaster(?:ed)?(?:\s*\d{4})?(?:\s*version)?|[\(\[](?:\d{4}\s*)?remaster(?:ed)?(?:\s*(?:\d{4}|version))*[\)\]])/gi;

const CV_BRACKETED = /\s*[\(\[（【]\s*c\.?v\.?\s*[:：.]?\s*([^\)\]）】]+)[\)\]）】]/gi;

const TIE_IN_BRACKETED =
  /\s*[\(\[（【]\s*(?:[『「"][^』」"]+[』」"]\s*より|from\s+["'『「][^"'』」]+["'』」])\s*[\)\]）】]/gi;

// "with" ONLY inside brackets/parens so "With or Without You" is never corrupted.
const FEAT_BRACKETED = /\s*[\(\[]\s*(?:feat\.?|ft\.?|featuring|with)\s+([^\)\]]+)[\)\]]/i;
const FEAT_INLINE = /\s+(?:feat\.?|ft\.?|featuring)\s+(.+)$/i;

const VERSION_BRACKETED =
  /\s*[\(\[]\s*([^\)\]]*?(?:remix|live|acoustic|instrumental|sped\s*up|slowed(?:\s*\+\s*reverb)?|radio\s*edit|extended\s*mix|edit|mix|version|cover|karaoke|unplugged)[^\)\]]*)\s*[\)\]]/i;

const VERSION_DASHED =
  /\s*[-–]\s*([^-–]*?(?:remix|live|acoustic|instrumental|sped\s*up|slowed(?:\s*\+\s*reverb)?|radio\s*edit|extended\s*mix|edit|mix|version|cover|karaoke|unplugged)[^-–]*)$/i;

const YOUTUBE_PACKAGES = new Set([
  "com.google.android.youtube",
  "app.revanced.android.youtube",
  "app.rvx.android.youtube",
  "app.revanced.android.apps.youtube",
  "com.google.android.apps.youtube.music",
  "app.revanced.android.apps.youtube.music",
  "app.rvx.android.apps.youtube.music",
  "org.schabi.newpipe",
]);

export const CJK_RE = /[\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}\p{Script=Hangul}]/u;
export const JAPANESE_RE = /[\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}]/u;

export interface NormalizedTrack {
  artistQuery: string;
  titleBase: string;
  versionTag: string | null;
  featured: string[];
}

export interface ExpandedSearchQueries {
  norm: NormalizedTrack;
  artistVariants: string[];
  titleVariants: string[];
  hasJapanese: boolean;
}

function normalizePunctuation(value: string): string {
  return value
    .normalize("NFKC")
    .replace(/[\u2018\u2019\u201A\u201B\u2032]/g, "'")
    .replace(/[\u201C\u201D\u201E\u201F]/g, '"')
    .replace(/\s+/g, " ")
    .trim();
}

export function stripAccents(value: string): string {
  return value
    .normalize("NFD")
    .replace(/\p{Diacritic}/gu, "")
    .normalize("NFC");
}

function splitFeaturedNames(raw: string): string[] {
  return raw
    .split(/\s*(?:,|&|\band\b|\bx\b)\s*/i)
    .map((s) => s.trim())
    .filter((s) => s.length > 0);
}

/**
 * Splits bilingual titles such as "旅の途中 - Tabi no Tochuu" into
 * ["旅の途中 - Tabi no Tochuu", "旅の途中", "Tabi no Tochuu"].
 */
export function splitBilingualTitle(titleBase: string): string[] {
  const out = [titleBase];
  const idx = titleBase.indexOf(" - ");
  if (idx > 0) {
    const left = titleBase.slice(0, idx).trim();
    const right = titleBase.slice(idx + 3).trim();
    const leftCjk = CJK_RE.test(left);
    const rightCjk = CJK_RE.test(right);
    const leftLatin = /[A-Za-z]/.test(left);
    const rightLatin = /[A-Za-z]/.test(right);
    if (left && right && ((leftCjk && rightLatin) || (rightCjk && leftLatin))) {
      out.push(left, right);
    }
  }
  return out;
}

export function normalizeTrack(
  rawArtist: string,
  rawTitle: string,
  sourcePkg?: string | null,
): NormalizedTrack {
  let artist = normalizePunctuation(rawArtist);
  let title = normalizePunctuation(rawTitle);
  const hadYtChannelSuffix = YT_CHANNEL_SUFFIX.test(artist);
  artist = artist.replace(YT_CHANNEL_SUFFIX, "").trim();

  // Strip voice-actor tags from artist (e.g., "渡辺早季(CV:種田梨沙)" -> "渡辺早季").
  artist = artist.replace(CV_BRACKETED, " ").replace(/\s+/g, " ").trim();

  // Strip noise tags and anime/soundtrack tie-in suffixes first.
  title = title.replace(NOISE_BRACKETED, " ").replace(TIE_IN_BRACKETED, " ").replace(/\s+/g, " ").trim();

  // On YouTube / NewPipe, split "Artist - Title" when artist looks like a channel name or matches prefix.
  const isYt = sourcePkg ? YOUTUBE_PACKAGES.has(sourcePkg) : false;
  if ((isYt || hadYtChannelSuffix) && title.includes(" - ")) {
    const idx = title.indexOf(" - ");
    const prefix = title.slice(0, idx).trim();
    const rest = title.slice(idx + 3).trim();
    const prefixLower = stripAccents(prefix).toLowerCase();
    const artistLower = stripAccents(artist).toLowerCase();
    const looksLikeChannelSplit =
      hadYtChannelSuffix ||
      artist.length === 0 ||
      artistLower.includes(prefixLower) ||
      prefixLower.includes(artistLower);
    if (looksLikeChannelSplit && prefix.length > 0 && rest.length > 0) {
      artist = prefix;
      title = rest;
    }
  }

  // Strip remaster tags.
  title = title.replace(REMASTER, " ").replace(/\s+/g, " ").trim();

  // Extract featured artists (do NOT strip leading "With " outside brackets).
  const featured: string[] = [];
  const featBracketMatch = title.match(FEAT_BRACKETED);
  if (featBracketMatch) {
    featured.push(...splitFeaturedNames(featBracketMatch[1]));
    title = title.replace(FEAT_BRACKETED, " ").replace(/\s+/g, " ").trim();
  }
  const featInlineMatch = title.match(FEAT_INLINE);
  if (featInlineMatch) {
    featured.push(...splitFeaturedNames(featInlineMatch[1]));
    title = title.replace(FEAT_INLINE, " ").replace(/\s+/g, " ").trim();
  }

  // Extract version tag (preserve it for scoring — never silently drop remix/live/sped up).
  let versionTag: string | null = null;
  const verBracketMatch = title.match(VERSION_BRACKETED);
  if (verBracketMatch) {
    versionTag = verBracketMatch[1].trim();
    title = title.replace(VERSION_BRACKETED, " ").replace(/\s+/g, " ").trim();
  } else {
    const verDashMatch = title.match(VERSION_DASHED);
    if (verDashMatch) {
      versionTag = verDashMatch[1].trim();
      title = title.replace(VERSION_DASHED, " ").replace(/\s+/g, " ").trim();
    }
  }

  // Also remove any leftover trailing noise / tie-in brackets after version stripping.
  title = title.replace(NOISE_BRACKETED, " ").replace(TIE_IN_BRACKETED, " ").replace(/\s+/g, " ").trim();

  return {
    artistQuery: artist,
    titleBase: title,
    versionTag,
    featured,
  };
}

export function expandSearchQueries(
  rawArtist: string,
  rawTitle: string,
  sourcePkg?: string | null,
): ExpandedSearchQueries {
  const norm = normalizeTrack(rawArtist, rawTitle, sourcePkg);
  const artistSet = new Set<string>();
  if (norm.artistQuery) artistSet.add(norm.artistQuery);

  const normalizedRawArtist = normalizePunctuation(rawArtist);
  let match: RegExpExecArray | null;
  const cvRe = new RegExp(CV_BRACKETED.source, "gi");
  while ((match = cvRe.exec(normalizedRawArtist)) !== null) {
    const actor = match[1]?.trim();
    if (actor) artistSet.add(actor);
  }

  const titleVariants = splitBilingualTitle(norm.titleBase);
  const hasJapanese = JAPANESE_RE.test(`${rawArtist} ${rawTitle}`);
  return {
    norm,
    artistVariants: Array.from(artistSet),
    titleVariants,
    hasJapanese,
  };
}
