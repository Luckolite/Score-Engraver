"""Compare ordinary and cross notehead types against calibrated MuseScore SVGs."""
import argparse
from collections import Counter
from xml.etree import ElementTree as ET

import geometry
import reference_notes


STANDARD = ("whole", "half", "filled", "breve")
CROSS = ("cross whole", "cross half", "cross filled", "cross breve")
CODES = dict(zip((0xe0a2, 0xe0a3, 0xe0a4, 0xe0a0, 0xe0a7, 0xe0a8, 0xe0a9, 0xe0a6),
                 STANDARD + CROSS))


def counts(pages, refs, controls):
    actual, expected = Counter(), Counter()
    for page in pages:
        for item, *_ in geometry.staff_coordinates(ET.parse(page).getroot()):
            if item.get("data-head-radius") and item.text and len(item.text) == 1:
                actual[CODES.get(ord(item.text), "other")] += 1
    for ref in refs:
        for item in reference_notes.notes(ET.parse(ref).getroot()):
            expected[reference_notes.classify(item, controls) or "other"] += 1
    return actual, expected


def batch(manifest, classpath, standard, cross):
    controls = []
    for path in standard:
        controls.extend(reference_notes.templates(path, STANDARD))
    for path in cross:
        controls.extend(reference_notes.templates(path, CROSS))
    entries = geometry.manifest_entries(manifest)
    matched = 0
    actual_total, expected_total = Counter(), Counter()
    for i, pages, refs, _ in geometry.render_batch(manifest, entries, classpath):
        actual, expected = counts(pages, refs, controls)
        actual_total.update(actual)
        expected_total.update(expected)
        if actual == expected and not actual["other"]:
            matched += 1
        else:
            print(f"Input {i}: {dict(actual)} vs {dict(expected)}")
    print(f"{matched}/{len(entries)} scores matched all classified notehead types")
    print(f"Actual {dict(actual_total)}")
    print(f"Reference {dict(expected_total)}")
    return matched != len(entries)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--batch", required=True, help="Pitched-score reference TSV, excluding tablature")
    parser.add_argument("--classpath", default="build")
    parser.add_argument("--standard", action="append", required=True,
                        help="SVG of standard-heads.musicxml, once for each reference music font")
    parser.add_argument("--cross", action="append", default=[],
                        help="SVG of cross-heads.musicxml, once for each reference music font")
    args = parser.parse_args()
    raise SystemExit(batch(args.batch, args.classpath, args.standard, args.cross))
