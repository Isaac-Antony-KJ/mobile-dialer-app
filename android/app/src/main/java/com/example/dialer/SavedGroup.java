package com.example.dialer;

import java.util.ArrayList;
import java.util.List;

/**
 * A saved group: a named snapshot of a queue that can be reloaded later.
 * Stored as JSON in SharedPreferences.
 */
public class SavedGroup {
    public String name;
    public long createdAt;
    public List<QueueItem> items = new ArrayList<>();

    public SavedGroup(String name) {
        this.name = name;
        this.createdAt = System.currentTimeMillis();
    }
}