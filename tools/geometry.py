"""Compare SVG pages against MuseScore or tagged reference SVG."""
import argparse
import io
import subprocess
import re
import statistics
from collections import defaultdict
from dataclasses import dataclass
from itertools import combinations, zip_longest
from xml.etree import ElementTree as ET


@dataclass(frozen=True)
class Head:
    x: float
    y: float
    size: float
    staff: int = 0


def numbers(value):
    return [float(v) for v in re.findall(r"[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?", value)]


def reference_head(item):
    path = item.attrib["d"]
    if re.search(r"[a-df-zABDF-KN-Z]", path):
        raise ValueError("Expected absolute move/line/cubic path")
    coords = numbers(path)
    xs, ys = coords[::2], coords[1::2]
    a, b, c, d, tx, ty = numbers(item.get("transform", "matrix(1,0,0,1,0,0)"))
    if a != d or b or c:
        raise ValueError("Unsupported reference transformation")
    return Head(tx + a * (min(xs) + max(xs)) / 2, ty + a * (min(ys) + max(ys)) / 2, a)


def tagged_reference(item, lines, heads):
    """Read translations from tagged reference SVG groups."""
    if item.get("class") == "StaffSymbol":
        for group in item:
            line = group.find("{*}line")
            if line is None:
                continue
            x, y = numbers(group.attrib["transform"])
            lines.append([x + float(line.get("x1")), y, x + float(line.get("x2")), y])
    elif item.get("class") == "NoteHead":
        for group in item:
            path = group.find("{*}path")
            if path is None:
                continue
            x, y = numbers(group.attrib["transform"])
            scale = numbers(path.attrib["transform"])[0] / .004
            heads.append(Head(x + .65 * scale, y, scale, int(item.get("data-staff", "0"))))


# MuseScore SVG coordinates use 1200 dpi and scale the glyphs from a
# 1.75 mm staff space. A smaller page-wide scale is not a cue-note size.
MUSESCORE_SPACE = 1200 * 1.75 / 25.4


def staff_coordinates(item, x=0.0, y=0.0, scale=1.0):
    """Apply the engraver's uniform staff transforms before comparing the grid."""
    # Range signs and free symbols can contain note shapes but no rhythmic attacks.
    if item.get("class") in ("Ambitus", "Symbol") or (item.tag.rsplit("}", 1)[-1] == "g"
            and item.get("class") in ("Articulation", "Ornament", "StaffText", "SystemText", "Expression", "PlayTechAnnotation")):
        return
    if item.get("data-staff-scale"):
        dx, dy, factor = numbers(item.attrib["transform"])
        x, y, scale = x + dx * scale, y + dy * scale, scale * factor
    yield item, x, y, scale
    for child in item:
        yield from staff_coordinates(child, x, y, scale)


def merge_collinear_rules(lines):
    """Treat separated sections of the same staff rule as one logical pitch grid."""
    rows = []
    for left, y, right, _ in sorted(lines, key=lambda line: line[1]):
        if rows and abs(y - rows[-1][1]) < 1e-6:
            rows[-1][0] = min(rows[-1][0], left)
            rows[-1][2] = max(rows[-1][2], right)
        else:
            rows.append([left, y, right, y])
    return rows


def staff_grids(lines):
    """Return left, top, right, space for merged, uniformly spaced five-line rules."""
    if not lines or len(lines) % 5:
        raise ValueError("Expected five-line staves with notes")
    staves = []
    for i in range(0, len(lines), 5):
        left, top, right, _ = lines[i]
        space = (lines[i + 4][1] - top) / 4
        if space <= 0 or any(abs(lines[i + k][1] - top - k * space) > .02 * space for k in range(1, 4)):
            raise ValueError("Expected evenly spaced five-line staves")
        staves.append((left, top, right, space))
    return staves


