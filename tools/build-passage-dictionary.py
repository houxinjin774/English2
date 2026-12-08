#!/usr/bin/env python3
"""Extract the compact English2 passage dictionary from a pinned ECDICT CSV."""

from collections import Counter
import csv
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys


REVISION = '39cfb9672c0906b63569e0453c2e6abfb9ab182a'
CSV_SHA256 = 'd1ecbdf9ee2b920afb6f430ca6b6bb9f559588cf0dff86e04bd255f9390843cc'
WORD = re.compile(r"[A-Za-z]+(?:['’][A-Za-z]+)*")
HAN = re.compile(r'[\u3400-\u9fff]')
FORM_NOTE = re.compile(
    r"^(?:[a-z]{1,4}\.\s+)?([a-z.'-]+)(?:的|之)(?:现在[时式]|过去[时式]|过去分词|现在分词|名词复数|单数|复数|第三人称|第二人称|比较级|最高级)[\u3400-\u9fff]*[。.]?$",
    re.IGNORECASE,
)
DOMAIN_NOTE = re.compile(r'^(?:[a-z]{1,4}\.\s+)?\[([^\]]{1,6})\]')
PHONETIC_MARKS = str.maketrans({
    "'": 'ˈ', '.': 'ˌ', ':': 'ː', 'ә': 'ə', 'є': 'ɛ', 'ε': 'ɛ', 'g': 'ɡ',
})
SINGLE_PHONETIC = re.compile(r'[a-zɑæʌɒɛɜɚɝəɪɔʊʃʒθðŋɡʧʤɹɾˌˈː]{1,80}')
MAX_DEFINITIONS = 1500
MAX_INFLECTIONS = 300
MAX_GLOSS_BYTES = 96


def word_key(word):
    return word.replace('’', "'").lower()


def read_passages(html_file):
    code = """
    const fs = require('node:fs');
    const html = fs.readFileSync(process.argv[1], 'utf8');
    const start = html.indexOf('var DICT =');
    const end = html.indexOf('var TYPE_META =', start);
    const result = new Function(html.slice(start, end) + `
      return {
        dictionary: Object.keys(DICT),
        passages: ALL_PAPERS.filter(p => p.type === '阅读理解' || p.type === '新题型')
          .map(p => p.passage).filter(p => typeof p === 'string' && p.length),
      };
    `)();
    process.stdout.write(JSON.stringify(result));
    """
    return json.loads(subprocess.check_output(['node', '-e', code, html_file], encoding='utf-8'))


def dictionary_rows(file):
    with open(file, encoding='utf-8-sig', newline='') as data:
        for row in csv.DictReader(data):
            word = row['word']
            if WORD.fullmatch(word):
                yield word_key(word), row


