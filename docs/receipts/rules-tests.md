# Firestore rules tests (T13)

Run on 17 Nov 2026 with the Firestore emulator (Firebase CLI 15.36.0, Java 25 from Android Studio, because
the CLI answered "firebase-tools no longer supports Java version before 21" with Java 17).

| Run | Rules file | Result |
| --- | --- | --- |
| Fail first | `tools/rules-test/allow-all.rules` (every read and write allowed) | 67 failed, 9 passed of 76 |
| Real | `firebase/firestore.rules` | 76 passed of 76 |

The 9 that pass on the allow all file are the cases that expect a write to be allowed (five valid creates, four
valid updates). Every refusal case failed there, so each one tests the rules and not the harness.

Covered for claim, room, item, card and job: a valid create, a valid update with revision plus one, a stale revision,
a changed `id` and `created_at`, a wrong type, a missing key, an extra key (`insured_name`), a bad UUID, bad enums,
another user reading, writing and deleting, no sign in. Also each money cap and cap plus one (unit, quantity, insurer
paid, card amount), an item whose room does not exist, a room with no claim, an estimate with low over high, a checked
estimate, a confirmed item with no damage state, an item that is its own double, 13 photo links, a quote only card in
use, a cloud card with no quote, a claim at any id but the fixed one, and paths outside the claim tree.

Rules parity (`tools/rules-parity.test.ts`): each `keysExact` list equals the `required` list of its schema; the test
also proves it catches a dropped key and a renamed key.

Command: `npm run test:rules` (finds a Java 21 or newer by itself).
