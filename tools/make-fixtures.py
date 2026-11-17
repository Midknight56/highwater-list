"""Writes shared/fixtures/logic/*.json from the spec's section 6 tables. Run from the repo root.
Each file: {"source": "<spec section>", "cases": [{"name", "input", "expect"}]}. All three platforms run the same files."""
import json, os

OUT = 'shared/fixtures/logic'
os.makedirs(OUT, exist_ok=True)


def write(name, source, cases):
    with open(f'{OUT}/{name}.json', 'w', encoding='utf-8', newline='\n') as f:
        json.dump({'source': source, 'cases': cases}, f, indent=2, ensure_ascii=False)
        f.write('\n')
    print(name, len(cases))


# 6a money
m = []
for places, text, minor in [
    (2, '450', 45000), (2, '1,299', 129900), (2, '12.5', 1250), (2, '1.299', 129900), (2, '12,50', 1250),
    (2, '1,234.56', 123456), (2, '$ 1 200', 120000), (2, '1.234,56', 123456), (2, '0', None), (2, '0.00', None),
    (2, '', None), (2, 'abc', None), (2, '1,2345', None), (2, '999999.99', 99999999), (2, '1000000', None),
    (2, '0.01', 1), (0, '1,500', 1500), (0, '1.5', None), (0, '99999999', 99999999), (0, '100000000', None),
    (3, '1.250', 1250), (3, '12', 12000), (2, '12abc', None), (2, '1,234,567', None), (2, '12.345.678', None),
    (2, '€1.234,5', 123450), (2, ' 7 ', 700), (2, 'USD 500.50', 50050), (2, '500.50 USD', 50050),
    (2, 'JMD 1,500', 150000), (2, 'US 500', None),
]:
    m.append({'name': f'{places}:{text!r}', 'input': {'text': text, 'places': places}, 'expect': minor})
write('money_parse', 'Spec 6a', m)

# 6b totals. Row: [qty, price_state, unit, low, high, price_checked, confirmed]
def row(qty, state, unit=None, low=None, high=None, checked=False, confirmed=True):
    return {'qty': qty, 'price_state': state, 'unit_price_minor': unit, 'est_low_minor': low, 'est_high_minor': high,
            'price_checked': checked, 'confirmed': confirmed}
t = [
    {'name': 'none', 'input': {'rows': []}, 'expect': {'items': 0, 'documented': 0, 'estimated': 0, 'checked': 0}},
    {'name': 'one typed row qty 2', 'input': {'rows': [row(2, 'confirmed', 45000, checked=True)]},
     'expect': {'items': 1, 'documented': 90000, 'estimated': 0, 'checked': 1}},
    {'name': 'plus estimate 380 to 520', 'input': {'rows': [row(2, 'confirmed', 45000, checked=True),
                                                         row(1, 'estimate', None, 38000, 52000)]},
     'expect': {'items': 2, 'documented': 90000, 'estimated': 45000, 'checked': 1}},
    {'name': 'plus unconfirmed row', 'input': {'rows': [row(2, 'confirmed', 45000, checked=True),
                                                     row(1, 'estimate', None, 38000, 52000),
                                                     row(5, 'confirmed', 100, checked=True, confirmed=False)]},
     'expect': {'items': 2, 'documented': 90000, 'estimated': 45000, 'checked': 1}},
    {'name': 'qty 3 estimate 5 to 10', 'input': {'rows': [row(3, 'estimate', None, 500, 1000)]},
     'expect': {'items': 1, 'documented': 0, 'estimated': 2250, 'checked': 0}},
    {'name': 'JPY qty 3 estimate 5 to 10 yen', 'input': {'rows': [row(3, 'estimate', None, 5, 10)]},
     'expect': {'items': 1, 'documented': 0, 'estimated': 24, 'checked': 0}},
    {'name': 'accepted estimate not ticked', 'input': {'rows': [row(1, 'confirmed', 40000, 38000, 52000, checked=False)]},
     'expect': {'items': 1, 'documented': 40000, 'estimated': 0, 'checked': 0}},
]
write('totals', 'Spec 6b', t)

