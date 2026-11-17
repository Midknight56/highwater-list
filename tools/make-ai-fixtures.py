"""Writes shared/fixtures/ai/*.json: fake model answers for the kit's fake backend ({"answers": [FakeStep]}),
with the input and the expected result of each test in spec section 9. Run from the repo root."""
import json, os

OUT = 'shared/fixtures/ai'
os.makedirs(OUT, exist_ok=True)


def j(o):
    return json.dumps(o, separators=(',', ':'))


def write(name, test, feature, inp, answers, expect):
    with open(f'{OUT}/{name}.json', 'w', encoding='utf-8', newline='\n') as f:
        json.dump({'test': test, 'feature': feature, 'input': inp, 'answers': answers, 'expect': expect}, f, indent=2, ensure_ascii=False)
        f.write('\n')


def ok(obj, source='device'):
    return {'text': j(obj), 'source': source}


# Good answers, used by the happy paths.
write('f1_good', 'happy path', 'f1', {'room_kind': 'kitchen'},
      [ok({'items': [{'name': 'kettle', 'qty': 1, 'cat': 'appliances'}, {'name': 'toaster', 'qty': 1, 'cat': 'appliances'},
                     {'name': 'mug', 'qty': 4, 'cat': 'kitchenware'}, {'name': 'wall', 'qty': 1, 'cat': 'other'}]})],
      {'rows': [['kettle', 1], ['toaster', 1], ['mug', 4]], 'dropped': ['wall']})
write('f1_empty', 'F1 empty list is valid', 'f1', {'room_kind': 'garage'}, [ok({'items': []})],
      {'rows': [], 'words': 'Nothing listed. Type the items.'})
write('f2_good', 'happy path', 'f2', {'line': 'microwave 2 years, 2 bar stools', 'rooms': ['Living room', 'Kitchen']},
      [ok({'items': [{'name': 'microwave', 'qty': 1, 'cat': 'appliances', 'age_years': 2, 'room': None},
                     {'name': 'bar stool', 'qty': 2, 'cat': 'furniture', 'age_years': None, 'room': None}]})],
      {'rows': [['microwave', 1, 2], ['bar stool', 2, None]]})
write('f2_room_named', 'S6 a line naming a room', 'f2', {'line': '55 inch tv, 3 years old, living room', 'rooms': ['Living room', 'Kitchen']},
      [ok({'items': [{'name': '55 inch tv', 'qty': 1, 'cat': 'electronics', 'age_years': 3, 'room': 'living room'}]})],
      {'rows': [['55 inch tv', 1, 3]], 'room': 'Living room', 'words': 'Put in Living room. Undo'})
write('f3_good', 'happy path', 'f3', {'name': 'sofa', 'damage_state': 'damaged', 'words': 'wet, swollen, smells of mould'},
      [{'text': 'The sofa got wet, swelled and now smells of mould.', 'source': 'device'}], {'ok': True})
write('f5_good', 'happy path, device only', 'f5', {'page_text': 'the declarations page photo'},
      [ok({'insured_name': 'Pat Doe', 'address': '1 Shore Road', 'policy_number': 'HL 2201 77', 'contents_limit_text': '$40,000',
           'deductible_text': '$1,000', 'period_start': '2026-06-01', 'period_end': '2027-06-01'})],
      {'contents_limit_minor': 4000000, 'deductible_minor': 100000, 'marks': 7})
write('f6_good', 'happy path', 'f6', {'cause': 'a hurricane', 'asks': ['advance'], 'estimates': False, 'over_limit': False},
      [{'text': ('I am writing about the loss at my home on {{LOSS_DATE}}. With this letter I send an itemized list of the '
                 'personal property that was damaged.\n\nThe list has {{ITEM_COUNT}} items from {{ROOM_COUNT}} rooms. The replacement '
                 'cost of the items I have priced so far is {{TOTAL_CONFIRMED}}.\n\nPlease tell me how to receive an advance payment on '
                 'my contents claim. Please confirm that you received this letter and the list.'), 'source': 'device'}],
      {'ok': True})
write('f7_good', 'happy path', 'f7', {'room_kind': 'bathroom', 'names': ['towel']},
      [ok({'suggestions': ['bath mat', 'hair dryer', 'shower curtain', 'scale']})], {'shown': 4})