def concise_translation(lines, lemma):
    candidates = [line for line in lines if HAN.search(line) and not FORM_NOTE.fullmatch(line)]
    main = [line for line in candidates if not DOMAIN_NOTE.match(line)]
    candidates = main or ([line for line in candidates if DOMAIN_NOTE.match(line).group(1) != '网络'] if not lemma else [])
    candidates.sort(key=lambda line: not line.startswith('aux.'))
    senses = []
    for line in candidates[:2]:
        if len(candidates) > 1 and not senses:
            available = min(MAX_GLOSS_BYTES - 1, max(MAX_GLOSS_BYTES // 2, MAX_GLOSS_BYTES - 1 - len(candidates[1].encode('utf-8'))))
        else:
            available = MAX_GLOSS_BYTES - len('\n'.join(senses).encode('utf-8')) - bool(senses)
        if len(line.encode('utf-8')) > available:
            boundaries = [m.start() for m in re.finditer(r'[,，;；]', line)]
            fitting = [b for b in boundaries if len(line[:b].encode('utf-8')) <= available and HAN.search(line[:b])]
            if not fitting:
                continue
            line = line[:fitting[-1]].rstrip()
        senses.append(line)
    return '\n'.join(senses)


def parse_definition(row):
    text = row['translation'].replace(r'\r\n', '\n').replace(r'\n', '\n').replace(r'\r', '\n')
    lines = [line.strip() for line in text.splitlines()]
    lemma = next((part[2:] for part in row['exchange'].split('/') if part.startswith('0:')), '')
    if not lemma:
        references = (FORM_NOTE.fullmatch(line) for line in lines)
        lemma = next((match.group(1) for match in references if match), '')
    return concise_translation(lines, lemma), lemma


def parse_phonetic(value):
    value = value.strip()
    # ECDICT uses dots for secondary stress and also to separate pronunciations.
    # Keep the stress reading only alongside legacy primary stress.
    if '.' in value and ("'" not in value or value.count('.') != 1):
        return ''
    phonetic = value.translate(PHONETIC_MARKS)
    return phonetic if SINGLE_PHONETIC.fullmatch(phonetic) else ''


def preferred(dictionary, key, value, is_lowercase):
    if key not in dictionary or is_lowercase:
        dictionary[key] = value


def main(html_file, csv_file, output):
    with open(csv_file, 'rb') as data:
        checksum = hashlib.sha256()
        for block in iter(lambda: data.read(1024 * 1024), b''):
            checksum.update(block)
    if checksum.hexdigest() != CSV_SHA256:
        raise SystemExit(f'Expected the original ECDICT ecdict.csv at revision {REVISION}')

    source = read_passages(html_file)
    token_frequencies = Counter(word_key(m) for p in source['passages'] for m in WORD.findall(p))
    built_in = set(source['dictionary'])

    candidates = {}
    forms = {}
    for key, row in dictionary_rows(csv_file):
        if key not in token_frequencies or key in built_in:
            continue
        lower = row['word'] == key
        translation, lemma = parse_definition(row)
        if translation:
            preferred(candidates, key, translation, lower)
        if WORD.fullmatch(lemma) and word_key(lemma) != key:
            preferred(forms, key, word_key(lemma), lower)

    missing_bases = {base for base in forms.values() if base not in candidates and base not in built_in}
    for key, row in dictionary_rows(csv_file):
        if key in missing_bases:
            translation, _ = parse_definition(row)
            if translation:
                preferred(candidates, key, translation, row['word'] == key)

    weights = Counter({word: token_frequencies[word] for word in candidates})
    for form, base in forms.items():
        if form not in candidates and base in candidates:
            weights[base] += token_frequencies[form]
    ranked = sorted(candidates, key=lambda word: (-weights[word], word))
    definitions = {word: candidates[word] for word in sorted(ranked[:MAX_DEFINITIONS])}
    base_keys = built_in | definitions.keys()
    eligible_forms = [form for form, base in forms.items() if form not in base_keys and base in base_keys]
    eligible_forms.sort(key=lambda word: (-token_frequencies[word], word))
    inflections = {form: forms[form] for form in sorted(eligible_forms[:MAX_INFLECTIONS])}

    lookup_keys = base_keys | inflections.keys()
    phonetics = {}
    for key, row in dictionary_rows(csv_file):
        if key in lookup_keys:
            phonetic = parse_phonetic(row['phonetic'])
            if phonetic:
                preferred(phonetics, key, phonetic, row['word'] == key)
    phonetics = dict(sorted(phonetics.items()))

    extract = {'definitions': definitions, 'inflections': inflections, 'phonetics': phonetics}
    data = json.dumps(extract, ensure_ascii=False, indent=2).replace('<', r'\u003c') + '\n'
    Path(output).write_text(data, encoding='utf-8')

    def count(keys):
        matched = token_frequencies.keys() & keys
        return len(matched), sum(token_frequencies[word] for word in matched)

    print(f'ECDICT revision {REVISION}')
    print(f'{len(source["passages"])} passages, {len(token_frequencies)} token types, {sum(token_frequencies.values())} tokens')
    print(f'Original direct, types/tokens: {count(built_in)}')
    print(f'Original + new direct, types/tokens: {count(base_keys)}')
    print(f'Original + new + inflections, types/tokens: {count(base_keys | inflections.keys())}')
    print(f'{len(definitions)} definitions, {len(inflections)} inflection aliases, '
          f'{len(phonetics)} phonetics, {len(data.encode("utf-8"))} JSON bytes')


if __name__ == '__main__':
    if len(sys.argv) != 4:
        raise SystemExit('usage: english2-build-dictionary.py KAOYAN_HTML PINNED_ECDICT_CSV OUTPUT_JSON')
    main(*sys.argv[1:])
