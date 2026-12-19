"""Synthetic checks for MuseScore page scale and staff attribution."""
import io
import unittest

import geometry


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

    def test_ledger_chain_resolves_nearer_wrong_grid(self):
        rules = "".join(f'<path stroke-width="0.11" d="M0 {top + i} L20 {top + i}"/>'
                        for top in (0, 11.1) for i in range(5))
        ledger = "".join(f'<path stroke-width="0.16" d="M4 {11.1 - i} L6 {11.1 - i}"/>'
                         for i in range(1, 5))
        note = '<text x="4.41" y="7.1" font-size="4">&#xE0A4;</text>'
        rows, _ = geometry.extract(io.StringIO('<svg xmlns="http://www.w3.org/2000/svg">' + rules + ledger + note + "</svg>"), False)
        self.assertFalse(rows[0])
        self.assertAlmostEqual(rows[1][0].y, -4)

    def test_vertical_positions_use_staff_spaces(self):
        tops = []
        geometry.collect([page([(4, 1)], (3, 14.5)), page([(2, 1)], (1,))], True, tops=tops)
        self.assertEqual(len(tops), 3)
        for actual, expected in zip(tops, (3, 14.5, 1)):
            self.assertAlmostEqual(actual, expected)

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

    def test_truncated_stream_fails(self):
        with self.assertRaises(EOFError):
            geometry.read_count(io.BytesIO(b"12"))


if __name__ == "__main__":
    unittest.main()
