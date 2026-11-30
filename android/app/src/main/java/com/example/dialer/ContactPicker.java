package com.example.dialer;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;

import java.util.ArrayList;
import java.util.List;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;

/** Wraps the native Android Contact Picker (ContactsContract). */
public final class ContactPicker {

    public static class Result {
        public final String name;
        public final String phone;
        public Result(String name, String phone) { this.name = name; this.phone = phone; }
    }

    public interface OnPicked {
        void picked(List<Result> results);
    }

    private final ActivityResultLauncher<Intent> launcher;
    private final List<OnPicked> listeners = new ArrayList<>();

    public ContactPicker(Fragment fragment) {
        this.launcher = fragment.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                data -> {
                    if (data == null || data.getResultCode() != Activity.RESULT_OK) return;
                    Intent intent = data.getData();
                    if (intent == null) return;
                    List<Result> out = new ArrayList<>();
                    Cursor c = null;
                    try {
                        c = fragment.requireContext().getContentResolver()
                                .query(intent.getData(), null, null, null, null);
                        if (c == null) return;
                        int nameIdx = c.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME);
                        int idIdx = c.getColumnIndex(ContactsContract.Contacts._ID);
                        int hasPhoneIdx = c.getColumnIndex(ContactsContract.Contacts.HAS_PHONE_NUMBER);
                        if (c.moveToFirst()) {
                            String name = nameIdx >= 0 ? c.getString(nameIdx) : "Selected contact";
                            String id = idIdx >= 0 ? c.getString(idIdx) : null;
                            boolean hasPhone = hasPhoneIdx < 0 || Integer.parseInt(c.getString(hasPhoneIdx)) > 0;
                            if (hasPhone && id != null) {
                                Cursor phones = null;
                                try {
                                    phones = fragment.requireContext().getContentResolver()
                                            .query(
                                                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                                                    null,
                                                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?",
                                                    new String[]{id},
                                                    null);
                                    if (phones != null && phones.moveToFirst()) {
                                        int phoneIdx = phones.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
                                        if (phoneIdx >= 0) {
                                            String phone = phones.getString(phoneIdx);
                                            out.add(new Result(name, phone));
                                        }
                                    }
                                } finally {
                                    if (phones != null) phones.close();
                                }
                            }
                        }
                    } finally {
                        if (c != null) c.close();
                    }
                    for (OnPicked l : listeners) l.picked(out);
                });
    }

    public void addOnPickedListener(OnPicked listener) {
        listeners.add(listener);
    }

    public void launch() {
        Intent intent = new Intent(Intent.ACTION_PICK);
        intent.setData(ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
        launcher.launch(intent);
    }
}