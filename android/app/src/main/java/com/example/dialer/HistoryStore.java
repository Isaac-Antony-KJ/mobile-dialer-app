package com.example.dialer;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.JsonReader;
import android.util.JsonWriter;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

/** Persistence for editable session history (SharedPreferences + manual JSON). */
public final class HistoryStore {

    static final String PREFS = "queueDialerHistory";
    static final String KEY = "sessions_json";

    private final SharedPreferences sp;

    public HistoryStore(Context ctx) {
        this.sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public List<HistorySession> loadAll() {
        String raw;
        try {
            raw = sp.getString(KEY, "");
        } catch (Throwable e) {
            return new ArrayList<>();
        }
        if (raw == null || raw.isEmpty()) return new ArrayList<>();
        try {
            return readAll(new StringReader(raw));
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /** Inserts a new session, or replaces an existing one with the same id. */
    public void save(HistorySession s) {
        List<HistorySession> all = loadAll();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id == s.id) { all.set(i, s); writeAll(all); return; }
        }
        all.add(0, s);
        writeAll(all);
    }

    public void delete(long id) {
        List<HistorySession> all = loadAll();
        List<HistorySession> keep = new ArrayList<>();
        for (HistorySession s : all) if (s.id != id) keep.add(s);
        writeAll(keep);
    }

    public HistorySession get(long id) {
        for (HistorySession s : loadAll()) if (s.id == id) return s;
        return null;
    }

    private void writeAll(List<HistorySession> all) {
        sp.edit().putString(KEY, writeAllString(all)).apply();
    }

    // ---------- JSON round-trip (manual, no Gson dependency) ----------
    static String writeAllString(List<HistorySession> all) {
        StringWriter sw = new StringWriter();
        JsonWriter w = new JsonWriter(sw);
        try {
            w.beginArray();
            for (HistorySession s : all) {
                w.beginObject();
                w.name("id").value(s.id);
                w.name("label").value(s.label);
                w.name("timestamp").value(s.timestamp);
                w.name("items").beginArray();
                for (QueueItem it : s.items) {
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

    static List<HistorySession> readAll(java.io.Reader r) throws Exception {
        JsonReader jr = new JsonReader(r);
        List<HistorySession> out = new ArrayList<>();
        jr.beginArray();
        while (jr.hasNext()) {
            HistorySession s = new HistorySession("");
            jr.beginObject();
            while (jr.hasNext()) {
                String n = jr.nextName();
                if (n.equals("id")) s.id = jr.nextLong();
                else if (n.equals("label")) s.label = jr.nextString();
                else if (n.equals("timestamp")) s.timestamp = jr.nextLong();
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
                        s.items.add(it);
                    }
                    jr.endArray();
                } else jr.skipValue();
            }
            jr.endObject();
            out.add(s);
        }
        jr.endArray();
        jr.close();
        return out;
    }
}
