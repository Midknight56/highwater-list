"""Writes the walkthrough claim, the journey fixture, the booklet wording and the CSV golden (spec 16.A12, 6m).
The CSV here is made by this script on its own, not by the app code, so T20 compares two separate builds.
Run from the repo root."""
import json, os

ROOT = 'shared/fixtures'
T = '2026-11-17T12:00:00.000Z'
CLAIM_ID = '00000000-0000-4000-8000-000000000001'


def uid(n):
    return f'00000000-0000-4000-8000-{n:012d}'


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        json.dump(obj, f, indent=2, ensure_ascii=False)
        f.write('\n')


claim = {'id': CLAIM_ID, 'schema_version': 1, 'loss_date': '2026-10-28', 'cause': 'hurricane', 'currency': 'USD',
         'currency_places': 2, 'home_kind': 'house', 'country': None, 'revision': 1, 'created_at': T, 'updated_at': T}

ROOMS = [('Living room', 'living_room'), ('Kitchen', 'kitchen'), ('Bedroom', 'bedroom'), ('Bathroom', 'bathroom'), ('Office', 'office')]
rooms = [{'id': uid(101 + i), 'schema_version': 1, 'name': n, 'kind': k, 'order': i, 'revision': 1, 'created_at': T, 'updated_at': T}
         for i, (n, k) in enumerate(ROOMS)]

ROWS = [
    (0, 'Sofa', 'furniture', 1, 45000), (0, 'Floor lamp', 'furniture', 1, 5000), (0, 'Television', 'electronics', 1, 60000),
    (0, 'Rug', 'furniture', 1, 8000), (0, 'Curtains', 'bedding_linens', 1, 6000),
    (1, 'Microwave', 'appliances', 1, 12000), (1, 'Bar stool', 'furniture', 2, 3000), (1, 'Kettle', 'appliances', 1, 3500),
    (1, 'Toaster', 'appliances', 1, 3000), (1, 'Plate', 'kitchenware', 12, 500),
    (2, 'Bed frame', 'furniture', 1, 40000), (2, 'Mattress', 'furniture', 1, 35000), (2, 'Wardrobe', 'furniture', 1, 30000),
    (2, 'Shirt', 'clothing_shoes', 6, 2000), (2, 'Shoes', 'clothing_shoes', 2, 5000),
    (3, 'Towel', 'bedding_linens', 6, 1500), (3, 'Bath mat', 'bedding_linens', 1, 1800), (3, 'Hair dryer', 'appliances', 1, 4000),
    (3, 'Electric toothbrush', 'appliances', 1, 3500),
    (4, 'Laptop', 'electronics', 1, 90000), (4, 'Monitor', 'electronics', 1, 20000), (4, 'Desk', 'furniture', 1, 25000),
    (4, 'Desk chair', 'furniture', 1, 18000), (4, 'Printer', 'electronics', 1, 15000),
]


def item(i, room, name, cat, qty, price, **over):
    base = {'id': uid(201 + i), 'schema_version': 1, 'room_id': rooms[room]['id'], 'name': name, 'brand_model': '', 'qty': qty,
            'category': cat, 'age_years': 2, 'condition': 'good', 'damage_state': 'damaged', 'damage_note': '',
            'unit_price_minor': price, 'price_state': 'confirmed', 'est_low_minor': None, 'est_high_minor': None,
            'price_origin': 'typed', 'price_checked': True, 'source': 'builtin', 'made_by': 'walkthrough', 'confirmed': True,
            'photo_ids': [], 'not_double_of': [], 'insurer_paid_minor': None, 'original_words': '', 'revision': 1,
            'created_at': T, 'updated_at': T}
    base.update(over)
    return base


items = [item(i, *r) for i, r in enumerate(ROWS)]
total = sum(i['qty'] * i['unit_price_minor'] for i in items)
units = sum(i['qty'] for i in items)
assert (total, len(items), units) == (467800, 24, 47), (total, len(items), units)
write(f'{ROOT}/walkthrough/claim.json', {'source': 'Spec 16.A12 gallery walkthrough. Fixture values, not an actual storm loss.',
                                         'claim': claim, 'rooms': rooms, 'items': items,
                                         'expect': {'documented': 467800, 'estimated': 0, 'rows': 24, 'units': 47}})

# CSV golden, built here on its own.
labels = json.load(open('shared/tables/labels.json', encoding='utf-8'))
COLS = ['No', 'Room', 'Item', 'Brand or model', 'Qty', 'Age (years)', 'Condition', 'State', 'Replacement cost each',
        'Replacement cost total', 'Price is', 'What happened', 'Category', 'Photos', 'Price checked', 'Estimate low', 'Estimate high']


