// Spec 6f. Normal names and doubles.

const DROP = new Set(['a', 'an', 'the', 'of', 'my', 'our', 'old', 'new']);

function singular(w: string): string {
  if (w.length <= 3) return w;
  if (w.endsWith('ies')) return w.slice(0, -3) + 'y';
  if (w.endsWith('es')) {
    const stem = w.slice(0, -2);
    if (/(s|x|z|ch|sh)$/.test(stem)) return stem;
  }
  if (w.endsWith('s') && !w.endsWith('ss')) return w.slice(0, -1);
  return w;
}

export function normal(name: string): string {
  const plain = (name ?? '')
    .toLowerCase()
    .normalize('NFKD')
    .replace(/\p{M}/gu, '')
    .replace(/[^a-z0-9]+/g, ' ')
    .trim();
  return plain
    .split(' ')
    .filter((w) => w && !DROP.has(w))
    .map(singular)
    .join(' ');
}

export function isDoublePair(a: string, b: string, sameRoom: boolean): boolean {
  return sameRoom && normal(a) !== '' && normal(a) === normal(b);
}

export interface DoubleRow {
  id: string;
  room_id: string;
  name: string;
  confirmed: boolean;
  not_double_of: string[];
  photo_ids: string[];
  made_by?: string;
}

/** Pairs waiting: same room, same normal name, neither lists the other, not from the same photo. */
export function findPairs<T extends DoubleRow>(rows: T[]): Array<[T, T]> {
  const pairs: Array<[T, T]> = [];
  const live = rows.filter((r) => r.confirmed);
  for (let i = 0; i < live.length; i++) {
    for (let j = i + 1; j < live.length; j++) {
      const a = live[i];
      const b = live[j];
      if (a.room_id !== b.room_id) continue;
      if (a.not_double_of.includes(b.id) || b.not_double_of.includes(a.id)) continue;
      if (!isDoublePair(a.name, b.name, true)) continue;
      const samePhoto = a.made_by === 'photo' && b.made_by === 'photo' && a.photo_ids.some((p) => b.photo_ids.includes(p));
      if (samePhoto) continue;
      pairs.push([a, b]);
    }
  }
  return pairs;
}