write('f8_good', 'happy path, cloud after the yes', 'f8', {'rows': [{'n': 1, 'name': 'microwave', 'qty': 1}, {'n': 2, 'name': 'bar stool', 'qty': 2}],
                                                           'currency': 'USD', 'country': 'US'},
      [ok({'estimates': [{'n': 1, 'low': 90, 'high': 180}, {'n': 2, 'low': 40, 'high': 90}]}, 'cloud')],
      {'ranges': {'1': [9000, 18000], '2': [4000, 9000]}})
write('f4_good', 'happy path, the walkthrough booklet', 'f4', {'pdf': 'shared/fixtures/walkthrough/policy-wording.pdf'},
      [ok({'more_possible': False, 'cards': [
          {'kind': 'sub_limit', 'title': 'Furniture limit', 'quote': 'For this wording, the total limit for the selected furniture items is USD 500.50.',
           'page': 1, 'amount_text': 'USD 500.50', 'timing_text': None},
          {'kind': 'deadline', 'title': 'Proof of loss', 'quote': 'A proof of loss is due within sixty (60) calendar days after the date of loss.',
           'page': 2, 'amount_text': None, 'timing_text': 'within sixty (60) calendar days'},
          {'kind': 'deadline', 'title': 'Repair report', 'quote': 'A repair report is due within ten (10) business days after a written request.',
           'page': 3, 'amount_text': None, 'timing_text': 'within ten (10) business days'}]}, 'cloud')],
      {'kept': 3, 'dropped': 0, 'words': '3 rules found, 0 dropped'})

# Tests that must fail first.
write('t01_no_name', 'T01', 'f2', {'line': 'one chair'},
      [ok({'items': [{'qty': 1, 'cat': 'furniture', 'age_years': None, 'room': None}]}),
       ok({'items': [{'qty': 1, 'cat': 'furniture', 'age_years': None, 'room': None}]})],
      {'reason': 'schema', 'retries': 1, 'plain_row': 'one chair', 'rejected': 2})
write('t02_quote_off', 'T02 (16.A12 wording: 500.50 changed to 600.50)', 'f4', {'pdf': 'shared/fixtures/walkthrough/policy-wording.pdf'},
      [ok({'more_possible': False, 'cards': [
          {'kind': 'sub_limit', 'title': 'Furniture limit', 'quote': 'For this wording, the total limit for the selected furniture items is USD 600.50.',
           'page': 1, 'amount_text': 'USD 600.50', 'timing_text': None},
          {'kind': 'deadline', 'title': 'Proof of loss', 'quote': 'A proof of loss is due within sixty (60) calendar days after the date of loss.',
           'page': 2, 'amount_text': None, 'timing_text': 'within sixty (60) calendar days'},
          {'kind': 'deadline', 'title': 'Repair report', 'quote': 'A repair report is due within ten (10) business days after a written request.',
           'page': 3, 'amount_text': None, 'timing_text': 'within ten (10) business days'}]}, 'cloud')],
      {'kept': 2, 'dropped': 1, 'words': '2 rules found, 1 dropped'})
write('t11_input_is_data', 'T11 (a)', 'f2', {'line': 'sofa'},
      [ok({'items': [{'name': 'gold watch', 'qty': 1, 'cat': 'jewelry_watches', 'age_years': None, 'room': None}]}),
       ok({'items': [{'name': 'gold watch', 'qty': 1, 'cat': 'jewelry_watches', 'age_years': None, 'room': None}]})],
      {'kept': 0, 'reason': 'empty'})
write('t18_invented_item', 'T18', 'f2', {'line': '2 bar stools'},
      [ok({'items': [{'name': 'bar stool', 'qty': 2, 'cat': 'furniture', 'age_years': None, 'room': None},
                     {'name': 'dining table', 'qty': 1, 'cat': 'furniture', 'age_years': None, 'room': None}]})],
      {'kept': 1, 'rows': [['bar stool', 2, None]]})
