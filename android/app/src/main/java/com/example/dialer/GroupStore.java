package com.example.dialer;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.JsonReader;
import android.util.JsonWriter;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

/** Persistence for saved groups (SharedPreferences) and report exports. */
public final class GroupStore {

    static final String PREFS = "queueDialerGroups";
    static final String KEY_LIST = "groups_json";

    private final Context ctx;
    private final SharedPreferences sp;

    public GroupStore(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Save (or replace) a group. Returns false if a group with that name exists. */
    public boolean save(SavedGroup g) {
        List<SavedGroup> all = loadAll();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).name.equalsIgnoreCase(g.name)) return false;
        }
        all.add(0, g);
        writeAll(all);
        return true;
    }

    public void delete(String name) {
        List<SavedGroup> all = loadAll();
        List<SavedGroup> keep = new ArrayList<>();
        for (SavedGroup g : all) if (!g.name.equalsIgnoreCase(name)) keep.add(g);
        writeAll(keep);
    }

    public List<SavedGroup> loadAll() {
        String raw;
        try {
            raw = sp.getString(KEY_LIST, "");
        } catch (Throwable e) {
            return new ArrayList<>();
        }
        if (raw == null || raw.isEmpty()) return new ArrayList<>();
        try {
            return readAll(new java.io.StringReader(raw));
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private void writeAll(List<SavedGroup> all) {
        sp.edit().putString(KEY_LIST, writeAllString(all)).apply();
    }

    // ---------- JSON round-trip (manual, no Gson dependency) ----------
    static String writeAllString(List<SavedGroup> all) {
        StringWriter sw = new StringWriter();
        JsonWriter w = new JsonWriter(sw);
        try {
            w.beginArray();
            for (SavedGroup g : all) {
                w.beginObject();
                w.name("name").value(g.name);
                w.name("createdAt").value(g.createdAt);
                w.name("items").beginArray();
                for (QueueItem it : g.items) {
                    w.beginObject();
                    w.name("name").value(it.name);
                    w.name("phone").value(it.phone);
                    w.name("status").value(it.status);
                    w.name("note").value(it.note == null ? "" : it.note);
                    w.endObject();
                }
                w.endArray();
                w.endObject();
            }
            w.endArray();
            w.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return sw.toString();
    }

    static List<SavedGroup> readAll(java.io.Reader r) throws Exception {
        JsonReader jr = new JsonReader(r);
        List<SavedGroup> out = new ArrayList<>();
        jr.beginArray();
        while (jr.hasNext()) {
            SavedGroup g = new SavedGroup("");
            jr.beginObject();
            while (jr.hasNext()) {
                String n = jr.nextName();
                if (n.equals("name")) g.name = jr.nextString();
                else if (n.equals("createdAt")) g.createdAt = jr.nextLong();
                else if (n.equals("items")) {
                    jr.beginArray();
                    while (jr.hasNext()) {
                        QueueItem it = new QueueItem("", "");
                        jr.beginObject();
                        while (jr.hasNext()) {
                            String f = jr.nextName();
                            if (f.equals("name")) it.name = jr.nextString();
                            else if (f.equals("phone")) it.phone = jr.nextString();
                            else if (f.equals("status")) it.status = jr.nextString();
                            else if (f.equals("note")) it.note = jr.nextString();
                            else jr.skipValue();
                        }
                        jr.endObject();
                        g.items.add(it);
                    }
                    jr.endArray();
                } else jr.skipValue();
            }
            jr.endObject();
            out.add(g);
        }
        jr.endArray();
        jr.close();
        return out;
    }

    // ---------- Report export ----------
    /** Writes the report to the app's external files dir and returns its path. */
    public File writeReportFile(String filename, String content) {
        File dir = ctx.getExternalFilesDir(null);
        if (dir == null) dir = ctx.getFilesDir();
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, filename);
        try (FileWriter fw = new FileWriter(f)) {
            fw.write(content);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return f;
    }
}