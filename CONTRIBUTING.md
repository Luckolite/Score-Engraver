# Contributing to Score Engraver

A tiny score that exposes a layout problem is useful even if you don't write Java.
[Browse the examples](examples) to find a starting point.

## Choose a starting point

| Task | Where to look |
| --- | --- |
| Report a misplaced mark | [Score gallery](docs/gallery/README.md) and [notation reference](docs/notation.md) |
| Explain a missing feature | [Request template](https://github.com/Luckolite/Score-Engraver/issues/new?template=feature.md) |
| Fix import or drawing | [Engine stages](docs/architecture.md#follow-a-score-through-the-engine) and [regression tests](docs/architecture.md#add-a-regression) |
| Improve a guide | Run its examples from the repository root and check relative links in the rendered Markdown. |

## Report a notation problem

1. Reduce the score to the smallest passage that still shows the problem. Keep a neighboring measure if it affects the spacing or page turn.
2. Identify the part, measure and beat. Describe what you expected and what the engine drew. A cropped screenshot helps with collisions.
3. Include the input format, Java version, font, output format and command options. Replace local paths with placeholders.

[Open an issue](https://github.com/Luckolite/Score-Engraver/issues/new?template=engraving.md) with an original example you can share.
Leave private scores, personal details and font files out of reports and pull requests.

## Change the engine

Start with the [architecture guide](docs/architecture.md). For a layout fix, add the smallest failing
case beside related tests and include a nearby case that already works. For example, a change to
courtesy clefs should also cover a system with no clef change.

Run the checks from the repository root with JDK 17+ and Python 3.10+.

```sh
python tools/check.py
```

Use `python3` if that's the name of your Python executable. Add `--font Bravura.otf` to exercise
PDF output. The suite compiles into a temporary directory. For persistent classes or Java-only checks, see [Build the test tools](docs/verification.md#build-the-test-tools).

In a pull request, describe the musical effect, list the checks you ran and include before-and-after
excerpts for visible changes. Keep examples original and exclude generated build files.
