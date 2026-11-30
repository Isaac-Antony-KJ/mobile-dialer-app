package com.example.dialer;

/** One entry in the working call queue. */
public class QueueItem {
    public String name;
    public String phone;
    public String status;   // pending | answered | no-answer | voicemail | callback | skipped
    public String note;

    public QueueItem(String name, String phone) {
        this.name = name;
        this.phone = phone;
        this.status = "pending";
        this.note = "";
    }
}