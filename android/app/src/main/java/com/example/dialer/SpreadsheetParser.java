package com.example.dialer;

import android.content.Context;
import android.net.Uri;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.HashSet;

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
        boolean isCsv = "text/csv".equals(mime) || uri.toString().endsWith(".csv");
        try {
            InputStream is = context.getContentResolver().openInputStream(uri);
            if (is == null) return new Result(null, "Could not open file");
            if (isCsv) {
                parseCsv(is, contacts, seenPhones);
            } else {
                parseExcel(is, contacts, seenPhones);
            }
            is.close();
        } catch (Exception e) {
            return new Result(null, "Parse failed: " + e.getMessage());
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

    private static void parseExcel(InputStream is, List<Contact> contacts, Set<String> seen) throws Exception {
        try (Workbook wb = WorkbookFactory.create(is)) {
            for (Sheet sheet : wb) {
                for (Row row : sheet) {
                    if (row.getRowNum() == 0) continue; // skip header
                    Cell nameCell = row.getCell(0);
                    Cell phoneCell = row.getCell(1);
                    if (phoneCell == null) continue;
                    String phone = cellToString(phoneCell).trim();
                    phone = sanitizePhone(phone);
                    if (phone == null || countDigits(phone) < 5) continue;
                    String name = nameCell != null ? cellToString(nameCell).trim() : "";
                    if (seen.add(phone)) contacts.add(new Contact(contacts.size(), name.isEmpty() ? "Unknown" : name, phone));
                }
            }
        }
    }

    private static String cellToString(Cell cell) {
        if (cell == null) return "";
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> String.valueOf((long) cell.getNumericCellValue());
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> cell.getStringCellValue();
            default -> "";
        };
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