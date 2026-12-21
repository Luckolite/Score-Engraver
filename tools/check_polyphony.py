"""Generate deterministic dense-voice and overlapping-beam scores for the ink audit."""
import argparse
from pathlib import Path
import random
import subprocess
from tempfile import TemporaryDirectory
import xml.etree.ElementTree as ET

from check import ROOT, jdk_tool


PITCHES = [(step, octave) for octave in (3, 4, 5, 6) for step in 'CDEFGAB']
DURATIONS = {1: '16th', 2: 'eighth', 3: 'eighth', 4: 'quarter',
             6: 'quarter', 8: 'half', 12: 'half', 16: 'whole'}


def note(voice, pitch, duration, alteration=0, stem='', chord=False, *,
         kind=None, dotted=None, ratio=None, marks=(), grace=False, cue=False, staff=None, beams=()):
    written = '<grace slash="yes"/>' if grace else '<cue/>' if cue else ''
    if chord:
        written += '<chord/>'
    if pitch is None:
        written += '<rest/>'
    else:
        step, octave = PITCHES[pitch]
        written += f'<pitch><step>{step}</step>'
        if alteration:
            written += f'<alter>{alteration}</alter>'
        written += f'<octave>{octave}</octave></pitch>'
    if not grace:
        written += f'<duration>{duration}</duration>'
    written += f'<voice>{voice}</voice><type>{kind or DURATIONS[duration]}</type>'
    if dotted is None:
        dotted = duration in (3, 6, 12)
    if dotted:
        written += '<dot/>'
    if alteration:
        written += f'<accidental>{"sharp" if alteration > 0 else "flat"}</accidental>'
    if ratio:
        actual, normal = ratio
        written += (f'<time-modification><actual-notes>{actual}</actual-notes>'
                    f'<normal-notes>{normal}</normal-notes></time-modification>')
    if stem:
        written += f'<stem>{stem}</stem>'
    if staff is not None:
        written += f'<staff>{staff}</staff>'
    for level, label in enumerate(beams, 1):
        written += f'<beam number="{level}">{label}</beam>'
    if marks:
        written += '<notations>' + ''.join(marks) + '</notations>'
    return '<note>' + written + '</note>'


def backup(duration):
    return f'<backup><duration>{duration}</duration></backup>'


def forward(voice, duration):
    return f'<forward><duration>{duration}</duration><voice>{voice}</voice></forward>'


def write_score(directory, name, voices, divisions=4):
    path = directory / (name + '.musicxml')
    attributes = (f'<attributes><divisions>{divisions}</divisions><time><beats>4</beats><beat-type>4</beat-type></time>'
                  '<clef><sign>G</sign><line>2</line></clef></attributes>')
    part = backup(4 * divisions).join(voices)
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


def subdivided_scores(directory):
    """Combine different subdivisions, small notes and independent beaming."""
    patterns = [
        [(60, 'quarter')], [(30, 'eighth')] * 2, [(20, 'eighth')] * 3,
        [(15, '16th')] * 4, [(12, '16th')] * 5,
        [(45, 'eighth'), (15, '16th')], [(15, '16th'), (45, 'eighth')],
    ]
    for index in range(200):
        rng = random.Random(762840 + index)
        voices = []
        for voice in range(1, rng.choice([2, 2, 3]) + 1):
            stem = rng.choice(['', 'up', 'down'])
            pitch = rng.randint(8, 19)
            written = []
            for _ in range(4):
                pattern = rng.choice(patterns)
                count = len(pattern)
                ratio = {3: (3, 2), 5: (5, 4)}.get(count)
                bracket = rng.choice(['yes', 'no'])
                slur = count > 1 and rng.random() < .25
                if index >= 100 and rng.random() < .30:
                    for _ in range(rng.choice([1, 2, 3])):
                        grace_pitch = max(3, min(23, pitch + rng.randint(-3, 3)))
                        written.append(note(voice, grace_pitch, 0, rng.choice([-1, 0, 0, 0, 1]),
                                            stem, kind='16th', grace=True, dotted=False))
                for attack, (duration, kind) in enumerate(pattern):
                    pitch = max(3, min(23, pitch + rng.randint(-3, 3)))
                    edge = attack == 0 or attack == count - 1
                    shown = pitch if (edge and slur) or rng.random() > .12 else None
                    marks = []
                    if ratio and attack == 0:
                        marks.append(f'<tuplet type="start" bracket="{bracket}" number="{voice}"/>')
                    if ratio and attack == count - 1:
                        marks.append(f'<tuplet type="stop" number="{voice}"/>')
                    if slur and edge:
                        endpoint = 'start' if attack == 0 else 'stop'
                        marks.append(f'<slur type="{endpoint}" number="{voice}"/>')
                    cue = rng.random() < .10
                    alteration = rng.choice([-1, 0, 0, 0, 0, 0, 1]) if shown is not None else 0
                    written.append(note(voice, shown, duration, alteration, stem if shown is not None else '',
                                        kind=kind, dotted=duration == 45, ratio=ratio, marks=marks, cue=cue))
                    if shown is not None and rng.random() < .13:
                        chord_pitch = min(24, shown + rng.choice([2, 3, 4, 5]))
                        written.append(note(voice, chord_pitch, duration, stem=stem, chord=True,
                                            kind=kind, dotted=duration == 45, ratio=ratio, cue=cue))
            voices.append(''.join(written))
        yield write_score(directory, f'subdivisions-{index + 1:03}', voices, divisions=60)



