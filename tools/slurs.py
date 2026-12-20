"""Profile slur or tie outlines by chord length in Score Engraver and reference SVG pages."""
import argparse
from bisect import bisect_right
from dataclasses import dataclass
from math import atan2, degrees
from statistics import median
from xml.etree import ElementTree as ET

from geometry import manifest_entries, numbers, render_batch


@dataclass(frozen=True)
class Shape:
    span: float
    lift: float
    angle: float
    tip: float
    middle: float
    reversal: bool


def outline(path, space):
    """Read a stroked centerline or a closed pair of cubic curves."""
    commands = path.get("d", "")
    letters = "".join(c for c in commands if c.isalpha() and c not in "Ee").rstrip("zZ")
    coords = numbers(commands)
    stroked = letters == "MC" and len(coords) == 8 and path.get("fill") == "none"
    if not stroked and (letters, len(coords)) not in (("MCC", 14), ("MCLC", 16)):
        return None
    points = [complex(x, y) / space for x, y in zip(coords[::2], coords[1::2])]
    a, b, c, d = points[:4]
    if a == d:
        return None
    if stroked:
        e, f = c, b
    else:
        e, f, end = points[-3:]
        if abs(a - end) > .01 or abs(points[-4] - d) > .01:
            return None

    # Express both shoulders in coordinates parallel and normal to the end-to-end chord.
    span = abs(d - a)
    axis = (d - a) / span
    left = ((b + f) / 2 - a) / axis
    right = (d - (c + e) / 2) / axis
    angle = (abs(degrees(atan2(left.imag, left.real))) + abs(degrees(atan2(right.imag, right.real)))) / 2
    tip = float(path.get("stroke-width", 0)) / space
    middle = tip + .375 * abs(((b - f + c - e) / axis).imag)
    lift = .375 * abs(left.imag - right.imag)

    def turns(p, q, r, s):
        first = ((q - p).conjugate() * (r - q)).imag
        last = ((r - q).conjugate() * (s - r)).imag
        return first, last

    outer, inner = turns(a, b, c, d), turns(d, e, f, a)
    reversal = (outer[0] * outer[1] < -1e-9 or inner[0] * inner[1] < -1e-9
                or sum(outer) * sum(inner) > 1e-9)
    return Shape(span, lift, angle, tip, middle, reversal)


def shapes(page, ties=False):
    group, segment, local = ("Tie", "TieSegment", "TIE") if ties else ("Slur", "SlurSegment", "SLUR")
    root = ET.parse(page)
    rows = sorted(numbers(p.get("points"))[1] for p in root.iter()
                  if p.get("class") == "StaffLines" and p.get("points"))
    # MuseScore uses page coordinates. The other two renderers use staff spaces.
    gaps = [b - a for a, b in zip(rows, rows[1:]) if b > a]
    page_space = median(gaps) if gaps else None
    for item in root.iter():
        kind = item.get("class")
        if kind not in (group, segment, local):
            continue
        path = item.find(".//{*}path") if kind == group else item
        space = page_space if kind == segment else 1
        if path is None or space is None:
            yield None
        else:
            yield outline(path, space)


def report(name, items):
    limits = (2, 3, 4, 6, 8, 12, 18, 26, 40)
    groups = [[] for _ in range(len(limits) + 1)]
    skipped = reversals = 0
    for shape in items:
        if shape is None:
            skipped += 1
            continue
        groups[bisect_right(limits, shape.span)].append(shape)
        reversals += shape.reversal
    print(f"{name}: {len(items) - skipped} measured, {skipped} skipped, {reversals} outline reversals")
    print("Span range  Count   Span   Lift  Angle    Tip Middle")
    for low, high, group in zip((0, *limits), (*limits, "inf"), groups):
        if group:
            values = [median(getattr(row, key) for row in group)
                      for key in ("span", "lift", "angle", "tip", "middle")]
            print(f"{low:2} to {high!s:3}   {len(group):5}", *(f"{v:6.3f}" for v in values))
    return skipped or reversals or not items


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", help="Reference TSV used by geometry.py")
    parser.add_argument("--classpath", default="build")
    parser.add_argument("--ties", action="store_true", help="Compare tie outlines, excluding let-ring marks")
    args = parser.parse_args()
    generated, reference = [], []
    entries = manifest_entries(args.manifest)
    for _, pages, refs, _ in render_batch(args.manifest, entries, args.classpath):
        for page in pages:
            generated.extend(shapes(page, args.ties))
        for path in refs:
            reference.extend(shapes(path, args.ties))
    report("Reference", reference)
    return bool(report("Score Engraver", generated))


if __name__ == "__main__":
    raise SystemExit(main())
