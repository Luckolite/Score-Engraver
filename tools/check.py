"""Compile in isolation and run the engine, example and geometry checks."""
import argparse
import os
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory


ROOT = Path(__file__).resolve().parents[1]


def jdk_tool(name):
    home = os.environ.get("JAVA_HOME")
    if not home:
        return name
    return Path(home) / "bin" / (name + ".exe" if os.name == "nt" else name)


def run(*command):
    subprocess.run(command, cwd=ROOT, check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--font", type=Path, help="also run PDF checks with a SMuFL font")
    args = parser.parse_args()
    with TemporaryDirectory(prefix="score-engraver-") as temp:
        classes = Path(temp)
        sources = sorted(p.relative_to(ROOT) for folder in ("src", "test")
                         for p in (ROOT / folder).rglob("*.java"))
        run(jdk_tool("javac"), "--release", "17", "-encoding", "UTF-8",
            "-Xlint:all", "-Werror", "-d", classes, *sources)
        java = (jdk_tool("java"), "-cp", classes)
        run(*java, "org.scoreengraver.Regression")
        examples = sorted(p.relative_to(ROOT) for p in (ROOT / "examples").iterdir()
                          if p.suffix.lower() in {".musicxml", ".xml", ".mxl", ".mscx", ".mscz"})
        paths = classes / "examples.txt"
        paths.write_text("".join(f"{p}\n" for p in examples), encoding="utf-8")
        run(*java, "org.scoreengraver.Corpus", paths)
        if args.font:
            run(*java, "org.scoreengraver.PrintRegression", args.font.resolve())
        run(sys.executable, "-B", "tools/test_geometry.py")


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as error:
        sys.exit(error.returncode)
    except OSError as error:
        sys.exit(str(error))
