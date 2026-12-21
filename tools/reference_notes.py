"""Classify flattened reference note outlines from an independently rendered control."""
from functools import lru_cache
import re
from xml.etree import ElementTree as ET

from geometry import numbers, reference_head


@lru_cache(maxsize=4096)
def signature(path):
    commands = tuple(re.findall(r"[MLCQZ]", path))
    if not commands or re.search(r"[mlcqzAaHhVvSsTt]", path):
        return None
    points = numbers(path)
    if not points or len(points) % 2:
        return None
    x, y = points[::2], points[1::2]
    left, top = min(x), min(y)
    width, height = max(x) - left, max(y) - top
    if not width or not height:
        return None
    return (commands, width / height, tuple((v - left) / width for v in x),
            tuple((v - top) / height for v in y))


def similar(a, b):
    if a is None or b is None or a[0] != b[0] or len(a[2]) != len(b[2]):
        return False
    return (abs(a[1] / b[1] - 1) < .02
            and all(abs(x - y) < .008 for one, two in zip(a[2:], b[2:]) for x, y in zip(one, two)))


def notes(root):
    return [item for item in root.iter() if item.get("class") == "Note"
            and item.get("fill", "").lower() != "#ffffff" and item.get("d")]


def string_rows(path):
    """Assign each flattened fret outline to the closest visible staff rule."""
    root = ET.parse(path).getroot()
    levels = sorted({numbers(item.attrib["points"])[1] for item in root.iter()
                     if item.get("class") == "StaffLines"})
    if not levels:
        raise ValueError("No reference staff rules")
    rows = [[] for _ in levels]
    for item in notes(root):
        head = reference_head(item)
        row = min(range(len(levels)), key=lambda i: abs(levels[i] - head.y))
        rows[row].append((head.x, item))
    return [[item for _, item in sorted(row, key=lambda pair: pair[0])] for row in rows]


def templates(path, labels, *, tablature=False):
    if tablature:
        ordered = [item for row in string_rows(path) for item in row]
    else:
        ordered = sorted(notes(ET.parse(path).getroot()), key=lambda item: reference_head(item).x)
    if len(ordered) != len(labels):
        raise ValueError(f"Expected {len(labels)} control notes, found {len(ordered)}")
    result = [(label, signature(item.attrib["d"])) for label, item in zip(labels, ordered)]
    if any(shape is None for _, shape in result):
        raise ValueError("Unsupported reference control outline")
    return result


def classify(item, controls):
    shape = signature(item.attrib["d"])
    matches = {label for label, expected in controls if similar(shape, expected)}
    if len(matches) != 1:
        return None
    return next(iter(matches))