CROSS_PATTERNS = [
    [(30, 'eighth')] * 2, [(15, '16th')] * 4, [(20, 'eighth')] * 3,
    [(12, '16th')] * 5, [(30, 'eighth'), (15, '16th'), (15, '16th')],
    [(15, '16th'), (15, '16th'), (30, 'eighth')],
]


def cross_beams(pattern, index):
    first = 'begin' if index == 0 else 'end' if index == len(pattern) - 1 else 'continue'
    if pattern[index][1] != '16th':
        return [first]
    before = index > 0 and pattern[index - 1][1] == '16th'
    after = index + 1 < len(pattern) and pattern[index + 1][1] == '16th'
    if before and after:
        second = 'continue'
    elif before:
        second = 'end'
    elif after:
        second = 'begin'
    else:
        second = 'forward hook' if index == 0 else 'backward hook'
    return [first, second]


def subdivision_ratio(pattern):
    if all(duration == pattern[0][0] for duration, _ in pattern):
        return {3: (3, 2), 5: (5, 4)}.get(len(pattern))
    return None


def cross_voice(rng, voice, tuplets):
    written = []
    for _ in range(4):
        patterns = CROSS_PATTERNS if tuplets else [CROSS_PATTERNS[i] for i in (0, 1, 4, 5)]
        pattern = rng.choice(patterns)
        ratio = subdivision_ratio(pattern)
        staffs = [rng.choice([1, 2]) for _ in pattern]
        if len(set(staffs)) == 1:
            staffs[-1] = 3 - staffs[0]
        bracket = rng.choice(['yes', 'no'])
        slur = rng.random() < .25
        for index, ((duration, kind), staff) in enumerate(zip(pattern, staffs)):
            pitch = rng.randint(4, 11) if staff == 1 else rng.randint(5, 12)
            stem = 'down' if staff == 1 else 'up'
            edge = index == 0 or index == len(pattern) - 1
            marks = []
            if ratio and index == 0:
                marks.append(f'<tuplet type="start" number="{voice}" bracket="{bracket}"/>')
            if ratio and index == len(pattern) - 1:
                marks.append(f'<tuplet type="stop" number="{voice}"/>')
            if slur and edge:
                endpoint = 'start' if index == 0 else 'stop'
                marks.append(f'<slur type="{endpoint}" number="{voice}"/>')
            written.append(note(voice, pitch, duration, rng.choice([-1, 0, 0, 0, 0, 1]), stem,
                                staff=staff, kind=kind, ratio=ratio, marks=marks,
                                beams=cross_beams(pattern, index)))
            if rng.random() < .15:
                chord_pitch = min(20, pitch + rng.choice([2, 3, 4]))
                written.append(note(voice, chord_pitch, duration, stem=stem, chord=True,
                                    staff=staff, kind=kind, ratio=ratio))
    return ''.join(written)


def local_voice(rng, voice, staff):
    patterns = CROSS_PATTERNS + [[(60, 'quarter')], [(45, 'eighth'), (15, '16th')]]
    written = []
    stem = rng.choice(['', 'up', 'down'])
    for _ in range(4):
        pattern = rng.choice(patterns)
        ratio = subdivision_ratio(pattern)
        bracket = rng.choice(['yes', 'no'])
        for index, (duration, kind) in enumerate(pattern):
            pitch = None
            if rng.random() > .15:
                pitch = rng.randint(6, 17) if staff == 1 else rng.randint(2, 11)
            marks = []
            if ratio and index == 0:
                marks.append(f'<tuplet type="start" number="{voice}" bracket="{bracket}"/>')
            if ratio and index == len(pattern) - 1:
                marks.append(f'<tuplet type="stop" number="{voice}"/>')
            cue = rng.random() < .06
            alteration = rng.choice([-1, 0, 0, 0, 0, 1]) if pitch is not None else 0
            written.append(note(voice, pitch, duration, alteration, stem if pitch is not None else '',
                                staff=staff, kind=kind, ratio=ratio, marks=marks, cue=cue, dotted=duration == 45))
    return ''.join(written)


