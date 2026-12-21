"""Profile slur or tie outlines by chord length in Score Engraver and reference SVG pages."""
import argparse
from bisect import bisect_right
from dataclasses import dataclass
from math import atan2, degrees
from statistics import mean, median
from xml.etree import ElementTree as ET

from geometry import (extract, manifest_entries, merge_collinear_rules, numbers,
                      render_batch, staff_coordinates)


@dataclass(frozen=True)
class Shape:
    span: float
    lift: float
    angle: float
    tip: float
    middle: float
    reversal: bool


def control_points(path, space):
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

    return a, b, c, d, e, f


def outline(path, space):
    points = control_points(path, space)
    if points is None:
        return None
    a, b, c, d, e, f = points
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


@dataclass(frozen=True)
class Positioned:
    staff: int
    left: float
    right: float
    start: float
    end: float
    span: float
    arch: float
    thickness: float


def positioned(page, reference, ties=False):
    """Normalize a curve by its nearest staff's rules and physical spacing."""
    if hasattr(page, "seek"):
        page.seek(0)
    rows, _ = extract(page, reference, allow_empty=True)
    if hasattr(page, "seek"):
        page.seek(0)
    root = ET.parse(page).getroot()
    wanted = ("TieSegment" if ties else "SlurSegment") if reference else ("TIE" if ties else "SLUR")
    elements = ((item, 0., 0., 1.) for item in root.iter()) if reference else staff_coordinates(root)
    rules, curves = [], []
    for item, offset_x, offset_y, scale in elements:
        kind = item.get("class")
        if reference and kind == "StaffLines":
            rules.append(numbers(item.get("points", "")))
        elif not reference and kind == "StaffRule":
            rules.append([value * scale + (offset_y if i % 2 else offset_x)
                          for i, value in enumerate(numbers(item.get("d", "")))])
        elif kind == wanted:
            controls = control_points(item, 1)
            if controls is None:
                continue
            transform = numbers(item.get("transform", "matrix(1,0,0,1,0,0)")) if reference else (1, 0, 0, 1, 0, 0)
            if len(transform) != 6:
                continue
            a, b, c, d, x, y = transform
            curves.append(tuple(complex(offset_x + scale * (a * pt.real + c * pt.imag + x),
                                        offset_y + scale * (b * pt.real + d * pt.imag + y)) for pt in controls))
    rules = merge_collinear_rules(rules)
    if len(rules) != len(rows) * 5:
        raise ValueError("Matched curve comparison requires five-line staves")
    staves = [(rules[i][0], rules[i][1], rules[i][2], (rules[i + 4][1] - rules[i][1]) / 4)
              for i in range(0, len(rules), 5)]
    result = []
    for a, b, c, d, e, f in curves:
        center = (a, (b + f) / 2, (c + e) / 2, d)
        if a.real > d.real:
            center = center[::-1]
        start, left_control, right_control, end = center
        span = end.real - start.real
        if span <= 1e-6 or not staves:
            continue
        midpoint = (start.imag + end.imag) / 2
        staff = min(range(len(staves)), key=lambda i: abs((midpoint - staves[i][1]) / staves[i][3] - 2))
        left, top, right, space = staves[staff]
        width = right - left
        if width <= 0:
            continue
        slope = (end.imag - start.imag) / span
        lift = sum(pt.imag - start.imag - (pt.real - start.real) * slope for pt in center[1:3]) * .375 / space
        thickness = (abs(b - f) + abs(c - e)) / (2 * space)
        result.append(Positioned(staff, (start.real - left) / width, (end.real - left) / width,
                                 (start.imag - top) / space, (end.imag - top) / space,
                                 span / space, lift, thickness))
    return [len(row) for row in rows], result


def match_curves(output, reference):
    """Pair same-side curves in one staff row by the closest normalized tips."""
    candidates = []
    for i, a in enumerate(output):
        for j, b in enumerate(reference):
            if a.staff != b.staff or a.arch * b.arch < 0:
                continue
            x = abs(a.left - b.left), abs(a.right - b.right)
            y = abs(a.start - b.start), abs(a.end - b.end)
            if max(x) <= .04 and max(y) <= 4:
                candidates.append((sum(x) + .008 * sum(y), i, j))
    used_output, used_reference, matches = set(), set(), []
    for _, i, j in sorted(candidates):
        if i in used_output or j in used_reference:
            continue
        used_output.add(i)
        used_reference.add(j)
        matches.append((output[i], reference[j]))
    return matches, len(output) - len(used_output), len(reference) - len(used_reference)