def extract(path, reference, allow_empty=False, *, tops=None):
    musescore = False
    lines, heads, stems, ledgers = [], [], [], []
    root = ET.parse(path).getroot()
    # Older generated pages only identify rules by their default widths.
    legacy = not reference and not any(p.get("class") == "StaffRule" for p in root.iter())
    elements = ((item, 0., 0., 1.) for item in root.iter()) if reference else staff_coordinates(root)
    for item, tx, ty, factor in elements:
        if reference:
            if item.get("class") in ("StaffSymbol", "NoteHead"):
                tagged_reference(item, lines, heads)
            elif item.get("class") == "Stem" and item.get("points"):
                stems.append(numbers(item.attrib["points"]))
            elif item.get("class") == "StaffLines":
                lines.append(numbers(item.attrib["points"]))
            elif item.get("class") == "LedgerLine" and item.get("points"):
                segment = numbers(item.attrib["points"])
                if len(segment) == 4 and segment[1] == segment[3]:
                    ledgers.append(segment)
            elif item.get("class") == "Note" and item.get("fill", "").lower() != "#ffffff":
                musescore = True
                heads.append(reference_head(item))
        elif (item.get("class") == "LedgerLine" or legacy and item.get("stroke-width") == "0.16") and item.get("d"):
            segment = [v * factor + (ty if i % 2 else tx) for i, v in enumerate(numbers(item.attrib["d"]))]
            if len(segment) == 4 and segment[1] == segment[3]:
                ledgers.append(segment)
        elif item.get("class") == "StaffRule" or legacy and item.get("stroke-width") == "0.11":
            points = [v * factor + (ty if i % 2 else tx) for i, v in enumerate(numbers(item.attrib["d"]))]
            if len(points) % 4:
                raise ValueError("Expected horizontal staff rule segments")
            lines.extend(points[i:i + 4] for i in range(0, len(points), 4))
        elif item.tag.endswith("}text") and (item.get("data-head-radius") or item.text in ("\ue0a2", "\ue0a3", "\ue0a4")):
            scale = float(item.attrib["font-size"]) / 4
            offset = float(item.get("data-head-radius", .85 if item.text == "\ue0a2" else .59))
            heads.append(Head(tx + factor * (float(item.attrib["x"]) + offset * scale),
                              ty + factor * float(item.attrib["y"]), factor * scale))
    lines = merge_collinear_rules(lines)
    if allow_empty and not lines and not heads:
        return [], []
    if not heads and not allow_empty:
        raise ValueError("Expected five-line staves with notes")
    staves = staff_grids(lines)
    if tops is not None:
        tops.extend(top / space for _, top, _, space in staves)
    rows = [[] for _ in staves]
    staff_count = max((h.staff for h in heads), default=0)
    if staff_count and len(rows) % staff_count:
        raise ValueError("Tagged comparison requires the same staff roster in each system")
    for head in heads:
        # Ledger notes can be closer to a neighbouring staff. Prefer the grid
        # the head actually sits on when the two staff centres are nearly equidistant.
        positions = [(head.y - top) / space for _, top, _, space in staves]
        eligible = range(head.staff - 1, len(rows), staff_count) if head.staff else range(len(rows))
        nearest = min(abs(positions[j] - 2) for j in eligible)
        candidates = [j for j in eligible if abs(positions[j] - 2) <= nearest + .75]
        # SVG rounding can favour a farther staff by a fraction of a pixel.
        def residual(j):
            return abs(positions[j] * 2 - round(positions[j] * 2))

        row = min(candidates, key=lambda j: (max(.01, residual(j)), abs(positions[j] - 2)))
        # On closely spaced systems a distant head can be nearer the wrong staff.
        # Require a complete run of ledger lines on the candidate grid.
        # Two staves can both be exactly on the half-space grid. A complete
        # ledger chain still disambiguates them when the grid residual is zero.
        ledger_row = None
        if ledgers and nearest > 3:
            supported = []
            for j in eligible:
                pos = positions[j]
                # A complete ledger chain can reach across an immediately adjacent staff.
                # A reference outline's optical center can differ from its grid origin by
                # a small fraction of a staff space; require the complete ledger chain too.
                if residual(j) > .02 or (abs(j - row) > 1 and abs(pos - 2) > nearest + 2):
                    continue
                _, top, _, space = staves[j]
                levels = range(5, int(pos + .01) + 1) if pos > 4 else range(-1, int(pos - .01) - 1, -1)
                if levels and all(any(x < head.x < end and abs((y - top) / space - level) < .01
                                      for x, y, end, _ in ledgers) for level in levels):
                    supported.append(j)
            if len(supported) == 1:
                ledger_row = supported[0]
                row = ledger_row
        # For a distant ledger note, trace a directly attached
        # vertical stem towards a staff. Only accept a precise half-space match.
        # A cross-staff stem can reach a different staff while its head stays on the ledger grid.
        # Use stems only when the complete ledger chain has not already resolved that grid.
        if stems and nearest > 3 and ledger_row is None:
            space = staves[row][3]
            for x, y, end_x, end_y in stems:
                if x != end_x or abs(x - head.x) > .85 * space:
                    continue
                if min(abs(y - head.y), abs(end_y - head.y)) > .35 * space:
                    continue
                tip = end_y if abs(y - head.y) < abs(end_y - head.y) else y
                target = min(eligible, key=lambda j: abs((tip - staves[j][1]) / staves[j][3] - 2))
                if residual(target) < .05:
                    row = target
                    break
        left, top, right, space = staves[row]
        size = head.size * MUSESCORE_SPACE / space if musescore else head.size if reference else head.size / space
        rows[row].append(Head((head.x - left) / space, (head.y - top) / space, size))
    return rows, [(r - l) / space for l, _, r, space in staves]


