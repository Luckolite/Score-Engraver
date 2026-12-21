"""Synthetic checks for MuseScore page scale and staff attribution."""
from contextlib import redirect_stdout
import io
import unittest

import geometry
import reference_notes
import slurs
import tablature
import stem_geometry


def page(notes=(), staves=(0,), stem=None):
    space = 0.8 * geometry.MUSESCORE_SPACE
    items = []
    for staff in staves:
        for line in range(5):
            y = (staff + line) * space
            items.append(f'<polyline class="StaffLines" points="0,{y} 800,{y}"/>')
    for height, size in notes:
        scale = .8 * size
        items.append(f'<path class="Note" transform="matrix({scale},0,0,{scale},100,{height * space})" '
                     'd="M-40,-30 L40,30"/>')
    if stem:
        start, end = stem
        items.append(f'<polyline class="Stem" points="140,{start * space} 140,{end * space}"/>')
    return io.StringIO("<svg>" + "".join(items) + "</svg>")


class GeometryTest(unittest.TestCase):
    def test_reference_outline_signature(self):
        shape = reference_notes.signature("M0,0 C2,-3 8,-3 10,0 L0,0")
        equivalent = reference_notes.signature("M20,40 C24,34 36,34 40,40 L20,40")
        tall = reference_notes.signature("M20,40 C24,28 36,28 40,40 L20,40")
        mirrored = reference_notes.signature("M10,0 C8,-3 2,-3 0,0 L10,0")
        self.assertTrue(reference_notes.similar(shape, equivalent))
        self.assertFalse(reference_notes.similar(shape, tall))
        self.assertFalse(reference_notes.similar(shape, mirrored))
        self.assertIsNone(reference_notes.signature("m0,0 l1,1"))

    def test_named_note_masks(self):
        svg = page([(1, 1), (1, 1), (2, 1)]).getvalue().replace('class="Note"', 'class="Note" fill="#FFFFFF"', 1)
        rows, _ = geometry.extract(io.StringIO(svg), True)
        self.assertEqual(len(rows[0]), 2)

    def test_interrupted_staff_keeps_one_pitch_grid(self):
        space = geometry.MUSESCORE_SPACE
        rules = "".join(f'<polyline class="StaffLines" points="{left},{y} {right},{y}"/>'
                        for i in range(5) for y in [i * space]
                        for left, right in [(0, 300), (500, 800)])
        heads = "".join(f'<path class="Note" transform="matrix(1,0,0,1,{x},{2 * space})" '
                        'd="M0,0 L20,0 L20,10 L0,10"/>'
                        for x in (100, 600))
        rows, widths = geometry.extract(io.StringIO("<svg>" + rules + heads + "</svg>"), True)
        self.assertEqual(len(rows), 1)
        self.assertEqual(len(rows[0]), 2)
        self.assertAlmostEqual(widths[0], 800 / space)

    def test_size_relative_to_staff(self):
        rows, _ = geometry.extract(page([(1, 1), (2, .7)]), True)
        regular, cue = rows[0]
        self.assertAlmostEqual(regular.size, 1)
        self.assertAlmostEqual(cue.size, .7)

    def test_ledger_chord_between_aligned_grids(self):
        for end, expected in [(2, 0), (12, 1)]:
            with self.subTest(end=end):
                rows, _ = geometry.extract(page([(8, 1)], (0, 10.5), (8, end)), True)
                self.assertEqual(len(rows[expected]), 1)

    def test_reference_ledger_chain_resolves_nearer_wrong_grid(self):
        space = .8 * geometry.MUSESCORE_SPACE
        ledgers = ''.join(f'<polyline class="LedgerLine" points="60,{y * space} 140,{y * space}"/>'
                          for y in (5, 6, 7))
        for height in (7, 6.9945):
            with self.subTest(height=height):
                svg = page([(height, 1)], (0, 8.34)).getvalue().replace('</svg>', ledgers + '</svg>')
                rows, _ = geometry.extract(io.StringIO(svg), True)
                self.assertFalse(rows[1])
                self.assertAlmostEqual(rows[0][0].y, height)

    def test_ledger_chain_takes_precedence_over_cross_staff_stem(self):
        space = .8 * geometry.MUSESCORE_SPACE
        ledger = f'<polyline class="LedgerLine" points="60,{-space} 140,{-space}"/>'
        svg = page([(-1.498, 1)], (0, 11), (-1.332, 8)).getvalue().replace('</svg>', ledger + '</svg>')
        rows, _ = geometry.extract(io.StringIO(svg), True)
        self.assertFalse(rows[1])
        self.assertAlmostEqual(rows[0][0].y, -1.498)

    def test_ledger_chain_resolves_nearer_wrong_grid(self):
        rules = "".join(f'<path stroke-width="0.11" d="M0 {top + i} L20 {top + i}"/>'
                        for top in (0, 11.1) for i in range(5))
        ledger = "".join(f'<path stroke-width="0.16" d="M4 {11.1 - i} L6 {11.1 - i}"/>'
                         for i in range(1, 5))
        note = '<text x="4.41" y="7.1" font-size="4">&#xE0A4;</text>'
        rows, _ = geometry.extract(io.StringIO('<svg xmlns="http://www.w3.org/2000/svg">' + rules + ledger + note + "</svg>"), False)
        self.assertFalse(rows[0])
        self.assertAlmostEqual(rows[1][0].y, -4)

    def test_ledger_chain_between_two_exact_grids(self):
        rules = "".join(f'<path stroke-width="0.11" d="M0 {top + i} L20 {top + i}"/>'
                        for top in (0, 11.5) for i in range(5))
        ledger = "".join(f'<path stroke-width="0.16" d="M4 {y} L6 {y}"/>' for y in (5, 6, 7, 8))
        note = '<text x="4.36" y="8" font-size="4.32">&#xE0A4;</text>'
        svg = '<svg xmlns="http://www.w3.org/2000/svg">' + rules + ledger + note + "</svg>"
        rows, _ = geometry.extract(io.StringIO(svg), False)
        self.assertEqual(rows[0][0].y, 8)
        self.assertFalse(rows[1])

    def test_generated_staff_scaling_preserves_height_and_size_class(self):
        rules = "".join(f'<path stroke-width="0.11" d="M0 {i} L20 {i}"/>' for i in range(5))
        note = '<text x="4.41" y="2" font-size="4" data-head-radius=".59">&#xE0A4;</text>'
        svg = ('<svg xmlns="http://www.w3.org/2000/svg">' + rules + note
               + '<g data-staff-scale=".7" transform="translate(0 10) scale(.7)">'
               + rules + note + '</g></svg>')
        rows, widths = geometry.extract(io.StringIO(svg), False)
        self.assertEqual([geometry.head_key(row[0]) for row in rows], [(4, False), (4, False)])
        self.assertAlmostEqual(widths[0], widths[1])

    def test_free_symbols_and_ambitus_do_not_count_as_rhythmic_notes(self):
        rules = "".join(f'<path class="StaffRule" stroke-width="0.11" d="M0 {i} L20 {i}"/>' for i in range(5))
        note = '<text x="4.41" y="2" font-size="4" data-head-radius=".59">&#xE0A4;</text>'
        ambitus = ('<g class="Ambitus">'
                   '<text x="1" y="-1" font-size="4" data-head-radius=".59">&#xE0A4;</text>'
                   '<path class="LedgerLine" stroke-width="0.16" d="M.5 -1 L2.5 -1"/>'
                   '</g>')
        symbol = ('<g class="Symbol">'
                  '<text x="7" y="2" font-size="4" data-head-radius=".59">&#xE0A4;</text></g>')
        articulation = symbol.replace('class="Symbol"', 'class="Articulation"')
        ornament = symbol.replace('class="Symbol"', 'class="Ornament"')
        staff_text = symbol.replace('class="Symbol"', 'class="StaffText"')
        svg = ('<svg xmlns="http://www.w3.org/2000/svg">' + rules + note + ambitus
               + symbol + articulation + ornament + staff_text + '</svg>')
        rows, _ = geometry.extract(io.StringIO(svg), False)
        self.assertEqual([geometry.head_key(h) for row in rows for h in row], [(4, False)])

    def test_tagged_rules_ignore_unrelated_default_strokes(self):
        rules = "".join(f'<path class="StaffRule" stroke-width="0.08" d="M0 {i} L20 {i}"/>' for i in range(5))
        svg = ('<svg xmlns="http://www.w3.org/2000/svg">' + rules
               + '<path stroke-width="0.11" d="M1 8 L8 8"/>'
               + '<text x="4.41" y="2" font-size="4">&#xE0A4;</text></svg>')
        rows, _ = geometry.extract(io.StringIO(svg), False)
        self.assertEqual([geometry.head_key(row[0]) for row in rows], [(4, False)])

    def test_vertical_positions_use_staff_spaces(self):
        tops = []
        geometry.collect([page([(4, 1)], (3, 14.5)), page([(2, 1)], (1,))], True, tops=tops)
        self.assertEqual(len(tops), 3)
        for actual, expected in zip(tops, (3, 14.5, 1)):
            self.assertAlmostEqual(actual, expected)

    def test_frame_only_pages_keep_turns(self):
        cover = io.StringIO('<svg xmlns="http://www.w3.org/2000/svg"><text>Cover</text></svg>')
        back = io.StringIO('<svg xmlns="http://www.w3.org/2000/svg"><text>Back</text></svg>')
        rows, _, turns = geometry.collect([cover, page([(2, 1)]), back], True)
        self.assertEqual(turns, [0, 1])
        self.assertEqual(len(rows), 1)

    def test_rest_page_keeps_staff_rows(self):
        rows, _, turns = geometry.collect([page(), page([(2, 1)])], True)
        self.assertEqual(turns, [1])
        self.assertEqual(list(map(len, rows)), [0, 1])
        with self.assertRaises(ValueError):
            geometry.collect([page(), page()], True)

    def test_reflow_preserves_staff_order_and_cue_size(self):
        a, b, c = geometry.Head(1, 1, 1), geometry.Head(2, 2, 1), geometry.Head(1, 3, .7)
        split = geometry.staff_sequences([[a], [], [b], [c]], [2], 2)
        self.assertEqual(split, geometry.staff_sequences([[b, a], [c]], [], 2))
        self.assertEqual(split, [[(2, False), (4, False)], [(6, True)]])
        self.assertNotEqual(split, geometry.staff_sequences([[b], [c], [a], []], [], 2))
        with self.assertRaises(ValueError):
            geometry.staff_sequences([[a], [], [b], [c]], [1], 2)

    def test_interrupted_staff_rules_are_joined(self):
        rules = "".join(f'<path class="StaffRule" d="M0 {i} L4 {i} M6 {i} L20 {i}"/>'
                        for i in range(5))
        note = '<text x="4.41" y="1" font-size="4">&#xE0A4;</text>'
        svg = f'<svg xmlns="http://www.w3.org/2000/svg">{rules}{note}</svg>'
        rows, widths = geometry.extract(io.StringIO(svg), False)
        self.assertEqual(widths, [20])
        self.assertEqual(len(rows[0]), 1)

    def test_visible_rows_cluster_nearby_chord_centres(self):
        a, b = geometry.Head(4.98, 4, 1), geometry.Head(5.04, 0, 1)
        c, d = geometry.Head(5, 0, 1), geometry.Head(5, 4, 1)
        with redirect_stdout(io.StringIO()):
            self.assertEqual(geometry.trace_visible_rows([[a, b]], [[c, d]]), (True, 2))
            self.assertEqual(geometry.trace_visible_rows([[a, b]], [[c], [d]]), None)
            independent = geometry.Head(5.3, 0, 1)
            self.assertEqual(geometry.trace_visible_rows([[a, independent]], [[c, d]]), (False, 2))

    def test_horizontal_sample_requires_matching_heads(self):
        rules = "".join(f'<path stroke-width="0.11" d="M0 {i} L20 {i}"/>' for i in range(5))
        note = '<text x="4.41" y="1" font-size="4">&#xE0A4;</text>'
        svg = f'<svg xmlns="http://www.w3.org/2000/svg">{rules}{note}</svg>'
        with redirect_stdout(io.StringIO()):
            matched = geometry.measure(io.StringIO(svg), page([(1, 1)]))
            partial = geometry.measure(io.StringIO(svg), page([(1, 1), (2, 1)]))
        self.assertAlmostEqual(matched.horizontal_errors[0], .125)
        self.assertEqual(partial.horizontal_errors, ())

    def test_sequence_trace_survives_different_breaks(self):
        rules = "".join(f'<path stroke-width="0.11" d="M0 {i} L20 {i}"/>' for i in range(5))
        notes = ''.join(f'<text x="{x}" y="{x}" font-size="4">&#xE0A4;</text>' for x in (1, 2))
        svg = f'<svg xmlns="http://www.w3.org/2000/svg">{rules}{notes}</svg>'
        traces = []
        with redirect_stdout(io.StringIO()):
            with self.assertRaisesRegex(ValueError, "Staff count differs"):
                geometry.measure(io.StringIO(svg), page([(1, 1), (12, 1)], (0, 10)),
                                 trace_staves=1, traces=traces)
            geometry.measure(io.StringIO(svg), page([(1, 1)]), trace_staves=1, traces=traces)
            geometry.measure(io.StringIO(svg), page([(1, 1)]), trace_staves=0, traces=traces)
        self.assertEqual(traces, [(True, 2), (False, 2)])

    def test_frets_stay_on_their_strings(self):
        def output(fret):
            return io.StringIO(f"""<svg xmlns="http://www.w3.org/2000/svg">
              <path stroke-width="0.11" d="M0 1 L20 1"/>
              <path stroke-width="0.11" d="M0 2.5 L20 2.5"/>
              <text x="6" y="3.03" text-anchor="middle" style="paint-order:stroke">{fret}</text>
            </svg>""")

        def reference(level):
            return io.StringIO(f"""<svg><g class="StaffSymbol">
              <g transform="translate(0,5)"><line x1="0" x2="20"/></g>
              <g transform="translate(0,6.5)"><line x1="0" x2="20"/></g></g>
              <g class="TabNoteHead"><g transform="translate(4,{level})"><rect/></g>
              <text><tspan>12</tspan></text></g></svg>""")

        self.assertEqual(tablature.compare(output(12), reference(6.5), 2), 1)
        for fret, level in [(11, 6.5), (12, 5), (12, 5.75)]:
            with self.assertRaises(ValueError):
                tablature.compare(output(fret), reference(level), 2)

    def test_truncated_stream_fails(self):
        with self.assertRaises(EOFError):
            geometry.read_count(io.BytesIO(b"12"))


