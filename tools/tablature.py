"""Compare printed frets on each string against full-notation reference SVG."""
import argparse
import subprocess
from xml.etree import ElementTree as ET

from geometry import tagged_reference, numbers, manifest_entries
import reference_notes


def strings(path, count, reference):
    lines, frets = [], []
    for item in ET.parse(path).iter():
        if reference:
            if item.get("class") == "StaffSymbol":
                tagged_reference(item, lines, [])
            elif item.get("class") == "TabNoteHead":
                # The white knockout is centred on the string. The text baseline is lower.
                box = item.find(".//{*}g/{*}rect/..")
                digits = "".join(t.text or "" for t in item.findall(".//{*}tspan"))
                if box is None or not digits.isdecimal():
                    raise ValueError("Expected numbered frets from --full-tab")
                x, y = numbers(box.attrib["transform"])
                frets.append((x, y, int(digits)))
        elif item.get("stroke-width") == "0.11":
            lines.append(numbers(item.attrib["d"]))
        elif item.get("text-anchor") == "middle" and "paint-order:stroke" in item.get("style", ""):
            if item.text and item.text.isdecimal():
                frets.append((float(item.get("x")), float(item.get("y")) - .53, int(item.text)))
    levels = sorted(line[1] for line in lines)
    if count < 1 or not levels or len(levels) % count or not frets:
        raise ValueError("Expected complete tablature systems with fret numbers")
    rows = [[] for _ in levels]
    for x, y, fret in sorted(frets):
        row = min(range(len(levels)), key=lambda i: abs(levels[i] - y))
        if abs(levels[row] - y) > .01:
            raise ValueError(f"Fret {fret} between strings at {x}, {y}")
        rows[row].append(fret)
    return rows


def compare(output, reference, count):
    actual = strings(output, count, False)
    expected = strings(reference, count, True)
    if len(actual) != len(expected):
        raise ValueError(f"String row count differs: {len(actual)} vs {len(expected)}")
    for i, (a, b) in enumerate(zip(actual, expected)):
        if a != b:
            raise ValueError(f"System {1 + i // count} string {1 + i % count}: {a} vs {b}")
    return sum(map(len, actual))


def batch_flat(manifest, classpath, control, frets):
    """Compare complete tablature pages against flattened MuseScore fret outlines."""
    templates = reference_notes.templates(control, range(frets), tablature=True)
    entries = manifest_entries(manifest)
    matched = total = 0
    command = ["java", "-cp", classpath, "org.scoreengraver.TabReference", manifest]
    proc = subprocess.Popen(command, stdout=subprocess.PIPE, text=True)
    try:
        for i, (_, *refs) in enumerate(entries, 1):
            header = proc.stdout.readline().split()
            if len(header) != 2 or header[0] != "SCORE":
                raise ValueError("Missing score in tablature stream")
            pages = int(header[1])
            exact = pages == len(refs)
            for index in range(pages):
                header = proc.stdout.readline().split()
                if len(header) != 2 or header[0] != "PAGE":
                    raise ValueError("Missing page in tablature stream")
                actual = []
                for _ in range(int(header[1])):
                    row = proc.stdout.readline()
                    if not row:
                        raise ValueError("Truncated tablature row")
                    actual.append([int(fret) for fret in row.strip().split(",") if fret])
                if index >= len(refs):
                    continue
                expected = [[reference_notes.classify(item, templates) for item in row]
                            for row in reference_notes.string_rows(refs[index])]
                if actual == expected:
                    total += sum(map(len, actual))
                else:
                    exact = False
                    print(f"Input {i}, page {index + 1}: different fret sequences")
            matched += exact
        if proc.stdout.read(1) or proc.wait():
            raise RuntimeError("Unexpected output or failure from TabReference")
    finally:
        if proc.poll() is None:
            proc.kill()
        proc.wait()
        proc.stdout.close()
    print(f"{matched}/{len(entries)} scores matched, {total} fret numbers in string order")
    return matched != len(entries)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", nargs="?")
    parser.add_argument("reference", nargs="?")
    parser.add_argument("--strings", type=int, default=6)
    parser.add_argument("--batch-flat", help="Numeric tablature-only reference TSV")
    parser.add_argument("--classpath", default="build")
    parser.add_argument("--control", help="SVG of tab-frets.mscx from the same reference font")
    parser.add_argument("--frets", type=int, default=16, help="Number of sequential frets in the control")
    args = parser.parse_args()
    if args.batch_flat:
        if not args.control or args.output or args.reference or args.frets < 1:
            parser.error("flat batch requires a control SVG and a positive fret count")
        raise SystemExit(batch_flat(args.batch_flat, args.classpath, args.control, args.frets))
    if not args.output or not args.reference:
        parser.error("provide output and reference files, or use --batch-flat")
    print(f"{compare(args.output, args.reference, args.strings)} frets matched in string order")
