# Privacy

Highwater List helps you list what a storm took from your home. This page says what the app stores, what a model can
receive, and how to delete it.

## What the app stores

On your device (the browser's own storage for this site):

- Your claim, rooms, items, rule cards and cloud jobs.
- Your photos. They stay on the device unless you send one crop to the cloud after a yes.
- Your personal policy page (name, address, policy and claim numbers, limits). It never leaves the device.
- Your policy booklet pages while a booklet read waits or runs.
- Your settings: the tour, your yes for each kind of cloud send, the Cloud help and Sync my list switches, and your
  two Cloud help answers (18 or older, and where you live).
- The ledger of model calls: for each call, the feature, which side answered, the model, how long it took, the bytes
  sent and the time of the call. It holds no text.
- What goes up: your last 50 cloud sends, each with the feature, the model, the size and the exact words sent, so
  **More**, **What goes up** can show them.
- The event list described below.

In your own account space in Google Firebase (Cloud Firestore), while **Sync my list** is on, so another device
signed in as you shows the same list:

- Your claim, rooms, items and rule cards.
- For each cloud job: its kind, state, size, tries and times. The pages and words it sends stay on the device.
- Never your photos and never your personal policy page.

The app signs you in with a guest account the first time it opens. You can link a Google account in **More**,
**Account**.

## What a model can receive

- A model on your device reads your photo or words on the device. Nothing leaves it.
- A cloud model receives only what the **What goes up** sheet shows, after you say yes: a typed line, a reviewed
  crop of a photo, item names for price ranges, or the booklet pages you picked.
- Your personal policy page is never sent to any model. A typed line that holds a value from that page stays on the
  device.
- Every number in your list, your totals and your letter is worked out by code, not by a model.
- Cloud help is offered only in the United States, Canada, Australia, New Zealand and Jamaica, and only to people
  18 or older.

## Delete your data

**More**, **Delete my data** removes the list on this device and in your account, and the guest account. It asks
you to type "Delete this list" first. If the delete stops part way, the app finishes it the next time it opens.

## Events

The app keeps a list of the last 500 events in memory while it is open. It is never saved or sent anywhere: Google
Analytics is not turned on. No event holds a name, an address, an amount, a price, any text you typed, a time of
day, or any id. Each value is a whole number from 0 to 999 or one of the fixed words below. A larger number is
cut to 999.

| Event | Values |
| --- | --- |
| `tour_start` | skipped: 0, 1 |
| `tour_end` | skipped: 0, 1 |
| `claim_create` | cause: hurricane, flood, wind, fire, other; home_kind: house, apartment, other |
| `room_add` | kind: living_room, kitchen, bedroom, bathroom, dining_room, office, garage, basement, laundry, outdoor, storage, other |
| `photo_read_start` | source: device, cloud, none; rows: 0 to 999; ms: lt1s, 1to5s, 5to20s, 20to60s, gt60s; ok: 0, 1 |
| `photo_read_end` | source: device, cloud, none; rows: 0 to 999; ms: lt1s, 1to5s, 5to20s, 20to60s, gt60s; ok: 0, 1 |
| `line_read_start` | source: device, cloud, builtin; rows: 0 to 999; ms: lt1s, 1to5s, 5to20s, 20to60s, gt60s; ok: 0, 1 |
| `line_read_end` | source: device, cloud, builtin; rows: 0 to 999; ms: lt1s, 1to5s, 5to20s, 20to60s, gt60s; ok: 0, 1 |
| `note_write_start` | source: device, cloud, builtin, none, unknown; ms: lt1s, 1to5s, 5to20s, 20to60s, gt60s; ok: 0, 1 |
| `note_write_end` | source: device, cloud, builtin, none, unknown; ms: lt1s, 1to5s, 5to20s, 20to60s, gt60s; ok: 0, 1 |
| `booklet_start` | pages: 0 to 999; kept: 0 to 999; dropped: 0 to 999; state: done, failed, waiting_quota |
| `booklet_end` | pages: 0 to 999; kept: 0 to 999; dropped: 0 to 999; state: done, failed, waiting_quota |
| `page_read_start` | ms: lt1s, 1to5s, 5to20s, 20to60s, gt60s; ok: 0, 1 |
| `page_read_end` | ms: lt1s, 1to5s, 5to20s, 20to60s, gt60s; ok: 0, 1 |
| `letter_start` | source: device, cloud, builtin; ms: lt1s, 1to5s, 5to20s, 20to60s, gt60s; ok: 0, 1 |
| `letter_end` | source: device, cloud, builtin; ms: lt1s, 1to5s, 5to20s, 20to60s, gt60s; ok: 0, 1 |
| `room_prompt_start` | source: device, cloud, builtin, none, unknown; shown: 0 to 999; added: 0 to 999 |
| `room_prompt_end` | source: device, cloud, builtin, none, unknown; shown: 0 to 999; added: 0 to 999 |
| `price_start` | source: device, cloud, builtin, none, unknown; rows: 0 to 999; kept: 0 to 999; ms: lt1s, 1to5s, 5to20s, 20to60s, gt60s |
| `price_end` | source: device, cloud, builtin, none, unknown; rows: 0 to 999; kept: 0 to 999; ms: lt1s, 1to5s, 5to20s, 20to60s, gt60s |
| `item_keep` | made_by: photo, line, prompt, manual, walkthrough |
| `item_drop` | made_by: photo, line, prompt, manual, walkthrough |
| `item_edit` | made_by: photo, line, prompt, manual, walkthrough |
| `item_delete` | made_by: photo, line, prompt, manual, walkthrough |
| `doubles_start` | pairs: 0 to 999; merged: 0 to 999 |
| `doubles_end` | pairs: 0 to 999; merged: 0 to 999 |
| `rule_use` | kind: sub_limit, deadline, deductible, valuation, duty |
| `rule_not_mine` | kind: sub_limit, deadline, deductible, valuation, duty |
| `export_start` | format: pdf, csv, letter; rows: 0 to 999; ok: 0, 1 |
| `export_end` | format: pdf, csv, letter; rows: 0 to 999; ok: 0, 1 |
| `offer_check_start` | rows_with_paid: 0 to 999; flat_flag: 0, 1 |
| `offer_check_end` | rows_with_paid: 0 to 999; flat_flag: 0, 1 |
| `model_get_start` | platform: web, android; ok: 0, 1 |
| `model_get_end` | platform: web, android; ok: 0, 1 |
| `model_state` | platform: web, android, ios; state: no_api, unavailable, downloadable, downloading, available, error |
| `preview_send` | feature: f1, f2, f3, f4, f5, f6, f7, f8; kind: text, photo, pdf |
| `preview_not_now` | feature: f1, f2, f3, f4, f5, f6, f7, f8; kind: text, photo, pdf |
| `cloud_switch` | on: 0, 1 |
| `sync_switch` | on: 0, 1 |
| `consent_start` | feature: f1, f2, f3, f4, f5, f6, f7, f8; kind: text, photo, pdf; result: send, not_now, cancel |
| `consent_end` | feature: f1, f2, f3, f4, f5, f6, f7, f8; kind: text, photo, pdf; result: send, not_now, cancel |
| `crop_review_start` | result: send, not_now |
| `crop_review_end` | result: send, not_now |
| `limit_scope_start` | scope: selected_items, whole_claim; ok: 0, 1 |
| `limit_scope_end` | scope: selected_items, whole_claim; ok: 0, 1 |
| `save_copy_start` | ok: 0, 1 |
| `save_copy_end` | ok: 0, 1 |
| `restore_start` | ok: 0, 1 |
| `restore_end` | ok: 0, 1 |
| `wait_cloud_shown` | feature: f1, f2, f3, f4, f5, f6, f7, f8 |
| `job_wait` | kind: booklet, prices, photo_read; reason: schema, not_json, empty, ids, digits, quote, amount, timing, personal, length, paragraphs, words, unknown_slot, missing_slot, estimate_slot, forbidden, stale, offline, http_429, http_503, http_401, http_403, http_413, check_failed, unknown |
| `job_done` | kind: booklet, prices, photo_read; reason: schema, not_json, empty, ids, digits, quote, amount, timing, personal, length, paragraphs, words, unknown_slot, missing_slot, estimate_slot, forbidden, stale, offline, http_429, http_503, http_401, http_403, http_413, check_failed, unknown |
| `job_fail` | kind: booklet, prices, photo_read; reason: schema, not_json, empty, ids, digits, quote, amount, timing, personal, length, paragraphs, words, unknown_slot, missing_slot, estimate_slot, forbidden, stale, offline, http_429, http_503, http_401, http_403, http_413, check_failed, unknown |
| `link_start` | provider: google, apple; ok: 0, 1; choice: account, this |
| `link_end` | provider: google, apple; ok: 0, 1; choice: account, this |
| `sign_out_start` | ok: 0, 1 |
| `sign_out_end` | ok: 0, 1 |
| `delete_data_start` | ok: 0, 1 |
| `delete_data_end` | ok: 0, 1 |
| `walkthrough_load_start` | ok: 0, 1 |
| `walkthrough_load_end` | ok: 0, 1 |
| `check_reject` | feature: f1, f2, f3, f4, f5, f6, f7, f8; reason: schema, not_json, empty, ids, digits, quote, amount, timing, personal, length, paragraphs, words, unknown_slot, missing_slot, estimate_slot, forbidden, stale, offline, http_429, http_503, http_401, http_403, http_413, check_failed, unknown |
| `error_shown` | code: offline, http_429, http_503, http_401, http_403, http_413, check_failed, unknown, device_busy, device_quota, save_failed |
