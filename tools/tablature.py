"""Compare printed frets on each string against full-notation reference_renderer SVG."""
import argparse
from xml.etree import ElementTree as ET

from geometry import reference_renderer, numbers


def strings(path, count, reference):
    lines, frets = [], []
    for item in ET.parse(path).iter():
        if reference:
            if item.get("class") == "StaffSymbol":
                reference_renderer(item, lines, [])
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


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output")
    parser.add_argument("reference")
    parser.add_argument("--strings", type=int, default=6)
    args = parser.parse_args()
    print(f"{compare(args.output, args.reference, args.strings)} frets matched in string order")