def collisions(row):
    for a, b in combinations(row, 2):
        size = (a.size + b.size) / 2
        if abs(a.x - b.x) < 1.02 * size and abs(a.y - b.y) < .87 * size:
            yield a, b


def collect(paths, reference, *, tops=None):
    """Join pages in reading order while retaining the staff index of each turn."""
    rows, widths, turns = [], [], []
    for path in paths:
        page, spans = extract(path, reference, allow_empty=len(paths) > 1, tops=tops)
        rows.extend(page)
        widths.extend(spans)
        turns.append(len(rows))
    if not any(rows):
        raise ValueError("No noteheads found across pages")
    return rows, widths, turns[:-1]


@dataclass(frozen=True)
class Result:
    matched: int
    total: int
    unmatched: int
    overlaps: int
    same_turns: bool
    vertical_errors: tuple[float, ...] = ()
    horizontal_errors: tuple[float, ...] = ()

    @property
    def exact(self):
        return not (self.unmatched or self.overlaps) and self.same_turns


def head_key(head):
    return round(2 * head.y), head.size < .85


def ordered_row(row):
    """Keep optical centres within a tenth of a space in the same chord group."""
    clusters = []
    for head in sorted(row, key=lambda h: h.x):
        if not clusters or head.x - clusters[-1][0].x > .10:
            clusters.append([])
        clusters[-1].append(head)
    return [key for cluster in clusters for key in sorted(map(head_key, cluster))]


def staff_sequences(rows, turns, staves):
    """Read left to right within each staff, keeping adjacent voices on their own rows."""
    if staves < 1 or staves > len(rows) or any(end % staves for end in [*turns, len(rows)]):
        raise ValueError("Expected a fixed number of staves on every system")
    result = [[] for _ in range(staves)]
    for index, row in enumerate(rows):
        result[index % staves].extend(ordered_row(row))
    return result


def trace_sequences(rows, turns, refs, ref_turns, staves):
    actual = staff_sequences(rows, turns, staves)
    expected = staff_sequences(refs, ref_turns, staves)
    for index, (a, b) in enumerate(zip(actual, expected), 1):
        first = next((i for i, (x, y) in enumerate(zip_longest(a, b), 1) if x != y), None)
        status = "match" if first is None else f"first difference at head {first}"
        print(f"Staff {index} sequence ({len(a)} vs {len(b)}): {status}")
    return actual == expected, sum(map(len, actual))


def trace_visible_rows(rows, refs):
    if len(rows) != len(refs):
        print("Cannot trace visible rows with different staff counts")
        return None
    for index, (a, b) in enumerate(zip(rows, refs), 1):
        if ordered_row(a) != ordered_row(b):
            print(f"Visible staff row {index}: first sequence mismatch")
            return False, sum(map(len, rows))
    print(f"Visible staff rows: {len(rows)} matched")
    return True, sum(map(len, rows))


