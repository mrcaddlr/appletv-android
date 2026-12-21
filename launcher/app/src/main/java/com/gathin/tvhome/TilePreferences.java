package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Per-app tile visibility and independent logo/background choices. */
final class TilePreferences {
    private static final String STORE = "tile_customizations";
    private static final String HIDDEN = "hidden_packages";
    private TilePreferences() { }
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(STORE, Context.MODE_PRIVATE); }
    static Set<String> hidden(Context c) {
        Set<String> saved = prefs(c).getStringSet(HIDDEN, Collections.emptySet());
        return saved == null ? new HashSet<>() : new HashSet<>(saved);
    }
    static boolean setHidden(Context c, String pkg, boolean value) {
        if (!LibraryApps.validPackage(pkg)) return false;
        Set<String> next = hidden(c);
        if (value) next.add(pkg); else next.remove(pkg);
        return prefs(c).edit().putStringSet(HIDDEN, next).commit();
    }
    static String logo(Context c, String pkg) { return prefs(c).getString("logo:" + pkg, "auto"); }
    static boolean setLogo(Context c, String pkg, String mode) {
        if (!LibraryApps.validPackage(pkg) || !("auto".equals(mode) || "icon".equals(mode)
                || "banner".equals(mode) || "none".equals(mode))) return false;
        return prefs(c).edit().putString("logo:" + pkg, mode).commit();
    }
    static String background(Context c, String pkg) { return prefs(c).getString("background:" + pkg, "default"); }
    static boolean setBackground(Context c, String pkg, String mode) {
        if (!LibraryApps.validPackage(pkg) || !("default".equals(mode) || "glass".equals(mode)
                || "dark".equals(mode) || "red".equals(mode) || "blue".equals(mode)
                || "light".equals(mode) || "transparent".equals(mode))) return false;
        return prefs(c).edit().putString("background:" + pkg, mode).commit();
    }
}