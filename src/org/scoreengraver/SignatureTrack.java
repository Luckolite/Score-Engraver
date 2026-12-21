package org.scoreengraver;

import java.util.List;
import java.util.TreeMap;
import static org.scoreengraver.Score.*;

/** Merge independently encoded staff attributes in time order, including after voice rewinds. */
final class SignatureTrack {
    private static final class Change {
        Clef clef;
        KeySignature key;
        Meter meter;
        boolean showClef = true, showKey = true, showMeter = true;
        boolean afterBarline;
        List<AdditionalClef> additional = List.of();
        Ambitus ambitus;

        List<AdditionalClef> cues() {
            if (additional.isEmpty()) additional = new java.util.ArrayList<>();
            return additional;
        }


        Signature apply(Signature old) {
            return new Signature(clef == null ? old.clef() : clef,
                    key == null ? old.key() : key, meter == null ? old.meter() : meter);
        }
    }

    private final TreeMap<Time, Change> pending = new TreeMap<>();
    private Signature current;

    SignatureTrack() { this(true); }

    SignatureTrack(boolean implicitMeterVisible) {
        Meter meter = implicitMeterVisible ? new Meter(4, 4)
                : new Meter(4, 4, MeterSymbol.NUMERIC, List.of(), List.of(), MeterSeparator.NONE, null, true, null);
        current = new Signature(Clef.of("G", 2, 0), 0, meter);
    }

    TabStyle tabStyle = TabStyle.STANDARD;
    double pitchedSpacing = 1;
    boolean firstTabOnly;
    double clefScale = Clef.DEFAULT_CHANGE_SCALE;
    Courtesy defaults = Courtesy.ALL;
    private Courtesy carried = Courtesy.ALL;
    private List<AdditionalClef> closingClefs = List.of();
    private Ambitus closingAmbitus;

    void ambitus(Time time, Ambitus range) { change(time).ambitus = range; }

    void additional(Time time, AdditionalClef clef) { change(time).cues().add(clef); }

    // StaffType controls every occurrence, including implicit opening signs.
    private boolean printClef = true, printKey = true, printMeter = true;

    void staffSigns(boolean clef, boolean key, boolean meter) {
        printClef = clef;
        printKey = key;
        printMeter = meter;

    }

    private Change change(Time time) {
        if (time.compareTo(Time.ZERO) < 0) throw new IllegalArgumentException("Signature before measure");
        return pending.computeIfAbsent(time, key -> new Change());
    }

    void clef(Time time, Clef value) {
        value = value.scaledChange(clefScale);
        change(time).clef = firstTabOnly && value.tablature() ? value.firstOnly() : value;
    }
    void key(Time time, KeySignature value) {
        change(time).key = value;
    }
    void meterStyle(MeterStyle style) {
        if (style != MeterStyle.DEFAULT) meter(Time.ZERO, current.meter(), style);
    }
    void meter(Time time, Meter value) {
        meter(time, value, openingMeter().style());
    }
    private void meter(Time time, Meter value, MeterStyle style) {
        change(time).meter = style == value.style() ? value
                : new Meter(value.beats(), value.unit(), value.symbol(), value.groups(), value.parts(),
                        value.separator(), value.label(), value.hidden(), value.alternate(), style);
    }

    void afterBarline(Time time, boolean after) { change(time).afterBarline = after; }
    void showClef(Time time, boolean show) { change(time).showClef = show; }
    void showKey(Time time, boolean show) { change(time).showKey = show; }
    void showMeter(Time time, boolean show) { change(time).showMeter = show; }

    boolean tablatureAt(Time time) {
        for (var change : pending.headMap(time, true).descendingMap().values())
            if (change.clef != null) return change.clef.tablature();
        return current.clef().tablature();
    }

    TabStyle.Visibility tabVisibilityAt(Time time) {
        return tablatureAt(time) ? tabStyle.visibility() : TabStyle.Visibility.ALL;
    }