def measure(output, reference, more_output=(), more_reference=(), trace_staves=None, *,
            traces=None, visible_traces=None):
    tops, ref_tops = [], []
    rows, widths, turns = collect([output, *more_output], False, tops=tops)
    refs, ref_widths, ref_turns = collect([reference, *more_reference], True, tops=ref_tops)
    if trace_staves == 0:
        trace = trace_visible_rows(rows, refs)
        if visible_traces is not None and trace is not None:
            visible_traces.append(trace)
    elif trace_staves is not None:
        trace = trace_sequences(rows, turns, refs, ref_turns, trace_staves)
        if traces is not None:
            traces.append(trace)
    if turns != ref_turns:
        print(f"Page turns after staff rows {turns}, reference {ref_turns}")
    if len(rows) != len(refs):
        raise ValueError(f"Staff count differs: {len(rows)} vs {len(refs)}")
    unmatched = overlaps = total = 0
    errors = []
    for i, (row, ref) in enumerate(zip(rows, refs)):
        total += len(row)
        pairs = list(collisions(row))
        overlaps += len(pairs)
        if pairs:
            print(f"Staff {i + 1} close pairs: {pairs[:3]}")
        # Match left to right at each written height, independently of SVG drawing order.
        groups = defaultdict(list)
        for head in sorted(ref, key=lambda h: -h.x):
            groups[head_key(head)].append(head)
        for head in sorted(row, key=lambda h: h.x):
            options = groups[head_key(head)]
            if not options:
                unmatched += 1
                continue
            other = options.pop()
            errors.append(abs(head.x / widths[i] - other.x / ref_widths[i]))
        unmatched += sum(map(len, groups.values()))
    print(f"{len(errors)}/{total} matched, {unmatched} unmatched heads, {overlaps} close pairs")
    if errors:
        print(f"Horizontal error in staff widths: median {statistics.median(errors):.2%}, max {max(errors):.2%}")
    vertical = ()
    if not (unmatched or overlaps) and turns == ref_turns:
        vertical = tuple(abs(a - b) for a, b in zip(tops, ref_tops))
        print(f"Vertical error in staff spaces: mean {statistics.mean(vertical):.3f}, max {max(vertical):.3f}")
    return Result(len(errors), total, unmatched, overlaps, turns == ref_turns, vertical,
                  tuple(errors) if not (unmatched or overlaps) else ())


def compare(output, reference, more_output=(), more_reference=(), trace_staves=None):
    return not measure(output, reference, more_output, more_reference, trace_staves).exact


def read_block(stream, size):
    data = stream.read(size)
    if len(data) != size:
        raise EOFError("Truncated page stream from Reference")
    return data


def read_count(stream):
    count = int.from_bytes(read_block(stream, 4), "big")
    if not count:
        raise ValueError("Empty page or score from Reference")
    return count


def manifest_entries(manifest):
    with open(manifest, encoding="utf-8") as source:
        entries = [line.rstrip("\r\n").split("\t") for line in source if line.strip()]
    if not entries or any(len(entry) < 2 for entry in entries):
        raise ValueError("Expected one score and at least one reference page per row")
    return entries


def render_batch(manifest, entries, classpath, trace_staves=None, fill=None, last_system=None, *, rhythm=False):
    """Yield one score at a time, keeping the renderer and page buffers local."""
    auto = trace_staves == "auto"
    if auto and rhythm:
        raise ValueError("Rhythm streaming does not include a fixed staff roster")
    mode = "--stream-rhythm" if rhythm else "--stream-roster" if auto else "--stream"
    command = ["java", "-cp", classpath, "org.scoreengraver.Reference", mode, manifest]
    if fill or last_system:
        command.append((fill or "source").upper().replace("-", "_"))
    if last_system:
        command.append(last_system.upper())
    with subprocess.Popen(command, stdout=subprocess.PIPE) as proc:
        for i, (_, *refs) in enumerate(entries, 1):
            roster = int.from_bytes(read_block(proc.stdout, 4), "big") if auto else trace_staves
            pages = [io.BytesIO(read_block(proc.stdout, read_count(proc.stdout)))
                     for _ in range(read_count(proc.stdout))]
            yield i, pages, refs, roster
        if proc.stdout.read(1) or proc.wait():
            raise RuntimeError("Unexpected output or failure from Reference")


