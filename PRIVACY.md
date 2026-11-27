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
- For each cloud job: its kind, state, size, tries, which model in the list it is on, the last error code, a random
  number made for this install (so only the device that holds the request runs it), a pointer to the request saved on
  that device, and times. The pages and words it sends stay on the device.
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
- Cloud help is offered only to people 18 or older, and only in the 196 countries and territories named below.

## Every stored field

Each row is one kind of record and every field it holds. "Account" means your own space in Cloud Firestore while
**Sync my list** is on; it is always on the device too.

| Record | Where | Fields |
| --- | --- | --- |
| Claim (`claim`) | Device and account | `id`, `schema_version`, `loss_date`, `cause`, `currency`, `currency_places`, `home_kind`, `country`, `revision`, `created_at`, `updated_at` |
| Room (`room`) | Device and account | `id`, `schema_version`, `name`, `kind`, `order`, `revision`, `created_at`, `updated_at` |
| Item (`item`) | Device and account | `id`, `schema_version`, `room_id`, `name`, `brand_model`, `qty`, `category`, `age_years`, `condition`, `damage_state`, `damage_note`, `unit_price_minor`, `price_state`, `est_low_minor`, `est_high_minor`, `price_origin`, `price_checked`, `source`, `made_by`, `confirmed`, `photo_ids`, `not_double_of`, `insurer_paid_minor`, `original_words`, `revision`, `created_at`, `updated_at` |
| Rule card (`rule_card`) | Device and account | `id`, `schema_version`, `kind`, `title`, `quote`, `page`, `end_page`, `origin`, `source_id`, `source_sha256`, `quote_sha256`, `amount_text`, `timing_text`, `amount_minor`, `scope`, `item_ids`, `scope_confirmed`, `deadline_task`, `date_mode`, `days`, `counts_from`, `start_date`, `exact_due_date`, `in_use`, `edited`, `model`, `revision`, `created_at`, `updated_at` |
| Cloud job (`job`) | Device and account | `id`, `schema_version`, `kind`, `state`, `device_id`, `payload_ref`, `payload_bytes`, `attempts`, `model_index`, `next_try_at`, `last_error`, `created_at`, `updated_at` |
| A change waiting to sync (`local/change`) | Device | `schema_version`, `id`, `owner_key`, `path`, `base_sha256`, `after`, `state` |
| Your Cloud help and sync choices (`local/consent`) | Device | `schema_version`, `owner_key`, `sync_on`, `cloud_help_on`, `adult`, `current_country`, `text_features`, `file_grants`, `updated_at` |
| A delete that is under way (`local/deletion`) | Device | `schema_version`, `owner_key`, `scope`, `phase`, `started_at` |
| Where a field's value came from (`local/field_origin`) | Device | `schema_version`, `record_id`, `field`, `source`, `model`, `request_id`, `value_sha256`, `accepted` |
| The ledger of model calls (`local/ledger_entry`) | Device | `id`, `schema_version`, `attempt_id`, `work_id`, `feature`, `mode`, `source`, `model`, `outcome`, `reject_reason`, `payload_bytes`, `ms`, `at` |
| Your letter (`local/letter`) | Device | `schema_version`, `body`, `asks`, `origin`, `model`, `edited`, `updated_at` |
| A cloud request waiting to go (`local/payload`) | Device | `schema_version`, `prompt`, `attachments`, `row_ids`, `asks` |
| What goes up (`local/payload_log`) | Device | `schema_version`, `attempt_id`, `feature`, `at`, `prompt_version`, `payload_sha256`, `content_bytes`, `display_text` |
| Your personal policy page (`local/personal_page`) | Device only, never sent | `schema_version`, `insured_name`, `address`, `policy_number`, `claim_number`, `contents_limit_minor`, `deductible_minor`, `period_start`, `period_end`, `updated_at` |
| A photo (`local/photo`) | Device | `id`, `schema_version`, `room_id`, `original_file`, `original_mime`, `original_bytes`, `original_sha256`, `file`, `thumb_file`, `width`, `height`, `taken_at`, `shared_crop` |
| Your policy booklet (`local/policy_source`) | Device | `schema_version`, `id`, `source_sha256`, `file`, `original_pages`, `sent_pages`, `excluded_pages`, `status` |
| Your settings (`local/prefs`) | Device | `schema_version`, `device_id`, `tour_done`, `last_room_id`, `shown_prompts`, `paper`, `private_device` |
| A model job's own state (`local/work`) | Device | `schema_version`, `id`, `owner_key`, `claim_id`, `feature`, `phase`, `prompt_version`, `payload_sha256`, `payload_file`, `target_hashes`, `consent_hash`, `attempts`, `next_try_at`, `result_file`, `apply_cursor`, `cancelled` |

`device_id` is a random number made when the app is first opened on a device. It names no person.

## Where the cloud parts run

- Your synced list: Cloud Firestore in Google Firebase, location `nam5`, a group of Google data centres in the
  United States.
- Cloud models: the Gemini Developer API, reached through Firebase AI Logic and run by Google. It has no fixed
  region. It is the free cloud service, so the app says before each kind of send:
  "Google may use what is sent to improve its products. Do not send personal or confidential content."
