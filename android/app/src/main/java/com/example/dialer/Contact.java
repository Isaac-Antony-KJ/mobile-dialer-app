package com.example.dialer;

/** A contact pulled from the phone or a spreadsheet. */
public class Contact {
    public final int id;
    public final String name;
    public final String phone;

    public Contact(int id, String name, String phone) {
        this.id = id;
        this.name = name;
        this.phone = phone;
    }
}