def direction_pairs(output, reference, matched):
    """Pair leftover curves approximately, including neighboring staff rows."""
    used_output = {id(a) for a, _ in matched}
    used_reference = {id(b) for _, b in matched}
    candidates = []
    for i, a in enumerate(output):
        if id(a) in used_output:
            continue
        for j, b in enumerate(reference):
            if id(b) in used_reference or abs(a.staff - b.staff) > 1:
                continue
            x = abs(a.left - b.left), abs(a.right - b.right)
            y = abs(a.start - b.start), abs(a.end - b.end)
            if max(x) <= .07 and (a.staff != b.staff or max(y) <= 8):
                candidates.append((sum(x) + .006 * sum(y) + .025 * abs(a.staff - b.staff), i, j))
    additional = opposite = 0
    for _, i, j in sorted(candidates):
        a, b = output[i], reference[j]
        if id(a) in used_output or id(b) in used_reference:
            continue
        used_output.add(id(a))
        used_reference.add(id(b))
        if a.arch * b.arch < 0:
            opposite += 1
        else:
            additional += 1
    return additional, opposite, len(output) - len(used_output), len(reference) - len(used_reference)


def paired_report(manifest, classpath, ties=False, directions=False):
    """Compare approximate corresponding curves on pages with matching staff note counts."""
    pairs = []
    unpaired_output = unpaired_reference = comparable_pages = skipped_pages = 0
    aligned = opposite = remaining_output = remaining_reference = 0
    for _, pages, refs, _ in render_batch(manifest, manifest_entries(manifest), classpath):
        skipped_pages += abs(len(pages) - len(refs))
        for page, reference in zip(pages, refs):
            try:
                notes, output = positioned(page, False, ties)
                other_notes, other = positioned(reference, True, ties)
            except (ValueError, ET.ParseError):
                skipped_pages += 1
                continue
            if notes != other_notes:
                skipped_pages += 1
                continue
            comparable_pages += 1
            matched, missing, extra = match_curves(output, other)
            pairs.extend(matched)
            unpaired_output += missing
            unpaired_reference += extra
            if directions:
                same, different, left, right = direction_pairs(output, other, matched)
                aligned += same
                opposite += different
                remaining_output += left
                remaining_reference += right
    print(f"{comparable_pages} comparable pages, {skipped_pages} skipped; {len(pairs)} paired curves, "
          f"{unpaired_output} output and {unpaired_reference} reference curves unpaired")
    if directions:
        print(f"Curve side audit: {len(pairs)} strict same-side pairs, {aligned} broader same-side pairs, "
              f"{opposite} broader opposite-side pairs; {remaining_output} output and "
              f"{remaining_reference} reference still unpaired")
    if not pairs:
        return True
    print("Quantity                Output median Reference median Mean absolute error Median absolute error")
    for name, value in (("Arch height", lambda c: abs(c.arch)), ("Thickness", lambda c: c.thickness),
                        ("Horizontal span", lambda c: c.span), ("Start height", lambda c: c.start),
                        ("End height", lambda c: c.end)):
        errors = [abs(value(a) - value(b)) for a, b in pairs]
        print(f"{name:23} {median(value(a) for a, _ in pairs):13.3f} {median(value(b) for _, b in pairs):16.3f} "
              f"{mean(errors):19.3f} {median(errors):21.3f}")
    print("Reference span     Count  Output median arch  Reference median arch  Mean absolute arch error")
    for low, high in zip((0, 5, 10, 20, 40), (5, 10, 20, 40, float("inf"))):
        group = [(a, b) for a, b in pairs if low <= b.span < high]
        if group:
            error = mean(abs(abs(a.arch) - abs(b.arch)) for a, b in group)
            print(f"{low:2} to {high!s:4} {len(group):8} {median(abs(a.arch) for a, _ in group):19.3f} "
                  f"{median(abs(b.arch) for _, b in group):22.3f} {error:24.3f}")
    return directions and opposite > 0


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
    parser.add_argument("--matched", action="store_true", help="Pair curves on comparable pages using staff-relative tips")
    parser.add_argument("--directions", action="store_true", help="Also compare curve sides using broader tip matches")
    args = parser.parse_args()
    if args.matched or args.directions:
        return int(paired_report(args.manifest, args.classpath, args.ties, args.directions))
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