- Firebase App Check checks that each cloud call comes from the real app.
- Cloud help is offered only in 196 countries and territories. These are the places on Google's list of Gemini API available regions (read 27 Nov 2026), outside the European Economic Area, Switzerland and the United Kingdom: Albania, Algeria, American Samoa, Andorra, Angola, Anguilla, Antarctica, Antigua and Barbuda, Argentina, Armenia, Aruba, Australia, Azerbaijan, Bahamas, Bahrain, Bangladesh, Barbados, Belize, Benin, Bermuda, Bhutan, Bolivia, Bosnia and Herzegovina, Botswana, Brazil, British Indian Ocean Territory, British Virgin Islands, Brunei, Burkina Faso, Burundi, Cabo Verde, Cambodia, Cameroon, Canada, Caribbean Netherlands, Cayman Islands, Central African Republic, Chad, Chile, Christmas Island, Cocos (Keeling) Islands, Colombia, Comoros, Cook Islands, Costa Rica, Curaçao, Côte d'Ivoire, Democratic Republic of the Congo, Djibouti, Dominica, Dominican Republic, Ecuador, Egypt, El Salvador, Equatorial Guinea, Eritrea, Eswatini, Ethiopia, Falkland Islands (Islas Malvinas), Faroe Islands, Fiji, Gabon, The Gambia, Georgia, Ghana, Gibraltar, Greenland, Grenada, Guam, Guatemala, Guernsey, Guinea, Guinea Bissau, Guyana, Haiti, Heard Island and McDonald Islands, Honduras, India, Indonesia, Iraq, Isle of Man, Israel, Jamaica, Japan, Jersey, Jordan, Kazakhstan, Kenya, Kiribati, Kosovo, Kuwait, Kyrgyzstan, Laos, Lebanon, Lesotho, Liberia, Libya, Madagascar, Malawi, Malaysia, Maldives, Mali, Marshall Islands, Mauritania, Mauritius, Mexico, Micronesia, Moldova, Monaco, Mongolia, Montenegro, Montserrat, Morocco, Mozambique, Namibia, Nauru, Nepal, New Caledonia, New Zealand, Nicaragua, Niger, Nigeria, Niue, Norfolk Island, North Macedonia, Northern Mariana Islands, Oman, Pakistan, Palau, Palestine, Panama, Papua New Guinea, Paraguay, Peru, Philippines, Pitcairn Islands, Puerto Rico, Qatar, Republic of the Congo, Rwanda, Saint Barthélemy, Saint Helena, Ascension and Tristan da Cunha, Saint Kitts and Nevis, Saint Lucia, Saint Pierre and Miquelon, Saint Vincent and the Grenadines, Samoa, San Marino, Saudi Arabia, Senegal, Serbia, Seychelles, Sierra Leone, Singapore, Solomon Islands, Somalia, South Africa, South Georgia and the South Sandwich Islands, South Korea, South Sudan, Sri Lanka, Sudan, Suriname, Syria, São Tomé and Príncipe, Taiwan, Tajikistan, Tanzania, Thailand, Timor Leste, Togo, Tokelau, Tonga, Trinidad and Tobago, Tunisia, Turkmenistan, Turks and Caicos Islands, Tuvalu, Türkiye, U.S. Virgin Islands, Uganda, Ukraine, United Arab Emirates, United States, United States Minor Outlying Islands, Uruguay, Uzbekistan, Vanuatu, Vatican City, Venezuela, Vietnam, Wallis and Futuna, Western Sahara, Yemen, Zambia, and Zimbabwe.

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
| `link_end` | provider: google, apple; ok: 0, 1; choice: account, this; reason: blocked, cancelled, failed |
| `sign_out_start` | ok: 0, 1 |
| `sign_out_end` | ok: 0, 1 |
| `delete_data_start` | ok: 0, 1 |
| `delete_data_end` | ok: 0, 1 |
| `walkthrough_load_start` | ok: 0, 1 |
| `walkthrough_load_end` | ok: 0, 1 |
| `check_reject` | feature: f1, f2, f3, f4, f5, f6, f7, f8; reason: schema, not_json, empty, ids, digits, quote, amount, timing, personal, length, paragraphs, words, unknown_slot, missing_slot, estimate_slot, forbidden, stale, offline, http_429, http_503, http_401, http_403, http_413, check_failed, unknown |
| `error_shown` | code: offline, http_429, http_503, http_401, http_403, http_413, check_failed, unknown, device_busy, device_quota, save_failed |
| `claim_create_start` | none |
| `claim_create_end` | result: success, failed, cancelled, blocked |
| `claim_edit_start` | none |
| `claim_edit_end` | result: success, failed, cancelled, blocked |
| `room_change_start` | action: add, rename, move, delete |
| `room_change_end` | action: add, rename, move, delete; result: success, failed, cancelled, blocked |
| `item_change_start` | action: manual, keep, drop, edit, delete; made_by: photo, line, prompt, manual, walkthrough |
| `item_change_end` | action: manual, keep, drop, edit, delete; made_by: photo, line, prompt, manual, walkthrough; result: success, failed, cancelled, blocked |
| `photo_action_start` | action: attach, view, export, remove |
| `photo_action_end` | action: attach, view, export, remove; result: success, failed, cancelled, blocked |
| `rule_change_start` | action: review, activate, deactivate; kind: sub_limit, deadline, deductible, valuation, duty |
| `rule_change_end` | action: review, activate, deactivate; kind: sub_limit, deadline, deductible, valuation, duty; result: success, failed, cancelled, blocked |
| `sync_change_start` | on: 0, 1 |
| `sync_change_end` | on: 0, 1; result: success, failed, cancelled, blocked |
| `archive_start` | action: save, restore |
| `archive_end` | action: save, restore; result: success, failed, cancelled, blocked |
| `walkthrough_start` | none |
| `walkthrough_end` | result: success, failed, cancelled, blocked |
| `job_action_start` | action: retry, cancel; kind: booklet, prices, photo_read |
| `job_action_end` | action: retry, cancel; kind: booklet, prices, photo_read; result: success, failed, cancelled, blocked |
