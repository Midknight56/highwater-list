# App Check proof

Output of the kit tool `appcheck_proof.mjs`, 17 Nov 2026 (UTC -05:00):

```
appcheck_proof 2026-11-17T21:39:52.888Z model gemini-3.5-flash-lite
highwater-list: no App Check token -> HTTP 401 "Firebase App Check token is invalid."
highwater-list: exchangeDebugToken -> HTTP 200 ttl 3600s
highwater-list: with App Check token -> HTTP 200 "ready" modelVersion gemini-3.5-flash-lite
result: PASS

appcheck_proof 2026-11-17T21:39:54.590Z model gemini-4-hydrogen
highwater-list: no App Check token -> HTTP 401 "Firebase App Check token is invalid."
highwater-list: exchangeDebugToken -> HTTP 200 ttl 3600s
highwater-list: with App Check token -> HTTP 200 "ready" modelVersion gemini-4-hydrogen
result: PASS

appcheck_proof 2026-11-17T21:44:27.451Z model gemini-3.8-flash
highwater-list: no App Check token -> HTTP 401 "Firebase App Check token is invalid."
highwater-list: exchangeDebugToken -> HTTP 200 ttl 3600s
highwater-list: with App Check token -> HTTP 503 "Deadline expired before operation could complete." modelVersion -
result: FAIL
```
