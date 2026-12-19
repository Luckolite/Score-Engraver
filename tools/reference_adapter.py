"""Render a trusted reference_converter file with searchable SVG classes using local reference_renderer."""
import argparse
from pathlib import Path
import re
import subprocess


def annotate(source, full_tab=False):
    settings = []
    for grob in ("NoteHead", "TabNoteHead", "Rest", "MultiMeasureRest", "Beam", "Stem", "Slur", "Tie", "StaffSymbol",
                 "Clef", "TimeSignature", "KeySignature", "DynamicText", "Hairpin"):
        settings.append(rf"""    \override {grob}.output-attributes = #'((class . "{grob}"))""")
    marker = r"\layout {}"
    if source.count(marker) != 1:
        raise ValueError("Expected a single score layout from reference_converter")
    block = "\\layout {\n  \\context {\n    \\Score\n" + "\n".join(settings) + "\n  }\n}"
    # Record voice ownership at the source. Staff-centre proximity is ambiguous
    # for high ledger notes on closely spaced adjacent staves.
    result = []
    staff = 0
    for line in source.replace(marker, block).splitlines():
        result.append(line)
        if full_tab and re.match(r"\s*\\context TabVoice\b.*\{\s*$", line):
            result.append(r"          \tabFullNotation")
        # reference_converter wraps a solo staff in "new Staff" but uses only
        # numbered Staff contexts inside a PianoStaff.
        if re.match(r"\s*\\context Staff\b", line):
            staff += 1
        if staff and re.match(r"\s*\\context Voice\b.*\{\s*$", line):
            result.append(rf"""          \override NoteHead.output-attributes = #'((class . "NoteHead") (data-staff . "{staff}"))""")
    return "\n".join(result) + "\n"


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path, help="Local output stem for annotated LY and SVG")
    parser.add_argument("--reference_renderer", default="reference_renderer")
    parser.add_argument("--full-tab", action="store_true",
                        help="Show tablature rhythm and tied fret numbers for comparison")
    args = parser.parse_args()
    dest = args.output.with_suffix(".ly")
    if args.source.resolve() == dest.resolve():
        parser.error("Use a distinct output stem")
    dest.write_text(annotate(args.source.read_text(encoding="utf-8"), args.full_tab), encoding="utf-8")
    subprocess.run([args.reference_renderer, "--svg", "-dno-point-and-click", "-o", str(dest.with_suffix("")),
                    str(dest)], check=True)