# 6c limits: listed vs amount
lim = []
for listed, amount, status, diff in [(150000, 150000, 'at', 0), (150001, 150000, 'over', 1), (149999, 150000, 'under', 1),
                                     (0, 150000, 'nothing', 0)]:
    lim.append({'name': f'{listed} vs {amount}', 'input': {'listed': listed, 'amount': amount, 'covered': 0 if listed == 0 else 1},
                'expect': {'status': status, 'diff': diff}})
write('limit_status', 'Spec 6c', lim)

items = [
    {'id': 'a', 'confirmed': True, 'qty': 1, 'price_state': 'estimate', 'unit_price_minor': None, 'est_low_minor': 100000, 'est_high_minor': 200000},
    {'id': 'b', 'confirmed': True, 'qty': 2, 'price_state': 'confirmed', 'unit_price_minor': 30000, 'est_low_minor': None, 'est_high_minor': None},
    {'id': 'c', 'confirmed': False, 'qty': 1, 'price_state': 'confirmed', 'unit_price_minor': 99900, 'est_low_minor': None, 'est_high_minor': None},
    {'id': 'd', 'confirmed': True, 'qty': 1, 'price_state': 'none', 'unit_price_minor': None, 'est_low_minor': None, 'est_high_minor': None},
]
ll = [
    {'name': 'estimate only row over', 'input': {'card': {'scope': 'selected_items', 'item_ids': ['a'], 'amount_minor': 100000}, 'items': items},
     'expect': {'listed': 150000, 'covered': 1, 'missing': 0, 'status': 'over', 'diff': 50000}},
    {'name': 'whole claim', 'input': {'card': {'scope': 'whole_claim', 'item_ids': [], 'amount_minor': 300000}, 'items': items},
     'expect': {'listed': 210000, 'covered': 3, 'missing': 0, 'status': 'under', 'diff': 90000}},
    {'name': 'deleted id ignored', 'input': {'card': {'scope': 'selected_items', 'item_ids': ['b', 'gone'], 'amount_minor': 60000}, 'items': items},
     'expect': {'listed': 60000, 'covered': 1, 'missing': 1, 'status': 'at', 'diff': 0}},
    {'name': 'unconfirmed row not counted', 'input': {'card': {'scope': 'selected_items', 'item_ids': ['c'], 'amount_minor': 1000}, 'items': items},
     'expect': {'listed': 0, 'covered': 0, 'missing': 0, 'status': 'nothing', 'diff': 0}},
    {'name': 'quote only not computed', 'input': {'card': {'scope': 'quote_only', 'item_ids': [], 'amount_minor': 1000}, 'items': items},
     'expect': None},
]
write('limit_listed', 'Spec 6c', ll)

# 6d due dates
d = []
for mode, start, days, exact, today, due, words in [
    ('calendar_days', '2026-12-31', 60, None, '2027-01-19', '2027-03-01', '41 days left'),
    ('calendar_days', '2027-01-01', 60, None, '2027-03-02', '2027-03-02', 'Due today'),
    ('calendar_days', '2028-01-01', 60, None, '2028-02-29', '2028-03-01', '1 day left'),
    ('calendar_days', '2026-10-28', 1, None, '2026-10-30', '2026-10-29', '1 day late'),
    ('calendar_days', '2026-10-28', 1, None, '2026-11-02', '2026-10-29', '4 days late'),
    ('calendar_days', '2026-10-28', 3650, None, '2026-10-28', '2036-10-25', '3650 days left'),
    ('calendar_days', None, 60, None, '2027-01-01', None, 'Needs a start date'),
    ('exact_date', None, None, '2027-02-15', '2027-02-01', '2027-02-15', '14 days left'),
    ('quote_only', None, None, None, '2027-02-01', None, 'Read the rule'),
]:
    d.append({'name': f'{mode} {start} {days} {today}', 'input': {'date_mode': mode, 'start': start, 'days': days,
              'exact_due_date': exact, 'today': today}, 'expect': {'due': due, 'words': words}})
write('due_dates', 'Spec 6d', d)

d2 = []
for left, tone in [(15, 'normal'), (14, 'amber'), (4, 'amber'), (3, 'flare'), (0, 'flare'), (-5, 'flare')]:
    d2.append({'name': f'left {left}', 'input': {'left': left}, 'expect': tone})
write('due_tone', 'Spec 6d', d2)