class SlurTest(unittest.TestCase):
    def test_tie_selection(self):
        svg = b"""<svg><path class="TIE" stroke-width=".05"
            d="M0 0 C1 -1.16 3 -1.16 4 0 C3 -.84 1 -.84 0 0Z"/>
            <path class="LET_RING"/><path class="SLUR"/></svg>"""
        shape, = slurs.shapes(io.BytesIO(svg), ties=True)
        self.assertAlmostEqual(shape.middle, .29)
        self.assertFalse(shape.reversal)

    def test_dotted_centerline(self):
        svg = b"""<svg><path class="SLUR" fill="none" stroke-width=".1" stroke-dasharray="0 .2"
            d="M0 0 C1 -1 3 -1 4 0"/></svg>"""
        shape, = slurs.shapes(io.BytesIO(svg))
        self.assertAlmostEqual(shape.angle, 45)
        self.assertAlmostEqual(shape.lift, .75)
        self.assertEqual(shape.tip, shape.middle)
        self.assertFalse(shape.reversal)

    def test_scaled_outline(self):
        svg = b"""<svg>
          <polyline class="StaffLines" points="0,0 100,0"/>
          <polyline class="StaffLines" points="0,2 100,2"/>
          <path class="SlurSegment" stroke-width=".1" d="M0,0 C2,-2.2 6,-2.2 8,0 C6,-1.8 2,-1.8 0,0"/>
        </svg>"""
        shape, = slurs.shapes(io.BytesIO(svg))
        self.assertEqual(shape.span, 4)
        self.assertAlmostEqual(shape.lift, .75)
        self.assertAlmostEqual(shape.angle, 45)
        self.assertAlmostEqual(shape.middle, .2)
        self.assertFalse(shape.reversal)

    def test_vertical_chord_and_tagged_join(self):
        svg = b"""<svg><g class="Slur"><g>
          <path stroke-width=".05" d="M0 0C1.1 1 1.1 3 0 4L0 4C.9 3 .9 1 0 0z"/>
        </g></g></svg>"""
        shape, = slurs.shapes(io.BytesIO(svg))
        self.assertAlmostEqual(shape.angle, 45)
        self.assertAlmostEqual(shape.middle, .2)
        self.assertFalse(shape.reversal)

    def test_staff_relative_curve_pair(self):
        output_rules = "".join(f'<path class="StaffRule" d="M0 {y} L100 {y}"/>' for y in range(5))
        reference_rules = "".join(f'<polyline class="StaffLines" points="0,{2*y} 200,{2*y}"/>' for y in range(5))
        output = io.StringIO(f'<svg>{output_rules}<path class="SLUR" d="M10 0 C15 -1.2 25 -1.2 30 0 C25 -.8 15 -.8 10 0Z"/></svg>')
        reference = io.StringIO(f'<svg>{reference_rules}<path class="SlurSegment" d="M20 0 C30 -2.8 50 -2.8 60 0 C50 -2 30 -2 20 0"/></svg>')
        notes, curves = slurs.positioned(output, False)
        other_notes, other = slurs.positioned(reference, True)
        self.assertEqual(notes, other_notes)
        pairs, missing, extra = slurs.match_curves(curves, other)
        self.assertEqual((len(pairs), missing, extra), (1, 0, 0))
        self.assertAlmostEqual(pairs[0][0].arch, -.75)
        self.assertAlmostEqual(pairs[0][1].arch, -.9)
        self.assertAlmostEqual(pairs[0][0].span, pairs[0][1].span)

    def test_broader_curve_directions(self):
        a = slurs.Positioned(0, .2, .3, 1, 1, 10, -1, .25)
        b = slurs.Positioned(0, .65, .8, 2, 2, 15, -1, .25)
        same = slurs.Positioned(1, .21, .31, 4, 4, 10, -1, .25)
        opposite = slurs.Positioned(0, .66, .81, 2, 2, 15, 1, .25)
        self.assertEqual(slurs.direction_pairs([a, b], [same, opposite], []), (1, 1, 0, 0))
        self.assertEqual(slurs.direction_pairs([a], [opposite], []), (0, 0, 1, 1))

    def test_bad_outline_and_empty_path(self):
        svg = b"""<svg>
          <path class="SLUR" d="M0 0C1 -2 3 1 4 0C3 .8 1 -1.8 0 0Z"/>
          <path class="SLUR" d="M1 1"/>
        </svg>"""
        bad, empty = slurs.shapes(io.BytesIO(svg))
        self.assertTrue(bad.reversal)
        self.assertIsNone(empty)



