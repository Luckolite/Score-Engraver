"""Compare attached stem directions and beam-strip heights against MuseScore SVG pages.

This diagnostic pairs vertically drawn shafts through their noteheads on aligned
five-line staff rows. It excludes ambiguous simultaneous neighbors, unsupported
shapes, mismatched pitches and unmatched rows. Actual visible beam strip centers
and isolated tips are measured separately from raw (partly hidden) shaft bases.
"""
import argparse
from bisect import bisect_left, bisect_right
from collections import Counter, defaultdict
from dataclasses import dataclass, field
from statistics import mean, median
from xml.etree import ElementTree as ET

from geometry import (extract, manifest_entries, merge_collinear_rules, numbers,
                      render_batch, staff_coordinates, staff_grids)


@dataclass(frozen=True)
class BeamStrip:
    left: float
    right: float
    top_left: float
    bottom_left: float
    top_right: float
    bottom_right: float

    def attached_center(self, x, tip, space):
        margin = .15 * space
        if x < self.left - margin or x > self.right + margin:
            return None
        t = max(0, min(1, (x - self.left) / (self.right - self.left)))
        top = self.top_left + t * (self.top_right - self.top_left)
        bottom = self.bottom_left + t * (self.bottom_right - self.bottom_left)
        return (top + bottom) / 2 if top - margin <= tip <= bottom + margin else None


@dataclass(frozen=True)
class Shaft:
    x: float                       # Fraction of staff width to its attached head.
    pitch: float                   # Half-space pitch grid in staff-relative y.
    width: float                   # Staff width in spaces, for neighboring-head exclusion.
    direction: int                 # +1 is downward, -1 is upward.
    base: float
    tip: float
    beam_center: float | None      # The strip that contains the visible shaft tip.

    @property
    def length(self):
        return abs(self.tip - self.base)


@dataclass
class Page:
    rows: list[list[Shaft]] | None
    counts: Counter
    reason: str = ""


@dataclass
class Report:
    counts: Counter = field(default_factory=Counter)
    errors: dict[str, list[float]] = field(default_factory=lambda: defaultdict(list))

    def extend(self, other):
        self.counts.update(other.counts)
        for name, values in other.errors.items():
            self.errors[name].extend(values)


def rewind(page):
    if hasattr(page, "seek"):
        page.seek(0)


def coordinates(item, attribute, x, y, scale):
    return [value * scale + (y if i % 2 else x)
            for i, value in enumerate(numbers(item.get(attribute, "")))]


def linear_path(item):
    # MuseScore and this diagnostic emit absolute line-only paths.
    return all(not c.isalpha() or c in "MLZzEe" for c in item.get("d", ""))


def beam_strip(values):
    if len(values) not in (8, 10):
        return None
    points = list(zip(values[::2], values[1::2]))
    if len(points) == 5 and points[-1] == points[0]:
        points.pop()
    if len(points) != 4:
        return None
    left, right = min(x for x, _ in points), max(x for x, _ in points)
    if right - left <= 1e-8:
        return None
    front = [y for x, y in points if abs(x - left) < 1e-6]
    back = [y for x, y in points if abs(x - right) < 1e-6]
    if len(front) != 2 or len(back) != 2:
        return None
    return BeamStrip(left, right, min(front), max(front), min(back), max(back))