def batch(manifest, classpath, trace_staves=None, fill=None, last_system=None):
    entries = manifest_entries(manifest)
    traces, visible_traces = [], []
    compared = exact = aligned = matched = total = overlaps = 0
    vertical, horizontal = [], []
    for i, pages, refs, roster in render_batch(manifest, entries, classpath, trace_staves, fill, last_system):
        print(f"Input {i}")
        try:
            result = measure(pages[0], refs[0], pages[1:], refs[1:], roster, traces=traces, visible_traces=visible_traces)
        except (ValueError, ET.ParseError) as exc:
            print(f"Cannot compare: {exc}")
            continue
        vertical.extend(result.vertical_errors)
        horizontal.extend(result.horizontal_errors)
        compared += 1
        exact += result.exact
        aligned += not result.unmatched
        matched += result.matched
        total += result.total
        overlaps += result.overlaps
    print(f"{compared}/{len(entries)} comparable, {aligned} matched all heads, "
          f"{exact} passed including page turns and close pairs")
    print(f"{matched}/{total} output heads matched, {overlaps} close pairs")
    if horizontal:
        print(f"Horizontal error for {len(horizontal)} heads in fully matched rows: "
              f"mean {statistics.mean(horizontal):.4%}, median {statistics.median(horizontal):.4%} of staff width")
    if vertical:
        print(f"Vertical error for {len(vertical)} staff rows in {exact} aligned scores: "
              f"mean {statistics.mean(vertical):.3f}, median {statistics.median(vertical):.3f} staff spaces")
    if trace_staves is not None:
        passing = [heads for same, heads in traces if same]
        print(f"Ordered head sequences: {len(passing)}/{len(traces)} matched across {sum(passing)} heads, "
              f"{len(entries) - len(traces)} untraced by fixed roster")
        if visible_traces:
            passing = [heads for same, heads in visible_traces if same]
            print(f"Visible-row sequences: {len(passing)}/{len(visible_traces)} matched across "
                  f"{sum(passing)} heads; {len(entries) - len(traces) - len(visible_traces)} untraced overall")
    return exact != len(entries)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", nargs="?")
    parser.add_argument("reference", nargs="?")
    parser.add_argument("--batch", help="Reference TSV manifest of scores and reference pages")
    parser.add_argument("--classpath", default="build", help="Java classes for batch rendering")
    parser.add_argument("--more-output", nargs="+", default=[], help="Remaining output pages in order")
    parser.add_argument("--more-reference", nargs="+", default=[], help="Remaining reference pages in order")
    parser.add_argument("--trace-staves", metavar="N|auto",
                        help="Trace head sequences across line breaks for fixed N-staff systems")
    parser.add_argument("--fill", choices=("source", "balanced", "justify", "ragged", "ragged-last"),
                        help="Page fill mode for batch rendering")
    parser.add_argument("--last-system", choices=("source", "justify", "ragged"),
                        help="Final system width for batch rendering")
    args = parser.parse_args()
    if (args.fill or args.last_system) and not args.batch:
        parser.error("layout options require --batch")
    if args.trace_staves == "auto":
        if not args.batch:
            parser.error("automatic staff counts require --batch")
    elif args.trace_staves is not None:
        if not args.trace_staves.isdecimal() or int(args.trace_staves) < 1:
            parser.error("expected a positive staff count or auto")
        args.trace_staves = int(args.trace_staves)
    if args.batch:
        if args.output or args.reference or args.more_output or args.more_reference:
            parser.error("--batch takes a manifest instead of page arguments")
        raise SystemExit(batch(args.batch, args.classpath, args.trace_staves, args.fill, args.last_system))
    if not args.output or not args.reference:
        parser.error("provide both SVG pages or use --batch")
    raise SystemExit(compare(args.output, args.reference, args.more_output, args.more_reference, args.trace_staves))