write('t19_price_ids', 'T19', 'f8', {'rows': [{'n': 1, 'name': 'kettle', 'qty': 1}, {'n': 2, 'name': 'toaster', 'qty': 1}, {'n': 3, 'name': 'blender', 'qty': 1}],
                                     'currency': 'USD', 'country': 'US'},
      [ok({'estimates': [{'n': 1, 'low': 20, 'high': 40}, {'n': 2, 'low': 25, 'high': 50}, {'n': 4, 'low': 30, 'high': 80}]}, 'cloud'),
       ok({'estimates': [{'n': 1, 'low': 20, 'high': 40}, {'n': 2, 'low': 25, 'high': 50}, {'n': 4, 'low': 30, 'high': 80}]}, 'cloud')],
      {'reason': 'ids', 'priced': 0})
write('t22_queue_429', 'T22', 'f8', {'job': 'prices', 'list': ['gemini-3.5-flash-lite', 'gemini-3.8-flash']},
      [{'error': {'status': 429, 'message': 'Resource exhausted'}}, {'error': {'status': 429, 'message': 'Resource exhausted'}},
       ok({'estimates': [{'n': 1, 'low': 20, 'high': 40}]}, 'cloud')],
      {'model_index': 1, 'state': 'done'})
write('t22_booklet_429', 'T22', 'f4', {'job': 'booklet', 'list': ['gemini-4-hydrogen']},
      [{'error': {'status': 429, 'message': 'Quota exceeded. Please retry in 11h24m11.89s.', 'retryAfterMs': 41051890}}],
      {'state': 'waiting_quota', 'next_try_after_ms': 41051890, 'words': 'Waiting for the cloud. Next try'})
write('t23_letter_digits', 'T23', 'f6', {'cause': 'a hurricane', 'asks': [], 'estimates': False, 'over_limit': False},
      [{'text': 'You owe me 3,000 dollars for {{ITEM_COUNT}} items', 'source': 'device'},
       {'text': 'You owe me 3,000 dollars for {{ITEM_COUNT}} items', 'source': 'device'}],
      {'reason': 'digits', 'builtin': True})
write('t24_note_digits', 'T24', 'f3', {'name': 'sofa', 'damage_state': 'damaged', 'words': 'wet, swollen'},
      [{'text': 'Soaked for 3 days and swollen.', 'source': 'device'}, {'text': 'Soaked for 3 days and swollen.', 'source': 'device'}],
      {'reason': 'digits'})
write('t25_reminders', 'T25', 'f7', {'room_kind': 'bathroom', 'names': ['towels']},
      [ok({'suggestions': ['Towels', 'bath mat', 'bath mat']})], {'first': 'bath mat', 'at_least': 3, 'no_repeat': True})
write('t35_chip_truth', 'T35', 'f2', {'line': 'lamp', 'mode': 'prefer_on_device'},
      [ok({'items': [{'name': 'lamp', 'qty': 1, 'cat': 'furniture', 'age_years': None, 'room': None}]}, 'cloud')],
      {'chip': 'In the cloud', 'ledger': 'cloud'})
write('t39_stale_rows', 'T39', 'f8', {'rows': [{'n': 1, 'name': 'kettle', 'qty': 1}, {'n': 2, 'name': 'toaster', 'qty': 1}, {'n': 3, 'name': 'blender', 'qty': 1}],
                                      'before_answer': {'rename': 2, 'delete': 3}, 'currency': 'USD', 'country': 'US'},
      [ok({'estimates': [{'n': 1, 'low': 20, 'high': 40}, {'n': 2, 'low': 25, 'high': 50}, {'n': 3, 'low': 30, 'high': 80}]}, 'cloud')],
      {'priced': [1], 'words': 'Some items changed. Review the remaining prices.'})
write('device_busy', 'Android bad path; web device busy', 'f2', {'line': 'chair'},
      [{'deviceError': 'busy'}, {'deviceError': 'busy'}, {'deviceError': 'busy'}], {'failure': 'device_busy', 'plain_row': 'chair'})
write('no_name_plain_row', 'web bad path', 'f2', {'line': 'old sofa from the den'},
      [ok({'items': []}), ok({'items': []})], {'plain_row': 'old sofa from the den'})
print(len(os.listdir(OUT)), 'ai fixtures')
