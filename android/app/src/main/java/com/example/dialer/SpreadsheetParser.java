package com.example.dialer;

import android.content.Context;
import android.net.Uri;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class SpreadsheetParser {

    public static class Result {
        public final List<Contact> contacts;
        public final String error;
        public Result(List<Contact> contacts, String error) {
            this.contacts = contacts;
            this.error = error;
        }
    }

    public static Result parse(Context context, Uri uri) {
        List<Contact> contacts = new ArrayList<>();
        Set<String> seenPhones = new HashSet<>();
        String mime = context.getContentResolver().getType(uri);
        String path = uri.toString();
        boolean isCsv = "text/csv".equals(mime) || path.endsWith(".csv");
        // Reject legacy .xls explicitly so we don't crash with NoClassDefFoundError.
        if (!isCsv && path.toLowerCase().endsWith(".xls")) {
            return new Result(null, context.getString(R.string.xls_legacy_msg));
        }
        try {
            InputStream is = context.getContentResolver().openInputStream(uri);
            if (is == null) return new Result(null, "Could not open file");
            if (isCsv) {
                parseCsv(is, contacts, seenPhones);
            } else {
                parseExcel(is, contacts, seenPhones);
            }
            is.close();
        } catch (Throwable t) {
            return new Result(null, "Parse failed: " + t.getMessage());
        }
        if (contacts.isEmpty()) return new Result(null, "No valid contacts found");
        return new Result(contacts, null);
    }

    private static void parseCsv(InputStream is, List<Contact> contacts, Set<String> seen) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(is));
        String line;
        boolean first = true;
        int rowNum = 0;
        while ((line = br.readLine()) != null) {
            rowNum++;
            if (line.trim().isEmpty()) continue;
            String[] parts = line.split(",", 3);
            if (parts.length < 2) continue;
            String name = parts[0].trim().replace("\"", "");
            String phone = parts[1].trim().replace("\"", "");
            if (first && !looksLikePhone(phone)) { first = false; continue; }
            first = false;
            phone = sanitizePhone(phone);
            if (phone == null || countDigits(phone) < 5) continue;
            if (seen.add(phone)) contacts.add(new Contact(contacts.size(), name.isEmpty() ? "Unknown" : name, phone));
        }
    }

    /** .xlsx is a ZIP archive containing xl/sharedStrings.xml and xl/worksheets/sheet1.xml. */
    private static void parseExcel(InputStream is, List<Contact> contacts, Set<String> seen)
            throws IOException, XmlPullParserException {
        HashMap<Integer, String> sharedStrings = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(is)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if ("xl/sharedStrings.xml".equals(name)) {
                    loadSharedStrings(zis, sharedStrings);
                } else if (!entry.isDirectory() && "xl/worksheets/sheet1.xml".equals(name)) {
                    loadWorksheet(zis, sharedStrings, contacts, seen);
                }
                zis.closeEntry();
            }
        }
    }

    private static void loadSharedStrings(ZipInputStream zis, HashMap<Integer, String> out)
            throws IOException, XmlPullParserException {
        XmlPullParser p = Xml.newPullParser();
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        p.setInput(zis, null);
        int evt;
        StringBuilder buf = new StringBuilder();
        boolean inText = false;
        while ((evt = p.next()) != XmlPullParser.END_DOCUMENT) {
            if (evt == XmlPullParser.START_TAG) {
                inText = "t".equals(p.getName());
                if (inText) buf.setLength(0);
            } else if (evt == XmlPullParser.END_TAG && "si".equals(p.getName())) {
                out.put(out.size(), buf.toString().trim());
                inText = false;
            } else if (evt == XmlPullParser.TEXT && inText) {
                buf.append(p.getText());
            }
        }
    }

    private static void loadWorksheet(ZipInputStream zis, HashMap<Integer, String> sharedStrings,
                                      List<Contact> contacts, Set<String> seen)
            throws IOException, XmlPullParserException {
        XmlPullParser p = Xml.newPullParser();
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        p.setInput(zis, null);
        int evt;
        int rowIdx = -1;
        String curCol = null;
        String curVal = null;
        boolean collectingText = false;
        // Per-row accumulators: most sheets have name in A, phone in B.
        HashMap<Integer, String> rowName = new HashMap<>();
        HashMap<Integer, String> rowPhone = new HashMap<>();
        while ((evt = p.next()) != XmlPullParser.END_DOCUMENT) {
            if (evt == XmlPullParser.START_TAG) {
                String tag = p.getName();
                if ("row".equals(tag)) {
                    String rAttr = p.getAttributeValue(null, "r");
                    rowIdx = rAttr != null ? Integer.parseInt(rAttr) : -1;
                } else if ("c".equals(tag) && rowIdx >= 0) {
                    curCol = p.getAttributeValue(null, "r"); // e.g. "A1", "B3"
                    String tAttr = p.getAttributeValue(null, "t");
                    boolean isShared = "s".equals(tAttr);
                    if (isShared) {
                        collectingText = true;
                        curVal = null;
                    } else {
                        collectingText = false;
                    }
                } else if ("v".equals(tag) && curCol != null && !collectingText) {
                    // numeric or inline raw value
                    curVal = p.nextText();
                }
            } else if (evt == XmlPullParser.END_TAG) {
                if ("c".equals(p.getName()) && curCol != null && rowIdx > 0) {
                    char col = Character.toUpperCase(curCol.charAt(0));
                    String resolved = resolveValue(curVal, sharedStrings, collectingText);
                    if (col == 'A') {
                        rowName.put(rowIdx, resolved);
                    } else if (col == 'B') {
                        rowPhone.put(rowIdx, resolved);
                    }
                    curCol = null;
                    curVal = null;
                    collectingText = false;
                } else if ("row".equals(p.getName()) && rowIdx > 0) {
                    String name = rowName.getOrDefault(rowIdx, "").trim();
                    String phoneRaw = rowPhone.get(rowIdx);
                    if (phoneRaw != null) {
                        String phone = sanitizePhone(phoneRaw);
                        if (phone != null && countDigits(phone) >= 5 && seen.add(phone)) {
                            contacts.add(new Contact(contacts.size(),
                                    name.isEmpty() ? "Unknown" : name, phone));
                        }
                    }
                    rowIdx = -1;
                }
            } else if (evt == XmlPullParser.TEXT && collectingText && curCol != null) {
                if (curVal == null) curVal = "";
                curVal += p.getText();
            }
        }
    }

    private static String resolveValue(String raw, HashMap<Integer, String> shared,
                                       boolean wasShared) {
        if (raw == null) return "";
        if (wasShared) return shared.getOrDefault(Integer.parseInt(raw.trim()), "");
        // Numeric cell: phones stored as numbers often need rounding.
        try {
            double d = Double.parseDouble(raw.trim());
            // Avoid scientific notation; round to nearest long.
            long l = Math.round(d);
            return Long.toString(l);
        } catch (NumberFormatException ignore) {
            return raw.trim();
        }
    }

    private static boolean looksLikePhone(String s) {
        return s != null && s.matches(".*\\d{3,}.*");
    }

    private static String sanitizePhone(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        boolean plus = s.startsWith("+");
        String digits = s.replaceAll("\\D", "");
        if (digits.isEmpty()) return null;
        return (plus ? "+" : "") + digits;
    }

    private static int countDigits(String s) {
        if (s == null) return 0;
        int c = 0;
        for (char ch : s.toCharArray()) if (Character.isDigit(ch)) c++;
        return c;
    }
}
