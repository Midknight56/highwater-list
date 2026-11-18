// Simple vector scenes in the palette, drawn by the build (11c). No stock art, no brand marks.
const W = 'var(--main)', D = 'var(--device)', C = 'var(--cloud)', L = 'var(--line)', T = 'var(--text)', S = 'var(--surface)', R = 'var(--raised)';

const wave = (y: number, w: number) => {
  let d = `M0 ${y}`;
  for (let x = 0; x < w; x += 48) d += ` q12 -3 24 0 t24 0`;
  return d;
};

export function Mark() {
  return (
    <svg class="mark-icon" viewBox="0 0 64 64" aria-hidden="true">
      <path d="M10 30 L32 12 L54 30 V54 H10 Z" fill="none" stroke={T} stroke-width="4" stroke-linejoin="round" />
      <path d="M18 24 h12 M18 30 h16 M18 36 h10" stroke={T} stroke-width="3" stroke-linecap="round" opacity=".85" />
      <path d="M6 42 q6.5 -4 13 0 t13 0 t13 0 t13 0" fill="none" stroke={W} stroke-width="4" stroke-linecap="round" />
    </svg>
  );
}

export function WetRoom() {
  return (
    <svg viewBox="0 0 240 150" class="art" aria-hidden="true">
      <rect x="10" y="20" width="220" height="120" rx="10" fill={S} stroke={L} stroke-width="2" />
      <rect x="10" y="95" width="220" height="45" rx="0" fill={R} />
      <path d={wave(95, 230)} transform="translate(10 0)" fill="none" stroke={W} stroke-width="3" />
      <rect x="30" y="60" width="60" height="40" rx="6" fill="none" stroke={T} stroke-width="3" />
      <rect x="150" y="50" width="40" height="55" rx="4" fill="none" stroke={T} stroke-width="3" />
      <rect x="95" y="30" width="56" height="100" rx="10" fill="var(--bg)" stroke={W} stroke-width="4" />
      <path d="M105 50 h36 M105 62 h28 M105 74 h32" stroke={T} stroke-width="3" stroke-linecap="round" />
    </svg>
  );
}

export function PhotoRows({ device = true }: { device?: boolean }) {
  return (
    <svg viewBox="0 0 240 150" class="art" aria-hidden="true">
      <rect x="40" y="10" width="160" height="70" rx="8" fill={R} stroke={L} stroke-width="2" />
      <circle cx="80" cy="40" r="12" fill="none" stroke={T} stroke-width="3" />
      <path d="M50 75 l40 -25 l30 18 l25 -15 l45 22" fill="none" stroke={T} stroke-width="3" />
      {[0, 1, 2].map((i) => <rect key={i} x="40" y={90 + i * 18} width="110" height="12" rx="4" fill={S} stroke={L} />)}
      <rect x="158" y="92" width="44" height="14" rx="7" fill={device ? D : C} />
    </svg>
  );
}

export function TwoBoxes() {
  return (
    <svg viewBox="0 0 240 150" class="art" aria-hidden="true">
      <rect x="20" y="70" width="70" height="60" rx="8" fill={S} stroke={C} stroke-width="3" />
      {[0, 1, 2].map((i) => <path key={i} d={`M32 ${86 + i * 14} h46`} stroke={T} stroke-width="3" stroke-linecap="round" />)}
      <rect x="110" y="20" width="110" height="110" rx="10" fill={S} stroke={D} stroke-width="3" />
      {[0, 1, 2, 3].map((i) => <rect key={i} x={122 + (i % 2) * 50} y={32 + Math.floor(i / 2) * 50} width="40" height="40" rx="6" fill={R} />)}
      <path d="M90 100 h14" stroke={W} stroke-width="3" stroke-dasharray="4 4" />
    </svg>
  );
}

export function EmptyRoom() {
  return (
    <svg viewBox="0 0 200 110" class="art sm" aria-hidden="true">
      <path d="M20 100 V30 L100 8 L180 30 V100 Z" fill={S} stroke={L} stroke-width="2" />
      <rect x="80" y="55" width="40" height="45" rx="4" fill={R} />
      <path d={wave(80, 160)} transform="translate(20 0)" fill="none" stroke={W} stroke-width="3" />
      <circle cx="150" cy="45" r="10" fill="none" stroke={W} stroke-width="3" />
    </svg>
  );
}

export function Booklet() {
  return (
    <svg viewBox="0 0 200 110" class="art xs" aria-hidden="true">
      <rect x="60" y="10" width="80" height="95" rx="6" fill={S} stroke={L} stroke-width="2" />
      {[0, 1, 2, 3, 4].map((i) => <path key={i} d={`M72 ${28 + i * 14} h${i % 2 ? 44 : 56}`} stroke={T} stroke-width="3" stroke-linecap="round" />)}
      <path d="M48 60 q8 -4 16 0 t16 0 t16 0 t16 0 t16 0 t16 0" fill="none" stroke={W} stroke-width="3" />
    </svg>
  );
}

/** One line icon per room kind (the room blocks on S3). Drawn here, in the palette; no stock icons. */
const ROOM_PATHS: Record<string, string> = {
  living_room: 'M8 30 v-8 a4 4 0 0 1 4 -4 h24 a4 4 0 0 1 4 4 v8 M6 30 h36 v8 H6 Z M10 38 v4 M38 38 v4',
  kitchen: 'M10 20 h28 v6 a8 8 0 0 1 -8 8 h-12 a8 8 0 0 1 -8 -8 Z M38 22 h4 M16 14 v-4 M24 14 v-6 M32 14 v-4',
  bedroom: 'M6 38 V14 M6 30 h36 v8 M42 38 V28 a6 6 0 0 0 -6 -6 H20 v8 M10 26 a4 4 0 1 0 8 0 a4 4 0 1 0 -8 0',
  bathroom: 'M6 24 h36 v6 a10 10 0 0 1 -10 10 H16 A10 10 0 0 1 6 30 Z M10 24 V12 a4 4 0 0 1 8 0 M14 40 l-2 4 M34 40 l2 4',
  dining_room: 'M8 22 h32 M12 22 v18 M36 22 v18 M16 16 q8 -8 16 0',
  office: 'M8 12 h32 v18 H8 Z M20 30 v6 M28 30 v6 M14 38 h20',
  garage: 'M6 20 L24 8 L42 20 V42 H6 Z M12 26 h24 M12 32 h24 M12 38 h24',
};
export function RoomIcon({ kind }: { kind: string }) {
  const d = ROOM_PATHS[kind] ?? 'M8 24 L24 10 L40 24 V40 H8 Z M20 40 V30 h8 v10';
  return (
    <svg class="room-icon" viewBox="0 0 48 48" aria-hidden="true">
      <path d={d} fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round" stroke-linejoin="round" />
    </svg>
  );
}

/** The camera line icon of the photo slot (S7). */
export function Camera() {
  return (
    <svg class="room-icon" viewBox="0 0 48 48" aria-hidden="true">
      <path d="M6 16 h8 l4 -6 h12 l4 6 h8 v24 H6 Z M16 27 a8 8 0 1 0 16 0 a8 8 0 1 0 -16 0" fill="none" stroke="currentColor" stroke-width="3" stroke-linejoin="round" />
    </svg>
  );
}