class StemGeometryTest(unittest.TestCase):
    @staticmethod
    def rhythm_page(reference=False, clipped=False):
        space = geometry.MUSESCORE_SPACE if reference else 1
        tag, attr = ("StaffLines", "points") if reference else ("StaffRule", "d")
        items = []
        for line in range(5):
            y = line * space
            body = f"0 {y} {100 * space} {y}" if reference else f"M0 {y}L{100 * space} {y}"
            items.append(f'<path class="{tag}" {attr}="{body}"/>')
        x, y, tip = 20 * space, 2 * space, 0
        if reference:
            items.append(f'<path class="Note" transform="matrix(1,0,0,1,{x},{y})" d="M-40,-30 L40,30"/>')
        else:
            items.append(f'<text x="{x - .6}" y="{y}" font-size="4" data-head-radius="0.6">\ue0a4</text>')
        shaft_x = x + .5 * space
        stem = f'<polyline class="Stem" points="{shaft_x},{y} {shaft_x},{tip}"/>' if reference else f'<path class="Stem" d="M{shaft_x} {y}L{shaft_x} {tip}"/>'
        items.append(stem)
        if clipped:
            items.append(f'<g clip-path="url(#clip)">{stem}</g>')
        left, right, top, bottom = shaft_x - .08 * space, shaft_x + 4 * space, -.25 * space, .25 * space
        items.append(f'<path class="Beam" d="M{left} {top}L{right} {top}L{right} {bottom}L{left} {bottom}Z"/>')
        return io.StringIO('<svg xmlns="http://www.w3.org/2000/svg">' + ''.join(items) + '</svg>')

    def test_beam_pair_and_clipped_shape(self):
        output = stem_geometry.read_page(self.rhythm_page(clipped=True), False)
        reference = stem_geometry.read_page(self.rhythm_page(reference=True), True)
        self.assertEqual(output.counts['clipped_stem'], 1)
        self.assertEqual(len(output.rows[0]), 1)
        report = stem_geometry.Report()
        stem_geometry.compare_pages(output, reference, report)
        self.assertEqual(report.counts['paired_direction'], 1)
        self.assertAlmostEqual(report.errors['Attached beam center'][0], 0)
        self.assertAlmostEqual(report.errors['Attached beam tip'][0], 0)

    def test_different_page_counts_exclude_the_score(self):
        report, _ = stem_geometry.compare_score([self.rhythm_page(), self.rhythm_page()],
                                                [self.rhythm_page(reference=True)])
        self.assertEqual(report.counts['page_count_mismatch_score'], 1)
        self.assertEqual(report.counts['paired_pitch'], 0)
        self.assertEqual(report.counts['unpaired_page'], 3)
        self.assertEqual(report.counts['unpaired_output_stem'], 2)
        self.assertEqual(report.counts['unpaired_reference_stem'], 1)
    def test_excluded_pairs_are_counted(self):
        def shaft(x, pitch, sign=-1):
            return stem_geometry.Shaft(x, pitch, 100, sign, pitch, pitch + 3 * sign, None)
        report = stem_geometry.Report()
        stem_geometry.compare_row([shaft(.1, 2), shaft(.11, 3)], [shaft(.1, 2), shaft(.11, 3)], report)
        stem_geometry.compare_row([shaft(.2, 2)], [shaft(.2, 3)], report)
        stem_geometry.compare_row([shaft(.3, 2)], [shaft(.3, 2, 1)], report)
        stem_geometry.compare_row([shaft(.4, 2)], [], report)
        stem_geometry.compare_row([shaft(.5, 2)], [shaft(.6, 2)], report)
        self.assertEqual(report.counts['ambiguous_pair'], 2)
        self.assertEqual(report.counts['pitch_mismatch'], 1)
        self.assertEqual(report.counts['direction_mismatch'], 1)
        self.assertEqual(report.counts['row_count_mismatch'], 1)
        self.assertEqual(report.counts['row_order_mismatch'], 1)
        self.assertEqual(report.counts['unpaired_output_stem'], 2)
        self.assertEqual(report.counts['unpaired_reference_stem'], 1)

if __name__ == "__main__":
    unittest.main()
