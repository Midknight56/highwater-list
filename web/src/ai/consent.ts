// Consent and cloud eligibility (16.A2). Plain code, so every reason is testable (T38).
import regions from '@shared/rules/cloud-regions.json';

export type TextFeature = 'F2_line' | 'F3_note' | 'F6_letter' | 'F7_room' | 'F8_price';

const TEXT_FEATURES: readonly string[] = ['F2_line', 'F3_note', 'F6_letter', 'F7_room', 'F8_price'];

/** May a yes be kept ("Do not ask again")? For typed text only, never for a photo or a PDF: the app's design. */
export const canRemember = (feature: string): boolean => TEXT_FEATURES.includes(feature);
export interface Consent {
  schema_version: 1;
  owner_key: string;
  sync_on: boolean;
  cloud_help_on: boolean;
  adult: 'yes' | 'no' | 'unknown';
  current_country: string | null;
  text_features: TextFeature[];
  file_grants: Array<{ work_id: string; payload_sha256: string; prompt_version: number; granted_at: string }>;
  updated_at: string;
}

/** Defaults of 16.A2, except sync, which the table at the top of section 16 sets on (decision 42). */
export function defaultConsent(ownerKey: string, now: string): Consent {
  return { schema_version: 1, owner_key: ownerKey, sync_on: true, cloud_help_on: false, adult: 'unknown', current_country: null, text_features: [], file_grants: [], updated_at: now };
}

export const REGION_CODES: string[] = (regions as { codes: string[] }).codes.map((c) => c.toUpperCase());

export type Closed = 'owner' | 'off' | 'age' | 'country_missing' | 'fetch' | 'release_off' | 'country' | 'allowed_list';

export interface Gate {
  ownerKey: string;
  activeOwner: string;
  consent: Consent;
  /** A Remote Config fetch succeeded in this foreground session. */
  freshFetch: boolean;
  /** The fetched `cloud_enabled` (false when not fetched). */
  cloudEnabled: boolean;
  /** The fetched `cloud_allowed_countries`, raw. */
  allowedRaw: string | undefined;
}

/** The first check that keeps the cloud closed, in the order of 16.A2, or null when it is open. */
export function cloudClosed(g: Gate): Closed | null {
  if (g.ownerKey !== g.activeOwner || g.consent.owner_key !== g.activeOwner) return 'owner';
  if (!g.consent.cloud_help_on) return 'off';
  if (g.consent.adult !== 'yes') return 'age';
  if (!g.consent.current_country) return 'country_missing';
  if (!g.freshFetch) return 'fetch';
  if (!g.cloudEnabled) return 'release_off';
  const country = g.consent.current_country.toUpperCase();
  if (!REGION_CODES.includes(country)) return 'country';
  let allowed: unknown;
  try { allowed = JSON.parse(g.allowedRaw ?? ''); } catch { return 'allowed_list'; }
  if (!Array.isArray(allowed) || !allowed.every((c) => typeof c === 'string')) return 'allowed_list';
  const fetched = allowed.map((c: string) => c.toUpperCase()).sort().join(',');
  if (fetched !== [...REGION_CODES].sort().join(',')) return 'allowed_list';
  return null;
}

export const CLOSED_WORDS: Record<Closed, string> = {
  owner: 'more.cloud_reason_none',
  off: 'err.cloud_help_off',
  age: 'more.cloud_reason_age',
  country_missing: 'more.cloud_reason_none',
  fetch: 'more.cloud_reason_fetch',
  release_off: 'more.cloud_reason_off',
  country: 'more.cloud_reason_country',
  allowed_list: 'more.cloud_reason_off',
};

/** A consent fingerprint: the record and the frozen payload. A new record revokes old hashes. */
export async function consentHash(c: Consent, payloadSha: string, sha: (s: string) => Promise<string>): Promise<string> {
  return sha(JSON.stringify({ c: { ...c, file_grants: c.file_grants.length }, p: payloadSha }));
}
