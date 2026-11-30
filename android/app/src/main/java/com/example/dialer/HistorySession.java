package com.example.dialer;

import java.util.ArrayList;
import java.util.List;

/**
 * A finished call session kept in the History tab.
 * Each entry is a named snapshot of a queue with final outcomes + notes,
 * and can be re-edited, recalled into a live queue, or deleted.
 * Stored as JSON in SharedPreferences.
 */
public class HistorySession {
    public long id;
    public String label;
    public long timestamp;
    public List<QueueItem> items = new ArrayList<>();

    public HistorySession(String label) {
        this.id = System.currentTimeMillis();
        this.label = label == null || label.isEmpty() ? "Session " + this.id : label;
        this.timestamp = System.currentTimeMillis();
    }
}