def read_page(page, reference):
    rewind(page)
    counts = Counter()
    try:
        root = ET.parse(page).getroot()
    except ET.ParseError as exc:
        return Page(None, counts, str(exc))
    stems, strips, rules = [], [], []
    clipped = {node for element in root.iter() if element.get("clip-path") for node in element.iter()}
    items = ((element, 0., 0., 1.) for element in root.iter()) if reference else staff_coordinates(root)
    staff_tag = "StaffLines" if reference else "StaffRule"
    for item, x, y, scale in items:
        tag = item.get("class")
        if tag == staff_tag:
            points = coordinates(item, "points" if reference else "d", x, y, scale)
            rules.extend(points[i:i + 4] for i in range(0, len(points) - 3, 4))
            continue
        if tag not in ("Stem", "Beam"):
            continue
        counts[f"tagged_{tag.lower()}"] += 1
        if item in clipped:
            counts[f"clipped_{tag.lower()}"] += 1
            continue
        # Generated staff transforms have already been applied. A transformed
        # MuseScore primitive or a nonlinear/compound shape is outside this audit.
        if (reference and item.get("transform")) or not linear_path(item):
            counts[f"unsupported_{tag.lower()}"] += 1
            continue
        if tag == "Stem":
            points = coordinates(item, "points" if reference else "d", x, y, scale)
            if len(points) == 4 and abs(points[0] - points[2]) < 1e-6 and points[1] != points[3]:
                stems.append(points)
            else:
                counts["unsupported_stem"] += 1
        else:
            strip = beam_strip(coordinates(item, "d", x, y, scale))
            if strip is None:
                counts["unsupported_beam"] += 1
            else:
                strips.append(strip)
    counts["vertical_stem"] = len(stems)
    counts["beam_strip"] = len(strips)
    if not rules and not stems:
        return Page([], counts)
    try:
        grids = staff_grids(merge_collinear_rules(rules))
        rewind(page)
        heads, _ = extract(page, reference, allow_empty=True)
    except (ValueError, ET.ParseError) as exc:
        counts["unsupported_page_stem"] = len(stems)
        return Page(None, counts, str(exc))
    if len(grids) != len(heads):
        counts["unsupported_page_stem"] = len(stems)
        return Page(None, counts, "different staff and head rosters")
    absolute_heads = sorted((left + h.x * space, top + h.y * space, row, h.y, space)
                            for row, ((left, top, _, space), notes) in enumerate(zip(grids, heads))
                            for h in notes)
    head_x = [h[0] for h in absolute_heads]
    radius = max(space for _, _, _, space in grids)
    rows = [[] for _ in grids]
    for x, y, _, end in stems:
        # Both renderers start a vertical shaft at its notehead and end it at
        # the flag or attached beam. Use the closest plausible optical center.
        nearby = []
        for hx, hy, row, pitch, space in absolute_heads[bisect_left(head_x, x - radius):bisect_right(head_x, x + radius)]:
            if abs(hx - x) <= .95 * space and abs(hy - y) <= .56 * space:
                distance = (abs(hy - y) + .3 * abs(hx - x)) / space
                nearby.append((distance, row, pitch, hx))
        if not nearby:
            counts["unattached_stem"] += 1
            continue
        _, row, pitch, hx = min(nearby)
        left, top, right, space = grids[row]
        if right <= left:
            counts["unattached_stem"] += 1
            continue
        centers = [center for strip in strips
                   if (center := strip.attached_center(x, end, space)) is not None]
        center = min(centers, key=lambda center: abs(center - end)) if centers else None
        rows[row].append(Shaft((hx - left) / (right - left), pitch, (right - left) / space,
                               1 if end > y else -1, (y - top) / space, (end - top) / space,
                               None if center is None else (center - top) / space))
    counts["attached_stem"] = sum(map(len, rows))
    return Page(rows, counts)


def unpaired(report, output, reference):
    report.counts["unpaired_output_stem"] += len(output)
    report.counts["unpaired_reference_stem"] += len(reference)


def crowded(stems, i):
    return any(abs(stems[i].x - stems[j].x) * stems[i].width < 1.3
               for j in (i - 1, i + 1) if 0 <= j < len(stems))


def compare_row(output, reference, report):
    if len(output) != len(reference):
        report.counts["row_count_mismatch"] += 1
        unpaired(report, output, reference)
        return
    output = sorted(output, key=lambda s: (s.x, s.pitch))
    reference = sorted(reference, key=lambda s: (s.x, s.pitch))
    if any(abs(a.x - b.x) > .035 for a, b in zip(output, reference)):
        report.counts["row_order_mismatch"] += 1
        unpaired(report, output, reference)
        return
    report.counts["paired_row"] += 1
    for i, (a, b) in enumerate(zip(output, reference)):
        if crowded(output, i) or crowded(reference, i):
            report.counts["ambiguous_pair"] += 1
            continue
        if round(a.pitch * 2) != round(b.pitch * 2):
            report.counts["pitch_mismatch"] += 1
            continue
        report.counts["paired_pitch"] += 1
        if a.direction != b.direction:
            report.counts["direction_mismatch"] += 1
            continue
        report.counts["paired_direction"] += 1
        report.errors["Raw shaft length"].append(abs(a.length - b.length))
        report.errors["Attachment base"].append(abs(a.base - b.base))
        if a.beam_center is None and b.beam_center is None:
            report.errors["Unbeamed tip"].append(abs(a.tip - b.tip))
        elif a.beam_center is not None and b.beam_center is not None:
            report.errors["Attached beam tip"].append(abs(a.tip - b.tip))
            report.errors["Attached beam center"].append(abs(a.beam_center - b.beam_center))
        else:
            report.counts["beam_membership_mismatch"] += 1


def compare_pages(output, reference, report):
    for prefix, page in (("output", output), ("reference", reference)):
        if page is not None:
            report.counts.update({f"{prefix}_{name}": value for name, value in page.counts.items()})
    if output is None or reference is None:
        report.counts["unpaired_page"] += 1
    elif output.rows is None or reference.rows is None:
        report.counts["unsupported_page_pair"] += 1
    elif len(output.rows) != len(reference.rows):
        report.counts["staff_roster_mismatch"] += 1
    else:
        report.counts["paired_page"] += 1
        for a, b in zip(output.rows, reference.rows):
            compare_row(a, b, report)
        return
    unpaired(report, [s for row in (output.rows or []) for s in row] if output else [],
             [s for row in (reference.rows or []) for s in row] if reference else [])


