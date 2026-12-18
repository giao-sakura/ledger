package com.example.ledger.ui;

import com.example.ledger.data.Category;
import com.example.ledger.data.Money;
import com.example.ledger.data.Transaction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class WechatBillParser {
    private static final Pattern AMOUNT = Pattern.compile("([+＋\\-−－])?\\s*¥?\\s*(\\d{1,8}[.]\\d{2})");
    private static final Pattern CLOCK = Pattern.compile("(?<!\\d)\\d{1,2}[:：]\\d{2}\\s*[1lI|｜丨]?");
    private static final Pattern LEADING_BAR = Pattern.compile("^[1lI|｜丨](?=[\\p{IsHan}A-Za-z])");

    private WechatBillParser() {
    }

    public static final class Piece {
        public final String text;
        public final int centerX;
        public final int centerY;
        public final int height;

        public Piece(String text, int centerX, int centerY, int height) {
            this.text = text == null ? "" : text;
            this.centerX = centerX;
            this.centerY = centerY;
            this.height = height;
        }
    }

    public static final class Bill {
        public final int type;
        public final long amountCents;
        public final String categoryKey;
        public final String categoryName;
        public final String note;

        public Bill(int type, long amountCents, String categoryKey, String categoryName, String note) {
            this.type = type;
            this.amountCents = amountCents;
            this.categoryKey = categoryKey;
            this.categoryName = categoryName;
            this.note = note == null ? "" : note;
        }
    }

    public static List<Bill> parse(List<Piece> pieces, List<Category> categories) {
        List<Bill> bills = new ArrayList<>();
        if (pieces == null || pieces.isEmpty()) {
            return bills;
        }
        List<Piece> ordered = new ArrayList<>();
        for (int i = 0; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            if (piece != null && !piece.text.trim().isEmpty()) {
                ordered.add(piece);
            }
        }
        Collections.sort(ordered, Comparator.comparingInt((Piece piece) -> piece.centerY).thenComparingInt(piece -> piece.centerX));
        int gap = rowGap(ordered);
        List<Piece> band = new ArrayList<>();
        int lastY = Integer.MIN_VALUE;
        for (int i = 0; i < ordered.size(); i++) {
            Piece piece = ordered.get(i);
            if (!band.isEmpty() && piece.centerY - lastY > gap) {
                addBill(bills, band, categories);
                band.clear();
            }
            band.add(piece);
            lastY = piece.centerY;
        }
        addBill(bills, band, categories);
        return bills;
    }

    private static int rowGap(List<Piece> pieces) {
        List<Integer> heights = new ArrayList<>();
        for (int i = 0; i < pieces.size(); i++) {
            if (pieces.get(i).height > 0) {
                heights.add(pieces.get(i).height);
            }
        }
        if (heights.isEmpty()) {
            return 48;
        }
        Collections.sort(heights);
        return Math.max(24, heights.get(heights.size() / 2) * 2);
    }

    private static void addBill(List<Bill> bills, List<Piece> band, List<Category> categories) {
        if (band.isEmpty()) {
            return;
        }
        String blob = join(band);
        if (isChrome(blob)) {
            return;
        }
        Amount amount = rightmostAmount(band);
        if (amount == null) {
            return;
        }
        long cents = Money.parseYuan(amount.number);
        if (cents < 0) {
            return;
        }
        int type = billType(amount, categories, blob);
        Category category = matchCategory(categories, type, blob);
        String note = noteOf(band, amount, category);
        bills.add(new Bill(type, cents, category.key, category.name, note));
    }

    private static String join(List<Piece> band) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < band.size(); i++) {
            if (text.length() > 0) {
                text.append('\n');
            }
            text.append(band.get(i).text);
        }
        return text.toString();
    }

    private static boolean isChrome(String text) {
        if (text.contains("总支出") || text.contains("总入账") || text.contains("记账本") || text.contains("全部类型") || text.contains("记一笔")) {
            return true;
        }
        String trimmed = text.replace(" ", "").replace("\n", "");
        return "明细".equals(trimmed) || "统计".equals(trimmed) || "设置".equals(trimmed);
    }

    private static Amount rightmostAmount(List<Piece> band) {
        Amount best = null;
        for (int i = 0; i < band.size(); i++) {
            Piece piece = band.get(i);
            Matcher matcher = AMOUNT.matcher(piece.text);
            while (matcher.find()) {
                Amount found = new Amount(piece, matcher.start(), matcher.end(), matcher.group(1), matcher.group(2));
                if (best == null || piece.centerX > best.piece.centerX || (piece.centerX == best.piece.centerX && found.start > best.start)) {
                    best = found;
                }
            }
        }
        if (best == null) {
            return null;
        }
        if (!best.expense) {
            for (int i = 0; i < band.size(); i++) {
                Piece piece = band.get(i);
                String mark = piece.text.trim();
                if (piece.centerX < best.piece.centerX && (mark.equals("-") || mark.equals("−") || mark.equals("－"))) {
                    best.expense = true;
                    break;
                }
            }
        }
        return best;
    }

    private static int billType(Amount amount, List<Category> categories, String text) {
        if (amount.expense) {
            return Transaction.EXPENSE;
        }
        if (amount.signed) {
            return Transaction.INCOME;
        }
        boolean expenseName = hasNamedCategory(categories, Transaction.EXPENSE, text);
        boolean incomeName = hasNamedCategory(categories, Transaction.INCOME, text);
        if (expenseName && !incomeName) {
            return Transaction.EXPENSE;
        }
        return Transaction.INCOME;
    }

    private static boolean hasNamedCategory(List<Category> categories, int type, String text) {
        if (categories == null) {
            return false;
        }
        for (int i = 0; i < categories.size(); i++) {
            Category category = categories.get(i);
            if (category.type == type && category.name != null && !"其他".equals(category.name) && text.contains(category.name)) {
                return true;
            }
        }
        return false;
    }

    private static Category matchCategory(List<Category> categories, int type, String text) {
        Category best = null;
        if (categories == null) {
            return fallback(null, type);
        }
        for (int i = 0; i < categories.size(); i++) {
            Category category = categories.get(i);
            if (category.type != type || category.name == null || category.name.isEmpty() || "其他".equals(category.name)) {
                continue;
            }
            if (text.contains(category.name) && (best == null || category.name.length() > best.name.length())) {
                best = category;
            }
        }
        return best == null ? fallback(categories, type) : best;
    }

    private static Category fallback(List<Category> categories, int type) {
        if (categories != null) {
            for (int i = 0; i < categories.size(); i++) {
                Category category = categories.get(i);
                if (category.type == type && "其他".equals(category.name)) {
                    return category;
                }
            }
        }
        if (type == Transaction.INCOME) {
            return new Category("other_income", "其他", Transaction.INCOME, 0, "其", false);
        }
        return new Category("other", "其他", Transaction.EXPENSE, 0, "其", false);
    }

    private static String noteOf(List<Piece> band, Amount amount, Category category) {
        StringBuilder note = new StringBuilder();
        for (int i = 0; i < band.size(); i++) {
            Piece piece = band.get(i);
            String text = piece.text;
            if (piece == amount.piece) {
                text = text.substring(0, amount.start) + text.substring(amount.end);
            }
            text = CLOCK.matcher(text).replaceAll("");
            if (note.length() > 0) {
                note.append(' ');
            }
            note.append(text);
        }
        String cleaned = note.toString().replace("|", " ").replace("｜", " ");
        if (category != null && category.name != null) {
            cleaned = cleaned.replaceFirst(Pattern.quote(category.name), "");
        }
        cleaned = cleaned.replaceAll("\\s+", " ").trim();
        return LEADING_BAR.matcher(cleaned).replaceFirst("").trim();
    }

    private static final class Amount {
        private final Piece piece;
        private final int start;
        private final int end;
        private final String number;
        private final boolean signed;
        private boolean expense;

        private Amount(Piece piece, int start, int end, String sign, String number) {
            this.piece = piece;
            this.start = start;
            this.end = end;
            this.number = number;
            this.signed = sign != null;
            this.expense = sign != null && sign.charAt(0) != '+' && sign.charAt(0) != '＋';
        }
    }
}
