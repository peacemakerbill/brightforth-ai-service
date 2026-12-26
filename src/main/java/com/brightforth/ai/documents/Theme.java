package com.brightforth.ai.documents;

import java.util.List;
import java.util.Map;

/**
 * How a document looks. Colours are six digit hex without the hash. Font is sans, serif or mono, and header is band (a
 * coloured block behind the title), line (a rule under it) or plain.
 */
public record Theme(String id, String name, String primary, String accent, String zebra, String font, String header) {

    public static final List<Theme> ALL = List.of(
            new Theme("brightforth", "Brightforth", "101014", "FF5A36", "FFF1ED", "sans", "line"),
            new Theme("ocean", "Ocean", "0B4F8A", "1D9BF0", "EDF6FD", "sans", "band"),
            new Theme("forest", "Forest", "14532D", "1F8A4C", "EEF7F0", "sans", "band"),
            new Theme("sunset", "Sunset", "9A3412", "F97316", "FFF4EB", "sans", "band"),
            new Theme("royal", "Royal", "3B1E78", "7C3AED", "F4F0FD", "serif", "band"),
            new Theme("rose", "Rose", "9D174D", "EC4899", "FDF0F6", "sans", "line"),
            new Theme("gold", "Gold", "3F3422", "B8860B", "FBF6E8", "serif", "line"),
            new Theme("teal", "Teal", "115E59", "14B8A6", "ECFAF8", "sans", "line"),
            new Theme("crimson", "Crimson", "7F1D1D", "DC2626", "FDEFEF", "serif", "band"),
            new Theme("slate", "Slate", "1E293B", "64748B", "F1F5F9", "sans", "band"),
            new Theme("midnight", "Midnight", "0F172A", "38BDF8", "EEF2F7", "sans", "band"),
            new Theme("classic", "Classic", "1F2A44", "1F2A44", "F4F4F5", "serif", "plain"),
            new Theme("mono", "Plain black", "111111", "555555", "F4F4F4", "sans", "plain"),
            new Theme("terminal", "Typewriter", "1B1B1B", "2F7D32", "F0F5F0", "mono", "line"));

    public static Theme of(String id) {
        return ALL.stream().filter(t -> t.id().equalsIgnoreCase(String.valueOf(id))).findFirst().orElse(ALL.get(0));
    }

    /** This theme with the parts a person described changed. Values that are not usable are ignored. */
    public Theme with(Map<?, ?> changes) {
        if (changes == null) {
            return this;
        }
        return new Theme(id, name, colour(changes.get("primary"), primary), colour(changes.get("accent"), accent),
                colour(changes.get("zebra"), zebra), one(changes.get("font"), font, "sans", "serif", "mono"),
                one(changes.get("header"), header, "band", "line", "plain"));
    }

    private static String colour(Object value, String otherwise) {
        String hex = value == null ? "" : value.toString().trim().replace("#", "");
        return hex.matches("[0-9a-fA-F]{6}") ? hex.toUpperCase() : otherwise;
    }

    private static String one(Object value, String otherwise, String... allowed) {
        String wanted = value == null ? "" : value.toString().trim().toLowerCase();
        return List.of(allowed).contains(wanted) ? wanted : otherwise;
    }
}
