// Spec 6i. Four counts block "Ready to send"; condition and photo lines are shown but do not block.

export interface ReadyItem {
  confirmed: boolean;
  price_state: string;
  price_checked: boolean;
  age_years: number | null;
  condition: string | null;
  photo_ids: string[];
}

export function readyCheck(items: ReadyItem[], pairs: number) {
  const live = items.filter((i) => i.confirmed);
  const unconfirmed = items.length - live.length;
  const unchecked_price = live.filter((i) => i.price_state !== 'confirmed' || !i.price_checked).length;
  const no_age = live.filter((i) => i.age_years == null).length;
  const no_condition = live.filter((i) => i.condition == null).length;
  const no_photo = live.filter((i) => i.photo_ids.length === 0).length;
  const empty = items.length === 0;
  const ready = !empty && unconfirmed === 0 && unchecked_price === 0 && no_age === 0 && pairs === 0;
  return { unconfirmed, unchecked_price, no_age, pairs, no_condition, no_photo, ready, empty };
}
