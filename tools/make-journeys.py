"""Writes shared/fixtures/journeys/R01.json to R48.json (spec 16.A12). Each file: the trigger, the required result,
the layer that proves it (logic, rules, app, platform) and, for logic cases, the data a golden runner checks on every
platform. Run from the repo root."""
import json, os

OUT = 'shared/fixtures/journeys'
os.makedirs(OUT, exist_ok=True)
U = lambda n: f'00000000-0000-4000-8000-{n:012d}'


def item(n, room, name, qty, unit, created='2026-11-17T12:00:00.000Z', **k):
    base = {'id': U(n), 'room_id': room, 'name': name, 'brand_model': '', 'qty': qty, 'category': 'other', 'age_years': 1,
            'condition': 'good', 'damage_state': 'damaged', 'damage_note': '', 'unit_price_minor': unit, 'price_state': 'confirmed',
            'est_low_minor': None, 'est_high_minor': None, 'price_origin': 'typed', 'price_checked': True, 'confirmed': True,
            'photo_ids': [], 'created_at': created}
    base.update(k)
    return base


J = {
    'R01': ('First online start; failed Remote Config fetch; cloud help requested', 'Zero model sends. Manual and device paths work.', 'app', None),
    'R02': ('Remote config cached true; current country blocked or unknown', 'Zero cloud model sends.', 'app', None),
    'R03': ('No text consent; device mode falls back', 'Router constructs device only. S21 appears before any cloud send.', 'app', None),
    'R04': ('Personal value inserted into F3 item name, F7 name or F8 name', 'Whole outgoing payload rejected. User data remains local.', 'logic',
            {'check': 'personal_scan', 'values': {'insured_name': 'Pat Doe', 'address': '1 Shore Road', 'policy_number': 'HL 2201 77', 'claim_number': ''},
             'texts': ['sofa from Pat', 'HL 2201 77 lamp', 'rug at 1 Shore Road'], 'expect': [True, True, True]}),
    'R05': ('Flagged PDF page reticked', 'Send remains disabled. Only a newly reviewed rebuilt page can be sent.', 'app', None),
    'R06': ('Sync off; save five items; model cloud help on', 'No Firestore row uploads. Model consent remains independent.', 'app', None),
    'R07': ('Cloud help off during backoff', 'No later attempts. Job cancelled or paused without losing its input.', 'app', None),
    'R08': ('Two jobs built from different booklet files', 'Each payload retains its own hash, bytes and page map.', 'app', None),
    'R09': ('App dies after result save, before apply', 'Restart applies once using stored result ids.', 'app', None),
    'R10': ('App dies after dispatch with no saved response', 'Shows uncertain prior attempt. No automatic duplicate commit.', 'app', None),
    'R11': ('Two tabs and repeated Try now', 'Only one owned runner dispatches; pace and retry delay hold.', 'app', None),
    'R12': ('Price result arrives after user confirms a price', 'User price unchanged; stale proposal marked skipped.', 'app', None),
    'R13': ('Concurrent duplicate AddItemTool calls', 'One unconfirmed proposal per item clause; no Firestore side effect.', 'platform', None),
    'R14': ('Native F2 omits age_years and room', 'Normalize to null; missing name still fails.', 'logic',
            {'check': 'normalize_f2', 'input': {'items': [{'name': 'lamp', 'qty': 1, 'cat': 'furniture'}]},
             'expect': {'items': [{'name': 'lamp', 'qty': 1, 'cat': 'furniture', 'age_years': None, 'room': None}]}}),
    'R15': ('Safety refusal, empty candidate, truncated JSON, context overflow', 'Typed failure and correct manual path; no partial confirmed rows.', 'app', None),
    'R16': ('Line "sofa"; output qty 99 or age 40', 'Reject invented values.', 'logic',
            {'check': 'f2', 'line': 'sofa', 'answers': [[{'name': 'sofa', 'qty': 99, 'cat': 'furniture', 'age_years': None, 'room': None}],
                                                       [{'name': 'sofa', 'qty': 1, 'cat': 'furniture', 'age_years': 40, 'room': None}]],
             'expect': ['empty', 'empty']}),
    'R17': ('Unit 99999999, qty 999, 2000 rows', 'Total exactly 199799998002000; next unit amount or row exceeds its cap.', 'logic',
            {'check': 'caps', 'unit': 99999999, 'qty': 999, 'rows': 2000, 'expect': 199799998002000}),
    'R18': ('USD 1500.50 policy amount', '150050 minor units; no rounding or digit substring acceptance.', 'logic',
            {'check': 'money', 'cases': [['USD 1500.50', 2, 150050], ['1500.505', 2, None]], 'amount_in_quote': [['USD 1500.50', 'limit USD 11500.50 total', False],
                                                                                                         ['USD 1500.50', 'limit USD 1500.50 total', True]]}),
    'R19': ('3 decimal Other currency; input 1.234', 'Requires decimal or grouping choice; chosen decimal gives 1234 units.', 'logic',
            {'check': 'money', 'cases': [['1.234', 3, 1234]]}),
    'R20': ('Estimate endpoints 100 and 101, qty 3', 'Rounded midpoint 101; estimate total 303.', 'logic',
            {'check': 'totals', 'rows': [{'qty': 3, 'confirmed': True, 'price_state': 'estimate', 'unit_price_minor': None,
                                          'est_low_minor': 100, 'est_high_minor': 101, 'price_checked': False}], 'expect': {'estimated': 303}}),
    'R21': ('Five positive cuts plus one eligible zero cut', 'No "every item" flag.', 'logic',
            {'check': 'offer_flat', 'rows': [{'line': 1000, 'paid': 700}, {'line': 1000, 'paid': 700}, {'line': 1000, 'paid': 700},
                                             {'line': 1000, 'paid': 700}, {'line': 1000, 'paid': 650}, {'line': 1000, 'paid': 1000}],
             'expect': False}),
    'R22': ('Source pages 1 and 3 sent; quote spans their join', 'Reject false adjacency. Display original page numbers.', 'logic',
            {'check': 'quote', 'pages': [{'page': 1, 'text': 'The limit is set out'}, {'page': 3, 'text': 'in the schedule below.'}],
             'quote': 'The limit is set out in the schedule below.', 'expect': {'found': False}}),
    'R23': ('Verified quote says theft only; storm claim', 'Rule starts inactive; no category based coverage conclusion.', 'app', None),
    'R24': ('Repair deadline earlier than proof deadline', 'Letter uses only proof_of_loss.', 'logic',
            {'check': 'proof_due', 'cards': [{'deadline_task': 'repair', 'due': '2026-11-20'}, {'deadline_task': 'proof_of_loss', 'due': '2026-12-27'}],
             'expect': '2026-12-27'}),
    'R25': ('New booklet completes before old job', 'Old result cannot activate or replace new source cards.', 'app', None),
    'R26': ('Owner A signs out, owner B signs in', 'B sees no private A data or pending A writes.', 'app', None),
    'R27': ('Same item changed on two devices offline', 'Conflict retained; no silent overwrite of the losing edit.', 'rules', None),
    'R28': ('Delete offline or after one failed cloud batch', 'No false success; credentials and deletion progress remain recoverable.', 'app', None),
    'R29': ('Google credential belongs to another account', 'Neither list erased or merged; counts shown for choice.', 'app', None),
    'R30': ('Disk full after photo import or record edit', 'Previous data retained; new work not reported saved.', 'app', None),
    'R31': ('CSV item begins =HYPERLINK(...)', 'Exported text is prefixed and quoted; no executable cell formula.', 'logic',
            {'check': 'csv_guard', 'name': '=HYPERLINK("http://x","y")', 'expect_cell': '"\'=HYPERLINK(""http://x"",""y"")"'}),
    'R32': ('First visit, offline asset cache complete, then no network', 'Fresh navigation to Policy and Export works without downloading fonts or modules.', 'platform', None),
    'R33': ('Letter contains unknown slot or literal digits; Stop before validation', 'No final invalid letter or saved cancelled response.', 'app', None),
    'R34': ('Same row id created at same time in deterministic export', 'Stable id tie break gives identical CSV on all platforms.', 'logic',
            {'check': 'csv_order', 'rooms': [{'id': U(101), 'name': 'Kitchen', 'order': 0}],
             'items': [item(203, U(101), 'Kettle', 1, 3500), item(201, U(101), 'Toaster', 1, 3000), item(202, U(101), 'Plate', 2, 500)],
             'expect_names': ['Toaster', 'Plate', 'Kettle']}),
    'R35': ('New palette colors', 'B main 5.668:1; B waiting 4.672:1; C white on raised 4.776:1. All pass 4.5:1.', 'app', None),
    'R36': ('Small viewport, text scale 1.3, keyboard open, screen reader', 'Every field and action reachable; no overlap; focus and names correct.', 'platform', None),
    'R37': ('Production URL includes ?fake=1', 'No test model activation.', 'app', None),
    'R38': ('Unknown event or personal parameter in release', 'Event dropped. No network Analytics request for it.', 'app', None),
    'R39': ('19 cloud attempts followed by one retry', 'Attempt 20 allowed; attempt 21 requires a new explicit action.', 'app', None),
    'R40': ('Returned cloud source missing', 'Unknown source label; no local success claim.', 'app', None),
    'R41': ('A card has a real quote but edited amount', 'Original text match preserved; edited value clearly separate.', 'app', None),
    'R42': ('Archive contains ../ path, bad hash or oversized content', 'Import rejected before any owner file is overwritten.', 'app', None),
    'R43': ('Account deleted remotely; old device returns online', 'Old pending data is not uploaded under a new anonymous user.', 'app', None),
    'R44': ('Ready check on an empty claim', '"Add an item first", not "Ready to send".', 'logic',
            {'check': 'ready', 'items': [], 'pairs': 0, 'expect': {'ready': False, 'empty': True}}),
    'R45': ('F8 repeated n, missing n or conflicting duplicate n', 'Reject the whole batch before applying prices. Set equality alone is insufficient.', 'logic',
            {'check': 'f8', 'sent': [1, 2], 'answers': [[{'n': 1, 'low': 10, 'high': 20}, {'n': 1, 'low': 10, 'high': 20}],
                                                        [{'n': 1, 'low': 10, 'high': 20}],
                                                        [{'n': 1, 'low': 10, 'high': 20}, {'n': 2, 'low': 10, 'high': 20}, {'n': 2, 'low': 30, 'high': 40}]],
             'expect': ['ids', 'ids', 'ids']}),
    'R46': ('Invalid stored estimate range or server record over unit cap', 'Reject on local read and server write; no unsafe total.', 'rules', None),
    'R47': ('Older iOS device and eligible iPhone', 'Classic cloud path and device path both compile and run without availability crash.', 'platform', None),
    'R48': ('2,000 row PDF with long names and non ASCII text', 'No lost rows, clipped money, missing glyphs or wrong page count.', 'app', None),
}
for rid, (trigger, required, layer, data) in J.items():
    with open(f'{OUT}/{rid}.json', 'w', encoding='utf-8', newline='\n') as f:
        json.dump({'id': rid, 'trigger': trigger, 'required': required, 'layer': layer, 'data': data}, f, indent=2, ensure_ascii=False)
        f.write('\n')
print(len(J), 'journeys,', sum(1 for v in J.values() if v[2] == 'logic'), 'logic')
