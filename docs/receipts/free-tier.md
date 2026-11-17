# Free cloud model limits for this project

Read 17 Nov 2026, about 4:39 PM (UTC -05:00), from the Service Usage API for project `highwater-list`
(`generate_content_free_tier_requests`, each bucket's `effectiveLimit`, with the kit tool `read_quotas.py`).

| Model | Requests a day | Requests a minute | Input tokens a minute |
| --- | --- | --- | --- |
| `gemini-3.5-flash-lite` | 500 | 15 | 250,000 |
| `gemini-4-hydrogen` | 20 | 5 | 250,000 |
| `gemini-3.8-flash` | 20 | 5 | 250,000 |

Daily limits reset at midnight Pacific time (https://aistudio.google.com/docs/rate-limits).

So the model with the largest daily limit goes first in both lists:

| Remote Config key | Value |
| --- | --- |
| `cloud_models_light` (F1 crop, F8, text fallbacks) | `gemini-3.5-flash-lite,gemini-3.8-flash` |
| `cloud_models_heavy` (F4 booklet) | `gemini-3.5-flash-lite,gemini-4-hydrogen,gemini-3.8-flash` |

This app has no second reader.

## Live Remote Config

Published with `firebase deploy --only remoteconfig` and read back with `firebase remoteconfig:get` and
`remoteconfig:versions:list`: version 2, updated 17 Nov 2026 4:48 PM (UTC -05:00). `cloud_enabled` default `false`,
`true` only under `cloud_allow_region` = `device.country in ['us', 'ca', 'au', 'nz', 'jm']`. Both lists as above.

## One real call per model, with App Check

The kit tool `appcheck_proof.mjs`, prompt "Reply with the single word: ready". Full output in `appcheck-proof.md`.

| Model | No token | With token |
| --- | --- | --- |
| `gemini-3.5-flash-lite` | HTTP 401 "Firebase App Check token is invalid." | HTTP 200 "ready", modelVersion `gemini-3.5-flash-lite` |
| `gemini-4-hydrogen` | HTTP 401 | HTTP 200 "ready", modelVersion `gemini-4-hydrogen` |
| `gemini-3.8-flash` | HTTP 401 | HTTP 503 "Deadline expired before operation could complete." at 4:44 PM and 4:47 PM |

Control: the same `gemini-3.8-flash` call on project `signed-first-mk` at about 4:50 PM also answered HTTP 503 with
the same words, so the fault is on the model side, not in this project. `gemini-3.8-flash` is last in both lists, so
the app does not depend on it; the queue's 503 rule retries it later. Not yet proven with a 200.