# 6e bytes
b = []
for n, s in [(0, '0 bytes'), (999, '999 bytes'), (1000, '1 KB'), (38400, '38 KB'), (999499, '999 KB'), (999500, '1.0 MB'),
             (9949999, '9.9 MB'), (9950000, '10 MB'), (212400000, '212 MB'), (1250000000, '1.3 GB'), (999500000, '1.0 GB')]:
    b.append({'name': str(n), 'input': n, 'expect': s})
write('bytes_text', 'Spec 6e', b)

# 6f normal names and doubles
n = []
for a, bb, same_room, dbl in [
    ('Sofas', 'sofa', True, True), ('55 inch TV', '55-inch tv', True, True), ('tv', 'TV', False, False),
    ('Glass', 'glasses', True, True), ('boxes', 'box', True, True), ('Batteries', 'battery', True, True),
    ('shoes', 'shoe', True, True), ('The old lamp', 'lamp', True, True), ('lamp', 'floor lamp', True, False),
    ('bus', 'buses', True, True), ('Café chairs', 'cafe chair', True, True),
]:
    n.append({'name': f'{a} / {bb}', 'input': {'a': a, 'b': bb, 'same_room': same_room}, 'expect': dbl})
write('doubles', 'Spec 6f', n)
nn = []
for a, s in [('Sofas', 'sofa'), ('55-inch TV', '55 inch tv'), ('Glass', 'glass'), ('glasses', 'glass'), ('Batteries', 'battery'),
             ('The old lamp', 'lamp'), ('bus', 'bus'), ('buses', 'bus'), ('dresses', 'dress'), ('dishes', 'dish'),
             ('Crème brûlée dishes', 'creme brulee dish'), ('  my   NEW  rugs ', 'rug')]:
    nn.append({'name': a, 'input': a, 'expect': s})
write('normal_name', 'Spec 6f', nn)

# T28 number words
w = []
for s, v in [('sixty', 60), ('sixty (60)', 60), ('one hundred and eighty', 180), ('ninety-nine', 99),
             ('three hundred sixty five', 365), ('thirty days', 30), ('nine hundred ninety nine', 999), ('dozen', None)]:
    w.append({'name': s, 'input': s, 'expect': v})
write('number_words', 'Spec 6g, T28', w)

# 6g quote check. Pages as original numbers with texts; page_map says which were next to each other.
pages = [
    {'page': 3, 'text': 'Section 4. Special limits. We will pay no more than $1,500 in total for loss by theft of jewelry,\nwatches and furs.'},
    {'page': 4, 'text': 'You must give us a signed, sworn proof of loss within sixty (60) days after our request. The replace-\nment cost is paid'},
    {'page': 5, 'text': 'only after the property is repaired or replaced. “Actual cash value” means the value at the time of loss.'},
    {'page': 9, 'text': 'Notice must be given within 60 business days of the loss. We will pay no more than $1,500 in total for loss by theft of jewelry,'},
]
q = []
def qc(name, quote, expect, amount_text=None, timing_text=None):
    q.append({'name': name, 'input': {'pages': pages, 'quote': quote, 'amount_text': amount_text, 'timing_text': timing_text},
              'expect': expect})
qc('quote equals the page text', 'You must give us a signed, sworn proof of loss within sixty (60) days after our request.',
   {'found': True, 'page': 4, 'end_page': 4, 'places': 1}, timing_text='within sixty (60) days')
qc('one character differs', 'We will pay no more than $1,600 in total for loss by theft of jewelry', {'found': False})
qc('curly quotes in the PDF, straight in the answer', '"Actual cash value" means the value at the time of loss.',
   {'found': True, 'page': 5, 'end_page': 5, 'places': 1})
qc('crosses a line break', 'theft of jewelry, watches and furs.', {'found': True, 'page': 3, 'end_page': 3, 'places': 1})
qc('hyphen at a line end', 'The replacement cost is paid', {'found': True, 'page': 4, 'end_page': 4, 'places': 1})
qc('starts on page 4 ends on page 5', 'The replacement cost is paid only after the property is repaired or replaced.',
   {'found': True, 'page': 4, 'end_page': 5, 'places': 1})
