"""Generate deterministic dense-voice and overlapping-beam scores for the ink audit."""
import argparse
from pathlib import Path
import random
import subprocess
from tempfile import TemporaryDirectory

from check import ROOT, jdk_tool


PITCHES = [(step, octave) for octave in (3, 4, 5) for step in 'CDEFGAB']
DURATIONS = {1: '16th', 2: 'eighth', 3: 'eighth', 4: 'quarter',
             6: 'quarter', 8: 'half', 12: 'half', 16: 'whole'}


def note(voice, pitch, duration, alteration=0, stem='', chord=False):
    written = '<chord/>' if chord else ''
    if pitch is None:
        written += '<rest/>'
    else:
        step, octave = PITCHES[pitch]
        written += f'<pitch><step>{step}</step>'
        if alteration:
            written += f'<alter>{alteration}</alter>'
        written += f'<octave>{octave}</octave></pitch>'
    written += (f'<duration>{duration}</duration><voice>{voice}</voice>'
                f'<type>{DURATIONS[duration]}</type>')
    if duration in (3, 6, 12):
        written += '<dot/>'
    if alteration:
        written += f'<accidental>{"sharp" if alteration > 0 else "flat"}</accidental>'
    if stem:
        written += f'<stem>{stem}</stem>'
    return '<note>' + written + '</note>'


def backup(duration):
    return f'<backup><duration>{duration}</duration></backup>'


def forward(voice, duration):
    return f'<forward><duration>{duration}</duration><voice>{voice}</voice></forward>'


def write_score(directory, name, voices):
    path = directory / (name + '.musicxml')
    attributes = ('<attributes><divisions>4</divisions><time><beats>4</beats><beat-type>4</beat-type></time>'
                  '<clef><sign>G</sign><line>2</line></clef></attributes>')
    part = backup(16).join(voices)
    path.write_text(
        '<score-partwise version="4.0"><part-list><score-part id="P1"><part-name>Polyphony study</part-name>'
        '</score-part></part-list><part id="P1"><measure number="1">' + attributes + part
        + '</measure></part></score-partwise>', encoding='utf-8')
    return path


def simultaneous_scores(directory):
    rng = random.Random(347571)
    for index in range(180):
        voices = []
        for voice in range(1, rng.choice([2, 3, 4]) + 1):
            base = rng.randint(6, 17)
            count = rng.choices([1, 2, 3], [5, 3, 1])[0]
            pitches = sorted(set([base] + [min(20, base + rng.randint(1, 5)) for _ in range(count - 1)]))
            if rng.random() < .12:
                pitches = [None]
            duration = rng.choice(list(DURATIONS))
            stem = rng.choice(['', 'up', 'down']) if pitches[0] is not None and duration != 16 else ''
            alterations = [rng.choice([-1, 0, 0, 0, 1]) if pitch is not None else 0 for pitch in pitches]
            written = ''.join(note(voice, pitch, duration, alteration, stem, i > 0)
                              for i, (pitch, alteration) in enumerate(zip(pitches, alterations)))
            if duration < 16:
                written += forward(voice, 16 - duration)
            voices.append(written)
        yield write_score(directory, f'vertical-{index + 1:03}', voices)


def beamed_scores(directory):
    rng = random.Random(26781)
    durations = (1, 1, 2, 2, 2, 3, 4, 4, 6, 8)
    for index in range(100):
        voices = []
        for voice in range(1, rng.choice([2, 2, 3]) + 1):
            time = 0
            pitch = rng.randint(6, 17)
            direction = rng.choice(['', 'up', 'down'])
            written = []
            while time < 16:
                duration = rng.choice([d for d in durations if d <= 16 - time])
                pitch = max(3, min(19, pitch + rng.choice([-3, -2, -1, 0, 1, 2, 3])))
                step = pitch if rng.random() > .20 else None
                written.append(note(voice, step, duration, stem=direction if step is not None else ''))
                time += duration
            voices.append(''.join(written))
        yield write_score(directory, f'beams-{index + 1:03}', voices)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--font', type=Path, required=True, help='SMuFL font used for the outline audit')
    parser.add_argument('--classpath', default='build', help='compiled engine and test classes')
    args = parser.parse_args()
    with TemporaryDirectory(prefix='score-polyphony-') as name:
        directory = Path(name)
        scores = [*simultaneous_scores(directory), *beamed_scores(directory)]
        manifest = directory / 'scores.txt'
        manifest.write_text(''.join(f'{path}\n' for path in scores), encoding='utf-8')
        subprocess.run((jdk_tool('java'), '-cp', args.classpath, 'org.scoreengraver.InkAudit',
                        args.font.resolve(), manifest), cwd=ROOT, check=True)


if __name__ == '__main__':
    main()
