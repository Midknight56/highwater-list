// A photo thumbnail from the owner store. Shows a category glyph when the row has no photo.
import { useEffect, useState } from 'preact/hooks';
import { app } from '../app/core';
import { blobUrl } from '../data/photos';

const GLYPH: Record<string, string> = {
  electronics: 'TV', appliances: 'AP', furniture: 'FU', kitchenware: 'KI', clothing_shoes: 'CL', bedding_linens: 'BE',
  tools_garden: 'TO', sports_outdoor: 'SP', toys_games: 'TY', books_media_software: 'BK', jewelry_watches: 'JW',
  art_antiques: 'AR', cash_papers: 'CA', food_pantry: 'FO', other: 'OT',
};

export function useBlobUrl(key: string | null | undefined) {
  const [url, setUrl] = useState<string | null>(null);
  useEffect(() => {
    let live = true;
    let made: string | null = null;
    if (key) blobUrl(app.store, key).then((u) => { made = u; if (live) setUrl(u); else if (u) URL.revokeObjectURL(u); });
    else setUrl(null);
    return () => { live = false; if (made) URL.revokeObjectURL(made); };
  }, [key]);
  return url;
}

export function Thumb({ photoId, category, size = 48 }: { photoId?: string | null; category?: string; size?: number }) {
  const meta = photoId ? app.state.photos.find((p) => p.id === photoId) : undefined;
  const url = useBlobUrl(meta?.thumb_file);
  if (url) return <img class="thumb" src={url} width={size} height={size} alt="" style={{ width: size, height: size }} />;
  return <span class="thumb glyph" aria-hidden="true" style={{ width: size, height: size }}>{GLYPH[category ?? 'other'] ?? 'OT'}</span>;
}