qc('upper case differs', 'the replacement cost is paid only after', {'found': False})
qc('found on page 3 and page 9', 'We will pay no more than $1,500 in total for loss by theft of jewelry,',
   {'found': True, 'page': 3, 'end_page': 3, 'places': 2}, amount_text='$1,500')
qc('joins page 5 and page 9 which were not next to each other', 'at the time of loss. Notice must be given', {'found': False})
qc('amount not a whole token', 'We will pay no more than $1,500 in total', {'found': False}, amount_text='$1,50')
qc('timing not in quote', 'You must give us a signed, sworn proof of loss within sixty (60) days after our request.',
   {'found': False}, timing_text='within ninety days')
write('quote_check', 'Spec 6g', q)

tm = []
for text, days, mode in [('within sixty (60) days', 60, 'calendar_days'), ('within sixty days', 60, 'calendar_days'),
                         ('within 60 business days', None, 'quote_only'), ('60 days', 60, 'calendar_days'),
                         ('within one year', None, 'quote_only'), ('within 30 days after our request', 30, 'calendar_days'),
                         ('within six months', None, 'quote_only'),
                         ('within sixty (60) calendar days', 60, 'calendar_days'), ('within ten (10) business days', None, 'quote_only')]:
    tm.append({'name': text, 'input': text, 'expect': {'days': days, 'date_mode': mode}})
write('timing_days', 'Spec 6g', tm)

# 6h offer check
o = []
for line, paid, pct, note in [(45000, 45000, '0.0', 'paid_in_full'), (45000, 50000, '0.0', 'paid_in_full'), (45000, 0, '100.0', None),
                              (45000, 29250, '35.0', None), (20000, 13010, '35.0', None)]:
    o.append({'name': f'{line} paid {paid}', 'input': {'line': line, 'paid': paid}, 'expect': {'cut_pct': pct, 'note': note}})
write('offer_row', 'Spec 6h', o)

def flat_rows(pcts):
    # line 100000 each, cut = pct * 1000 (pct in tenths of a percent)
    return [{'line': 100000, 'paid': 100000 - int(round(p * 1000))} for p in pcts]
of = [
    {'name': '5 rows range 0.5', 'input': flat_rows([30.0, 30.2, 30.4, 30.5, 30.5]), 'expect': True},
    {'name': '5 rows range 0.6', 'input': flat_rows([30.0, 30.2, 30.4, 30.5, 30.6]), 'expect': False},
    {'name': '4 rows all 30.0', 'input': flat_rows([30.0, 30.0, 30.0, 30.0]), 'expect': False},
    {'name': 'zero cut rows do not count', 'input': flat_rows([30.0, 30.0, 30.0, 30.0]) + [{'line': 100000, 'paid': 100000}], 'expect': False},
    {'name': 'exact ratios not rounded', 'input': [{'line': 3, 'paid': 2}] * 4 + [{'line': 2000, 'paid': 1324}], 'expect': True},
]
write('offer_flat', 'Spec 6h', of)

# 6k personal scan
pv = {'insured_name': 'Adrian Ferguson', 'address': '12 Palm Road\nKingston', 'policy_number': 'HO-4471 220', 'claim_number': 'CL-889'}
ps = []
for text, kind, hit in [
    ('55 inch tv, 3 years old', 'text', False), ('call me at 902 555 0142 about the couch', 'text', True),
    ('tv serial 8842177', 'text', False), ('receipt sent to pat@example.com', 'text', True),
    ('Ferguson family photo albums', 'text', True), ('Policy Number: HO-4471 220', 'page', True),
    ('the amount shown in the Declarations', 'page', False), ('Named Insured: Someone', 'page', True),
    ('sofa from 12 palm road', 'text', True), ('claim CL-889 photos', 'text', True), ('an old adrian clock', 'text', True),
    ('the ad for a sofa', 'text', False), ('+1 (876) 882-6167', 'text', True),
]:
    ps.append({'name': text, 'input': {'text': text, 'kind': kind, 'values': pv}, 'expect': hit})
ps.append({'name': 'empty fields match nothing', 'input': {'text': 'any words at all', 'kind': 'text',
           'values': {'insured_name': '', 'address': '', 'policy_number': '', 'claim_number': ''}}, 'expect': False})
write('personal_scan', 'Spec 6k', ps)

