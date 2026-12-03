package com.example.dialer;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.JsonReader;
import android.util.JsonWriter;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

/** Persists the in-progress call session (queue, cursor, timer, undo history). */
public final class SessionStore {

    static final String PREFS = "queueDialerSession";
    static final String KEY = "session_json";

    /** One logged action, kept so the user can undo. */
    public static class UndoEntry {
        public int index;
        public String previousStatus;
        public String previousNote;
        /** "STATUS" for logOutcome, "NOTE" for note edits. */
        public String type = "STATUS";
    }

    private final SharedPreferences sp;

    public SessionStore(Context ctx) {
        this.sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public void save(List<QueueItem> queue, int currentIndex, long elapsedBeforePause,
                     List<UndoEntry> history, boolean isBiometricLocked) {
        StringWriter sw = new StringWriter();
        JsonWriter w = new JsonWriter(sw);
        try {
            w.beginObject();
            w.name("currentIndex").value(currentIndex);
            w.name("elapsedBeforePause").value(elapsedBeforePause);
            w.name("biometricLocked").value(isBiometricLocked);
            w.name("history").beginArray();
            for (UndoEntry u : history) {
                w.beginObject();
                w.name("i").value(u.index);
                w.name("s").value(u.previousStatus);
                w.name("n").value(u.previousNote == null ? "" : u.previousNote);
                w.name("t").value(u.type == null ? "STATUS" : u.type);
                w.endObject();
            }
            w.endArray();
            w.name("queue").beginArray();
            for (QueueItem it : queue) {
                w.beginObject();
                w.name("name").value(it.name);
                w.name("phone").value(it.phone);
                w.name("status").value(it.status);
                w.name("note").value(it.note == null ? "" : it.note);
                w.endObject();
            }
            w.endArray();
            w.endObject();
            w.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        sp.edit().putString(KEY, sw.toString()).apply();
    }

    /** Returns null when there is no saved session. */
    public static class Saved {
        public List<QueueItem> queue;
        public int currentIndex;
        public long elapsedBeforePause;
        public List<UndoEntry> history;
        public boolean isBiometricLocked = false;
    }

    public Saved load() {
        String raw;
        try {
            raw = sp.getString(KEY, "");
        } catch (Throwable e) {
            return null;
        }
        if (raw == null || raw.isEmpty()) return null;
        try {
            JsonReader jr = new JsonReader(new StringReader(raw));
            Saved s = new Saved();
            s.queue = new ArrayList<>();
            s.history = new ArrayList<>();
            jr.beginObject();
            while (jr.hasNext()) {
                String n = jr.nextName();
                if (n.equals("currentIndex")) s.currentIndex = (int) jr.nextLong();
                else if (n.equals("elapsedBeforePause")) s.elapsedBeforePause = jr.nextLong();
                else if (n.equals("biometricLocked")) s.isBiometricLocked = jr.nextBoolean();
                else if (n.equals("history")) {
                    jr.beginArray();
                    while (jr.hasNext()) {
                        UndoEntry u = new UndoEntry();
                        jr.beginObject();
                        while (jr.hasNext()) {
                            String f = jr.nextName();
                            if (f.equals("i")) u.index = (int) jr.nextLong();
                            else if (f.equals("s")) u.previousStatus = jr.nextString();
                            else if (f.equals("n")) u.previousNote = jr.nextString();
                            else if (f.equals("t")) u.type = jr.hasNext() ? jr.nextString() : "STATUS";
                            else jr.skipValue();
                        }
                        jr.endObject();
                        s.history.add(u);
                    }
                    jr.endArray();
                } else if (n.equals("queue")) {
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
                        s.queue.add(it);
                    }
                    jr.endArray();
                } else jr.skipValue();
            }
            jr.endObject();
            jr.close();
            if (s.queue.isEmpty()) return null;
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    public void clear() {
        sp.edit().remove(KEY).apply();
    }
}