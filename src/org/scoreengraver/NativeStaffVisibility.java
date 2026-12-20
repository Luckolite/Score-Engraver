package org.scoreengraver;

import java.util.BitSet;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.IdentityHashMap;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Native empty-system overrides, retaining part membership. */
public record NativeStaffVisibility(StaffVisibility automatic, List<Rule> rules) {
    public enum Mode { AUTO, ALWAYS, NEVER, INSTRUMENT, PART_ALWAYS }
    public record Rule(Mode mode, int part, boolean rescue, boolean cutaway) {}
    static final NativeStaffVisibility EMPTY = new NativeStaffVisibility(StaffVisibility.ALL, List.of());

    public NativeStaffVisibility {
        rules = List.copyOf(rules);
    }

    static NativeStaffVisibility read(List<Element> definitions, String version, StaffVisibility automatic) {
        boolean legacy = version.startsWith("2.") || version.startsWith("3.");
        var parts = new IdentityHashMap<org.w3c.dom.Node, Integer>();
        var rules = new java.util.ArrayList<Rule>();
        boolean custom = false;
        for (Element definition : definitions) {
            int part = parts.computeIfAbsent(definition.getParentNode(), ignored -> parts.size());
            Mode mode;
            if (legacy) {
                mode = switch (text(definition, "hideWhenEmpty")) {
                    case "1" -> Mode.ALWAYS;
                    case "2" -> Mode.NEVER;
                    case "3" -> Mode.INSTRUMENT;
                    default -> Mode.AUTO;
                };
                if (number(definition, "neverHide", 0) != 0) mode = Mode.NEVER;
                custom |= mode != Mode.AUTO;
            } else {
                mode = switch (text((Element) definition.getParentNode(), "hideWhenEmpty")) {
                    case "on" -> Mode.PART_ALWAYS;
                    case "off" -> Mode.NEVER;
                    default -> Mode.INSTRUMENT;
                };
                custom |= mode != Mode.INSTRUMENT;
            }
            boolean rescue = number(definition, "showIfSystemEmpty", 0) != 0;
            boolean cutaway = number(definition, "cutaway", 0) != 0;
            custom |= rescue || cutaway;
            rules.add(new Rule(mode, part, rescue, cutaway));
        }
        custom |= !legacy && automatic != StaffVisibility.ALL && parts.size() < rules.size();
        return custom ? new NativeStaffVisibility(automatic, rules) : EMPTY;
    }

    Rule rule(int staff) {
        return staff < rules.size() ? rules.get(staff) : new Rule(Mode.AUTO, -1 - staff, false, false);
    }

    BitSet select(Score score, int first, BitSet active) {
        int count = score.staves().size();
        boolean globalHide = automatic == StaffVisibility.HIDE_EMPTY
                || automatic == StaffVisibility.KEEP_FIRST_SYSTEM && first != 0;
        var activeParts = new HashSet<Integer>();
        for (int staff = active.nextSetBit(0); staff >= 0; staff = active.nextSetBit(staff + 1))
            activeParts.add(rule(staff).part());
        BitSet visible = (BitSet) active.clone();
        for (int staff = 0; staff < count; staff++) {
            var rule = rule(staff);
            boolean hide = switch (rule.mode()) {
                case ALWAYS -> true;
                case NEVER -> false;
                case AUTO -> globalHide;
                case INSTRUMENT -> globalHide && !activeParts.contains(rule.part());
                case PART_ALWAYS -> !activeParts.contains(rule.part());
            };
            if (!hide) visible.set(staff);
        }
        if (visible.isEmpty()) {
            for (int staff = 0; staff < count; staff++) if (rule(staff).rescue()) visible.set(staff);
            if (visible.isEmpty() && count > 0) visible.set(0);
        }
        for (int staff = 0; staff < count; staff++)
            if (rule(staff).cutaway() && !active.get(staff)) visible.clear(staff);
        return visible;
    }

    Map<Integer, NavigableMap<Integer, SystemLayout.StaffDisplay>> cutaways(List<List<Score.Bar>> staves) {
        var result = new HashMap<Integer, NavigableMap<Integer, SystemLayout.StaffDisplay>>();
        for (int staff = 0; staff < staves.size(); staff++) {
            if (!rule(staff).cutaway()) continue;
            var changes = new TreeMap<Integer, SystemLayout.StaffDisplay>();
            var previous = SystemLayout.StaffDisplay.SHOW;
            var bars = staves.get(staff);
            for (int i = 0; i < bars.size(); i++) {
                var display = StaffVisibility.silent(bars.get(i))
                        ? SystemLayout.StaffDisplay.HIDE : SystemLayout.StaffDisplay.SHOW;
                if (display != previous) changes.put(i, display);
                previous = display;
            }
            if (!changes.isEmpty()) result.put(staff, changes);
        }
        return result;
    }
}
