export function normalizeRawKeyPart(value: string): string {
  return value.normalize("NFKC").toLowerCase().replace(/\s+/g, " ").trim();
}

export async function computeRawKeyHex(artist: string, title: string): Promise<string> {
  const canonical = `${normalizeRawKeyPart(artist)}\u001f${normalizeRawKeyPart(title)}`;
  const bytes = new TextEncoder().encode(canonical);
  const digest = await globalThis.crypto.subtle.digest("SHA-256", bytes);
  const arr = new Uint8Array(digest);
  let hex = "";
  for (let i = 0; i < arr.length; i += 1) {
    hex += arr[i].toString(16).padStart(2, "0");
  }
  return hex;
}