def cross_staff_scores(directory):
    """Mix one or two independent cross-staff beams with local voices and small staves."""
    for index in range(180):
        rng = random.Random(589322 + index)
        voices = [cross_voice(rng, 1, index >= 60)]
        if index >= 120:
            voices.append(cross_voice(rng, 2, True))
            voices.append(local_voice(rng, 3, rng.choice([1, 2])))
        else:
            voices.append(local_voice(rng, 2, 1))
            voices.append(local_voice(rng, 3, 2))
        sizes = ''
        if index % 4 == 0:
            sizes = '<staff-details number="2"><staff-size>65</staff-size></staff-details>'
        elif index % 4 == 1:
            sizes = '<staff-details number="1"><staff-size>75</staff-size></staff-details>'
        attributes = ('<attributes><divisions>60</divisions><time><beats>4</beats><beat-type>4</beat-type></time>'
                      '<staves>2</staves><clef number="1"><sign>G</sign><line>2</line></clef>'
                      '<clef number="2"><sign>F</sign><line>4</line></clef>' + sizes + '</attributes>')
        path = directory / f'cross-staff-{index + 1:03}.musicxml'
        path.write_text(
            '<score-partwise version="4.0"><part-list><score-part id="P1"><part-name>Piano</part-name>'
            '</score-part></part-list><part id="P1"><measure number="1">' + attributes
            + backup(240).join(voices) + '</measure></part></score-partwise>', encoding='utf-8')
        yield path

def timed_staff_size_scores(directory):
    """Keep two voices on the same staff while changing its magnification within a beam."""
    pairs = [(("G", 4), ("E", 4)), (("B", 4), ("A", 4)),
             (("D", 5), ("C", 5)), (("E", 4), ("C", 4))]
    for index, (upper, lower) in enumerate(pairs):
        pitches = PITCHES.index(upper), PITCHES.index(lower)
        for size in (60, 80, 130):
            for change in (1, 3, 6):
                written = []
                for attack in range(8):
                    if attack == change:
                        written.append(f'<attributes><staff-details><staff-size>{size}</staff-size></staff-details></attributes>')
                    written.append(note(1, pitches[0], 1, stem='up', kind='eighth',
                                        beams=('begin' if attack % 2 == 0 else 'end',)))
                lower_voice = ''.join(note(2, pitches[1], 2, stem='down', kind='quarter') for _ in range(4))
                yield write_score(directory, f'timed-size-{index + 1}-{size}-{change}',
                                  [''.join(written), lower_voice], divisions=2)


def articulated_scores(directory, sources):
    """Add independent placed and automatic marks to existing rhythmic stress scores."""
    articulations = ('accent', 'strong-accent', 'tenuto', 'staccato', 'staccatissimo',
                     'spiccato', 'stress', 'unstress')
    ornaments = ('trill-mark', 'mordent', 'inverted-mordent', 'turn')
    for index, source in enumerate(sources):
        rng = random.Random(419725 + index)
        tree = ET.parse(source)
        for element in tree.iter('note'):
            if element.find('pitch') is None or element.find('chord') is not None:
                continue
            if rng.random() >= .65:
                continue
            category, names = ('ornaments', ornaments) if rng.random() < .18 else ('articulations', articulations)
            notations = element.find('notations')
            if notations is None:
                notations = ET.SubElement(element, 'notations')
            group = ET.SubElement(notations, category)
            for name in rng.sample(names, 2 if category == 'articulations' and rng.random() < .2 else 1):
                placement = rng.choice(('', '', 'above', 'below'))
                ET.SubElement(group, name, {'placement': placement} if placement else {})
        destination = directory / f'articulated-{index + 1:03}.musicxml'
        tree.write(destination, encoding='utf-8', xml_declaration=True)
        yield destination


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--font', type=Path, required=True, help='SMuFL font used for the outline audit')
    parser.add_argument('--classpath', default='build', help='compiled engine and test classes')
    args = parser.parse_args()
    with TemporaryDirectory(prefix='score-polyphony-') as name:
        directory = Path(name)
        beams = list(beamed_scores(directory))
        cross = list(cross_staff_scores(directory))
        scores = [*simultaneous_scores(directory), *beams, *subdivided_scores(directory), *cross,
                  *articulated_scores(directory, [*beams, *cross]), *timed_staff_size_scores(directory)]
        manifest = directory / 'scores.txt'
        manifest.write_text(''.join(f'{path}\n' for path in scores), encoding='utf-8')
        subprocess.run((jdk_tool('java'), '-cp', args.classpath, 'org.scoreengraver.InkAudit',
                        args.font.resolve(), manifest, '--slur-rhythm'), cwd=ROOT, check=True)
        subprocess.run((jdk_tool('java'), '-cp', args.classpath, 'org.scoreengraver.CurvePairAudit',
                        manifest), cwd=ROOT, check=True)
        # The local phrases in these deterministic cross-staff cases must clear
        # their final shafts, including those attached to the neighbouring row.
        local_slurs = directory / 'cross-local-slurs.txt'
        local_slurs.write_text(''.join(f'{cross[i - 1]}\n' for i in (16, 44, 46, 67)), encoding='utf-8')
        subprocess.run((jdk_tool('java'), '-cp', args.classpath, 'org.scoreengraver.SlurAudit',
                        local_slurs, '--pages'), cwd=ROOT, check=True)


if __name__ == '__main__':
    main()