# 6i ready check
def item(**k):
    base = {'confirmed': True, 'price_state': 'confirmed', 'price_checked': True, 'age_years': 3, 'condition': 'good', 'photo_ids': ['p']}
    base.update(k)
    return base
rc = [
    {'name': 'empty', 'input': {'items': [], 'pairs': 0}, 'expect': {'unconfirmed': 0, 'unchecked_price': 0, 'no_age': 0, 'pairs': 0, 'no_condition': 0, 'no_photo': 0, 'ready': False, 'empty': True}},
    {'name': 'all clear', 'input': {'items': [item()], 'pairs': 0}, 'expect': {'unconfirmed': 0, 'unchecked_price': 0, 'no_age': 0, 'pairs': 0, 'no_condition': 0, 'no_photo': 0, 'ready': True, 'empty': False}},
    {'name': 'mixed', 'input': {'items': [item(confirmed=False), item(price_state='estimate', price_checked=False), item(price_checked=False),
                                          item(age_years=None, condition=None, photo_ids=[])], 'pairs': 2},
     'expect': {'unconfirmed': 1, 'unchecked_price': 2, 'no_age': 1, 'pairs': 2, 'no_condition': 1, 'no_photo': 1, 'ready': False, 'empty': False}},
]
write('ready_check', 'Spec 6i', rc)

# 6l built in letter: which bracketed parts stay. Expect: substrings present and absent in the body.
lt = [
    {'name': 'no estimates no asks', 'input': {'estimates': False, 'asks': []},
     'expect': {'has': ['{{TOTAL_CONFIRMED}}.', 'Please confirm'], 'not': ['further', 'advance', 'adjuster', 'more time', '[', ']'], 'paragraphs': 3}},
    {'name': 'estimates and all asks', 'input': {'estimates': True, 'asks': ['advance', 'adjuster_visit', 'more_time']},
     'expect': {'has': ['A further {{TOTAL_ESTIMATED}} is estimated', 'advance payment', 'adjuster can visit', 'more time'], 'not': ['[', ']'], 'paragraphs': 4}},
    {'name': 'one ask', 'input': {'estimates': False, 'asks': ['adjuster_visit']},
     'expect': {'has': ['Please let me know when an adjuster can visit.'], 'not': ['advance', 'more time'], 'paragraphs': 4}},
]
write('letter_builtin', 'Spec 6l', lt)

good = ('I am writing about the loss at my home on {{LOSS_DATE}}. I am sending an itemized list of what was damaged. '
        'The list has {{ITEM_COUNT}} items from {{ROOM_COUNT}} rooms, and the items I have priced so far come to {{TOTAL_CONFIRMED}}. '
        'Please confirm that you received this letter and tell me if you need anything else from me.')
lc = [
    {'name': 'good draft', 'input': {'text': good, 'estimates': False}, 'expect': 'ok'},
    {'name': 'a digit', 'input': {'text': good + ' I called on day 3.', 'estimates': False}, 'expect': 'digit'},
    {'name': 'unknown slot', 'input': {'text': good + ' {{CLAIM_TOTAL}}', 'estimates': False}, 'expect': 'unknown_slot'},
    {'name': 'missing total slot', 'input': {'text': good.replace('{{TOTAL_CONFIRMED}}', 'the sum'), 'estimates': False}, 'expect': 'missing_slot'},
    {'name': 'estimate slot with no estimates', 'input': {'text': good + ' More is estimated at {{TOTAL_ESTIMATED}}.', 'estimates': False}, 'expect': 'estimate_slot'},
    {'name': 'estimate slot with estimates', 'input': {'text': good + ' More is estimated at {{TOTAL_ESTIMATED}}.', 'estimates': True}, 'expect': 'ok'},
    {'name': 'too short', 'input': {'text': 'Here is my list of {{ITEM_COUNT}} items worth {{TOTAL_CONFIRMED}}.', 'estimates': False}, 'expect': 'length'},
    {'name': 'a link', 'input': {'text': good + ' See http colon slash slash for more.', 'estimates': False}, 'expect': 'forbidden'},
    {'name': 'five paragraphs', 'input': {'text': '\n\n'.join([good[:120]] * 4 + [good[120:]]), 'estimates': False}, 'expect': 'paragraphs'},
]
write('letter_check', 'Spec 5c F6 plain code check', lc)
