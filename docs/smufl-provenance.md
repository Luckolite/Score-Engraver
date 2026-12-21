# Reproducing the standalone glyph fallback

The generated `SmuflGlyphData.java` keeps factual glyph names/code points and
measured extents apart from the Apache-licensed lookup implementation. The
SMuFL name registry is pinned to the official v1.4 release commit and identified
in `NOTICE`. The generator reads outline bounds directly from the supplied
Bravura music font. It does not consume renderer source or font metadata JSON.

Run the generator with Python 3.9+ and FontTools. Fetch the two inputs from the
linked upstream sources or provide the already supplied Bravura 1.482 font.

```sh
python -m pip install fonttools==4.54.1
curl -L https://raw.githubusercontent.com/w3c-cg/smufl/753f551ca6f96bf24ba38aa2d8a317e706238c51/metadata/glyphnames.json -o glyphnames.json
curl -L https://raw.githubusercontent.com/steinbergmedia/bravura/37b194378b710cc40e406ab6c4b07608bb9548ae/redist/otf/Bravura.otf -o Bravura.otf
python tools/generate_smufl_glyphs.py glyphnames.json Bravura.otf src/org/scoreengraver/SmuflGlyphData.java
```

The checked-in table uses the following input SHA-256 hashes.

- SMuFL v1.4 glyphnames.json `1d05352599a20983d1c901635dc75d76f063c0987a7bee65f145325fc3e0d29f`
- Bravura 1.482 OpenType `cdf0f893ee1fdb64b7f6713d71ee0dcfc349c0ac01429a8e451b01a9e79f5f3b`

Names absent from the supplied font or without visible outline ink are omitted.
Coordinates are rounded outward to one thousandth of a staff space. The
runtime consults specialized notation mappings first and only loads the
standalone fallback table on demand.
