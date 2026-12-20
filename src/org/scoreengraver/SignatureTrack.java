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
    private Signature current = new Signature(Clef.of("G", 2, 0), 0, new Meter(4, 4));

    TabStyle tabStyle = TabStyle.STANDARD;
    boolean firstTabOnly;
    double clefScale = Clef.DEFAULT_CHANGE_SCALE;
    Courtesy defaults = Courtesy.ALL;
    private Courtesy carried = Courtesy.ALL;
    private List<AdditionalClef> closingClefs = List.of();

    void additional(Time time, AdditionalClef clef) { change(time).cues().add(clef); }

    // StaffType controls every occurrence, including implicit opening signs.
    private boolean printClef = true, printKey = true, printMeter = true;

    void staffSigns(boolean clef, boolean key, boolean meter) {
        printClef = clef;
        printKey = key;
        printMeter = meter;
        if (!clef) clef(Time.ZERO, current.clef());
        if (!key) key(Time.ZERO, current.key());
        if (!meter) meter(Time.ZERO, current.meter());
    }

    private Change change(Time time) {
        if (time.compareTo(Time.ZERO) < 0) throw new IllegalArgumentException("Signature before measure");
        return pending.computeIfAbsent(time, key -> new Change());
    }

    void clef(Time time, Clef value) {
        if (!printClef) value = value.hide();
        value = value.scaledChange(clefScale);
        change(time).clef = firstTabOnly && value.tablature() ? value.firstOnly() : value;
    }
    void key(Time time, KeySignature value) {
        change(time).key = printKey || value.hidden() ? value : new KeySignature(value.fifths(), value.naturals(),
                value.cancelled(), value.steps(), true, value.octaves(), value.spacing());
    }
    void meterStyle(MeterStyle style) {
        if (style != MeterStyle.DEFAULT) meter(Time.ZERO, current.meter(), style);
    }
    void meter(Time time, Meter value) {
        meter(time, value, openingMeter().style());
    }
    private void meter(Time time, Meter value, MeterStyle style) {
        boolean hidden = !printMeter || value.hidden();
        change(time).meter = hidden == value.hidden() && style == value.style() ? value
                : new Meter(value.beats(), value.unit(), value.symbol(), value.groups(), value.parts(),
                        value.separator(), value.label(), hidden, value.alternate(), style);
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

    int fifthsAt(Time time) {
        for (var change : pending.headMap(time, true).descendingMap().values())
            if (change.key != null) return change.key.fifths();
        return current.key().fifths();
    }

    Meter openingMeter() {
        Change first = pending.get(Time.ZERO);
        return first == null || first.meter == null ? current.meter() : first.meter;
    }

    Bar finish(Score.Break before, int lines, List<Event> events, List<Direction> directions,
               List<Tuplet> tuplets, double stretch) {
        TreeMap<Time, Signature> result = new TreeMap<>();
        result.put(Time.ZERO, current);
        Time end = Time.ZERO;
        for (Event event : events) {
            Time stop = event.onset().plus(event.duration());
            if (stop.compareTo(end) > 0) end = stop;
        }
        if (!closingClefs.isEmpty()) {
            change(Time.ZERO).cues().addAll(0, closingClefs);
            closingClefs = List.of();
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
            // A clef at the closing barline belongs to the next measure.
            if (!change.additional.isEmpty()) {
                if (closing) closingClefs = change.additional;
                else result.put(entry.getKey(), new Signature(next.clef(), next.key(), next.meter(), change.additional));
            } else if (!next.equals(current) && !closing) result.put(entry.getKey(), next);
            current = next;
        }
        pending.clear();
        boolean tab = result.firstEntry().getValue().clef().tablature();
        int count = lines == 0 ? (tab ? 6 : 5) : lines;
        return new Bar(result, before, tab ? count : 0, events, directions, tuplets, count, stretch,
                new Courtesy(defaults.clef() && opening.clef(), defaults.key() && opening.key(),
                        defaults.meter() && opening.meter(), opening.clefAfterBarline()), null, tab ? tabStyle : TabStyle.STANDARD);
    }
}