def compare_score(pages, refs):
    report, exclusions = Report(), []
    if len(pages) != len(refs):
        # A changed page turn may move every subsequent staff row. Without
        # a shared measure identity, even an equal-looking prefix is uncertain.
        report.counts["page_count_mismatch_score"] += 1
        for page in pages:
            compare_pages(read_page(page, False), None, report)
        for page in refs:
            compare_pages(None, read_page(page, True), report)
    else:
        for page_number, (a, b) in enumerate(zip(pages, refs), 1):
            output = read_page(a, False)
            reference = read_page(b, True)
            compare_pages(output, reference, report)
            reasons = [f"{name}: {page.reason}" for name, page in (("output", output), ("reference", reference))
                       if page.reason]
            if reasons:
                exclusions.append((page_number, "; ".join(reasons)))
    return report, exclusions

def display(report):
    counts = report.counts
    for prefix in ("output", "reference"):
        print(f"{prefix.capitalize()} tagged shafts {counts[f'{prefix}_tagged_stem']}, vertical {counts[f'{prefix}_vertical_stem']}, "
              f"attached {counts[f'{prefix}_attached_stem']}, unattached {counts[f'{prefix}_unattached_stem']}, "
              f"unsupported or clipped {counts[f'{prefix}_unsupported_stem'] + counts[f'{prefix}_clipped_stem']}, "
              f"on unsupported pages {counts[f'{prefix}_unsupported_page_stem']}")
        print(f"{prefix.capitalize()} beam strips {counts[f'{prefix}_beam_strip']}, "
              f"unsupported or clipped {counts[f'{prefix}_unsupported_beam'] + counts[f'{prefix}_clipped_beam']}")
    print(f"{counts['page_count_mismatch_score']} scores with different page counts; "
          f"{counts['paired_page']} aligned pages, {counts['unpaired_page']} unpaired, "
          f"{counts['unsupported_page_pair']} unsupported, {counts['staff_roster_mismatch']} staff-roster mismatches")
    print(f"{counts['paired_row']} aligned rows, {counts['row_count_mismatch']} unequal shaft counts, "
          f"{counts['row_order_mismatch']} order mismatches; {counts['unpaired_output_stem']} output and "
          f"{counts['unpaired_reference_stem']} reference attached shafts unpaired")
    print(f"{counts['paired_pitch']} pitch-matched pairs, {counts['ambiguous_pair']} ambiguous neighbors, "
          f"{counts['pitch_mismatch']} differing pitches; {counts['paired_direction']} matching directions, "
          f"{counts['direction_mismatch']} opposite, {counts['beam_membership_mismatch']} beam membership mismatches")
    print("Quantity                 Count    Mean error   Median error   95th percentile (staff spaces)")
    for name in ("Raw shaft length", "Attachment base", "Unbeamed tip", "Attached beam tip", "Attached beam center"):
        values = report.errors[name]
        if values:
            p95 = sorted(values)[int(.95 * (len(values) - 1))]
            print(f"{name:23} {len(values):8} {mean(values):12.4f} {median(values):14.4f} {p95:16.4f}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", help="Reference TSV used by geometry.py")
    parser.add_argument("--classpath", default="build", help="Java classes for batch rendering")
    args = parser.parse_args()
    entries = manifest_entries(args.manifest)
    total = Report()
    for i, pages, refs, _ in render_batch(args.manifest, entries, args.classpath, rhythm=True):
        report, exclusions = compare_score(pages, refs)
        for page_number, reason in exclusions:
            print(f"Input {i}, page {page_number} excluded: {reason}")
        counts = report.counts
        excluded_rows = counts["row_count_mismatch"] + counts["row_order_mismatch"]
        excluded_pages = counts["unpaired_page"] + counts["unsupported_page_pair"] + counts["staff_roster_mismatch"]
        print(f"Input {i}: {counts['paired_direction']}/{counts['paired_pitch']} matching directions, "
              f"{counts['ambiguous_pair']} ambiguous, {counts['pitch_mismatch']} pitch mismatches; "
              f"{excluded_rows} rows and {excluded_pages} pages excluded, "
              f"{counts['unpaired_output_stem']} output and {counts['unpaired_reference_stem']} reference shafts unpaired, "
              f"{counts['output_unattached_stem']}/{counts['reference_unattached_stem']} unattached")
        total.extend(report)
    display(total)
    return not total.counts["paired_pitch"]


if __name__ == "__main__":
    raise SystemExit(main())