def money(m):
    return f'{m // 100}.{m % 100:02d}'


def q(v):
    return '"' + v.replace('"', '""') + '"'


lines = [','.join(q(c) for c in COLS)]
room_name = {r['id']: r['name'] for r in rooms}
for n, it in enumerate(items, 1):
    lines.append(','.join(q(v) for v in [
        str(n), room_name[it['room_id']], it['name'], '', str(it['qty']), '2', 'Good', 'Damaged', money(it['unit_price_minor']),
        money(it['unit_price_minor'] * it['qty']), 'Mine', '', labels['category'][it['category']], '0', 'Yes', '', '']))
lines += ['', f'{q("Total documented")},{q(money(total))}', f'{q("Total estimated")},{q("0.00")}']
with open(f'{ROOT}/logic/walkthrough.csv', 'wb') as f:
    f.write(('﻿' + '\r\n'.join(lines) + '\r\n').encode('utf-8'))

# The small journey fixture (16.A12).
jrooms = [{'id': uid(1), 'name': 'Living room', 'kind': 'living_room', 'order': 0},
          {'id': uid(2), 'name': 'Kitchen', 'kind': 'kitchen', 'order': 1}]
jrooms = [dict(r, id=f'00000000-0000-4000-8000-0000000001{i:02d}', schema_version=1, revision=1, created_at=T, updated_at=T)
          for i, r in enumerate(jrooms, 1)]
j = [
    dict(item(0, 0, 'Sofa', 'furniture', 1, 45000, age_years=3, damage_state='damaged', insurer_paid_minor=29250), id=uid(11), room_id=jrooms[0]['id'], made_by='manual', source='typed'),
    dict(item(1, 1, 'Microwave', 'appliances', 1, 12000, age_years=2, damage_state='damaged'), id=uid(12), room_id=jrooms[1]['id'], made_by='manual', source='typed'),
    dict(item(2, 1, 'Bar stool', 'furniture', 2, 3000, age_years=1, damage_state='destroyed'), id=uid(13), room_id=jrooms[1]['id'], made_by='manual', source='typed'),
]
write(f'{ROOT}/review/journey.json', {
    'source': 'Spec 16.A12 journey fixture.', 'claim': claim, 'rooms': jrooms, 'items': j,
    'clock': '2026-11-17T12:00:00Z', 'locale': 'en-US',
    'expect': {'documented': 63000, 'estimated': 0, 'rows': 3, 'units': 4, 'rooms': 2,
               'sofa_offer': {'difference': 15750, 'cut_pct': '35.0'}, 'flat_flag': False,
               'furniture_limit': {'item_ids': [uid(11), uid(13)], 'listed': 51000, 'amount': 50050, 'over': 950},
               'proof_due': '2026-12-27'}})

BOOKLET = [
    (1, 'Test wording for software checks. This is not an insurance contract.\n'
        'For this wording, the total limit for the selected furniture items is USD 500.50.\n'
        'This limit applies to those items as a group, not to each item.'),
    (2, 'A proof of loss is due within sixty (60) calendar days after the date of loss.\n'
        'This deadline is for the proof of loss only.'),
    (3, 'A repair report is due within ten (10) business days after a written request.\n'
        'The app must not turn this wording into a calendar date by itself.'),
]
with open(f'{ROOT}/walkthrough/policy-wording.txt', 'w', encoding='utf-8', newline='\n') as f:
    f.write('\n\n'.join(f'Page {p}\n{t}' for p, t in BOOKLET) + '\n')
write(f'{ROOT}/review/booklet.json', {
    'source': 'Spec 16.A12 booklet fixture. App authored test words, not coverage.',
    'pages': [{'page': p, 'text': t} for p, t in BOOKLET],
    'cards': [
        {'quote': 'For this wording, the total limit for the selected furniture items is USD 500.50.', 'amount_text': 'USD 500.50',
         'expect': {'found': True, 'page': 1, 'amount_minor': 50050}},
        {'quote': 'A proof of loss is due within sixty (60) calendar days after the date of loss.',
         'timing_text': 'within sixty (60) calendar days', 'expect': {'found': True, 'page': 2, 'days': 60, 'date_mode': 'calendar_days'}},
        {'quote': 'A repair report is due within ten (10) business days after a written request.',
         'timing_text': 'within ten (10) business days', 'expect': {'found': True, 'page': 3, 'days': None, 'date_mode': 'quote_only'}},
        {'quote': 'For this wording, the total limit for the selected furniture items is USD 600.50.', 'amount_text': 'USD 600.50',
         'expect': {'found': False}},
    ]})
print('walkthrough', len(items), 'rows', total, '; csv', len(lines), 'lines')