    int fifthsAt(Time time) {
        for (var change : pending.headMap(time, true).descendingMap().values())
            if (change.key != null) return change.key.fifths();
        return current.key().fifths();
    }

    Meter openingMeter() {
        Change first = pending.get(Time.ZERO);
        return first == null || first.meter == null ? current.meter() : first.meter;
    }

    private Signature printed(Signature signature) {
        Clef clef = printClef ? signature.clef() : signature.clef().hide();
        KeySignature key = signature.key();
        Meter meter = signature.meter();
        if (!printKey && !key.hidden())
            key = new KeySignature(key.fifths(), key.naturals(), key.cancelled(), key.steps(), true, key.octaves(), key.spacing());
        if (!printMeter && !meter.hidden())
            meter = new Meter(meter.beats(), meter.unit(), meter.symbol(), meter.groups(), meter.parts(),
                    meter.separator(), meter.label(), true, meter.alternate(), meter.style());
        return clef == signature.clef() && key == signature.key() && meter == signature.meter() ? signature
                : new Signature(clef, key, meter);
    }

    Bar finish(Score.Break before, int lines, List<Event> events, List<Direction> directions,
               List<Tuplet> tuplets, double stretch) {
        return finish(before, lines, events, directions, tuplets, stretch, java.util.Collections.emptyNavigableMap());
    }

    Bar finish(Score.Break before, int lines, List<Event> events, List<Direction> directions,
               List<Tuplet> tuplets, double stretch, java.util.NavigableMap<Time, StaffLineProfile> profiles) {
        TreeMap<Time, Signature> result = new TreeMap<>();
        result.put(Time.ZERO, printed(current));
        Time end = Time.ZERO;
        for (Event event : events) {
            Time stop = event.onset().plus(event.duration());
            if (stop.compareTo(end) > 0) end = stop;
        }
        if (!closingClefs.isEmpty()) {
            change(Time.ZERO).cues().addAll(0, closingClefs);
            closingClefs = List.of();
        }
        if (closingAmbitus != null) {
            Change first = change(Time.ZERO);
            if (first.ambitus == null) first.ambitus = closingAmbitus;
            closingAmbitus = null;
        }
        Courtesy opening = carried;
        carried = Courtesy.ALL;
        for (var entry : pending.entrySet()) {
            boolean first = entry.getKey().equals(Time.ZERO);
            boolean closing = !first && entry.getKey().compareTo(end) >= 0;
            Change change = entry.getValue();
            if (first || closing) {
                Courtesy prior = first ? opening : carried;
                Courtesy flags = new Courtesy(change.clef == null ? prior.clef() : change.showClef,
                        change.key == null ? prior.key() : change.showKey,
                        change.meter == null ? prior.meter() : change.showMeter,
                        change.clef == null ? prior.clefAfterBarline() : change.afterBarline);
                if (first) opening = flags;
                else carried = flags;
            }
            Signature next = change.apply(current);
            Signature visible = printed(next);
            // A clef at the closing barline belongs to the next measure.
            if (!change.additional.isEmpty() || change.ambitus != null) {
                if (closing) {
                    closingClefs = change.additional;
                    closingAmbitus = change.ambitus;
                } else result.put(entry.getKey(), new Signature(visible.clef(), visible.key(), visible.meter(),
                        change.additional, change.ambitus));
            } else if (!visible.equals(printed(current)) && !closing) result.put(entry.getKey(), visible);
            current = next;
        }
        pending.clear();
        boolean tab = result.firstEntry().getValue().clef().tablature();
        int count = lines == 0 ? (tab ? 6 : 5) : lines;
        return new Bar(result, before, tab ? count : 0, events, directions, tuplets, count, stretch,
                new Courtesy(defaults.clef() && opening.clef(), defaults.key() && opening.key(),
                        defaults.meter() && opening.meter(), opening.clefAfterBarline()), null, tab ? tabStyle : TabStyle.STANDARD, tab ? 1 : pitchedSpacing, profiles);
    }
}
