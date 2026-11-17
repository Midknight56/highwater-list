// Spec 6k. A guard on every text that could go to the cloud, and on every PDF page before S13 shows it.

export interface PersonalValues {
  insured_name?: string;
  address?: string;
  policy_number?: string;
  claim_number?: string;
}

const EMAIL = /[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/;
const PHONE = /\+?\d(?:[\s.()-]*\d){9,}/;
const PAGE_POLICY = /policy\s*(number|no\.?|#)\s*[:-]?\s*([A-Z0-9][A-Z0-9\- ]{4,})/gi;
const PAGE_INSURED = /named insured\s*[:-]\s*\S+/i;

function escape(s: string): string {
  return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

export type PersonalReason = 'value' | 'email' | 'phone' | 'page_label';

export function personalReason(text: string, values: PersonalValues, kind: 'text' | 'page' = 'text'): PersonalReason | null {
  const low = (text ?? '').toLowerCase();
  const has = (v?: string) => !!v && v.trim() !== '' && low.includes(v.trim().toLowerCase());
  const firstLine = (values.address ?? '').split(/\r?\n/)[0];
  if (has(values.policy_number) || has(values.claim_number) || has(firstLine)) return 'value';
  for (const w of (values.insured_name ?? '').split(/[^\p{L}\p{N}'-]+/u)) {
    if (w.length < 3) continue;
    const word = new RegExp(`(^|[^\\p{L}\\p{N}])${escape(w.toLowerCase())}($|[^\\p{L}\\p{N}])`, 'u');
    if (word.test(low)) return 'value';
  }
  if (EMAIL.test(text)) return 'email';
  if (PHONE.test(text)) return 'phone';
  if (kind === 'page') {
    for (const m of text.matchAll(PAGE_POLICY)) if (/\d/.test(m[2])) return 'page_label';
    if (PAGE_INSURED.test(text)) return 'page_label';
  }
  return null;
}

export function personalHit(text: string, values: PersonalValues, kind: 'text' | 'page' = 'text'): boolean {
  return personalReason(text, values, kind) !== null;
}
