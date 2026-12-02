package com.example.ledger.ui;

import android.content.Context;

import com.example.ledger.data.Transaction;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ChartUiState {
    public final int type;
    public final String periodLabel;
    public final boolean showBackToToday;
    public final boolean loaded;
    public final List<Slice> slices;

    private ChartUiState(
            int type,
            String periodLabel,
            boolean showBackToToday,
            boolean loaded,
            List<Slice> slices
    ) {
        this.type = type;
        this.periodLabel = periodLabel;
        this.showBackToToday = showBackToToday;
        this.loaded = loaded;
        this.slices = slices;
    }

    public static ChartUiState create(
            LocalDate start,
            LocalDate end,
            int type,
            List<Transaction> all,
            boolean loaded,
            Context context
    ) {
        Map<String, long[]> totals = new HashMap<>();
        if (all != null) {
            for (int i = 0; i < all.size(); i++) {
                Transaction transaction = all.get(i);
                if (transaction.type != type) {
                    continue;
                }
                long[] bucket = totals.get(transaction.categoryKey);
                if (bucket == null) {
                    bucket = new long[2];
                    totals.put(transaction.categoryKey, bucket);
                }
                bucket[0] += transaction.amountCents;
                bucket[1] += 1L;
            }
        }
        List<Slice> slices = new ArrayList<>();
        for (Map.Entry<String, long[]> entry : totals.entrySet()) {
            if (entry.getValue()[0] > 0L) {
                slices.add(new Slice(entry.getKey(), entry.getValue()[0], (int) entry.getValue()[1]));
            }
        }
        Collections.sort(slices, (left, right) -> Long.compare(right.cents, left.cents));
        YearMonth currentMonth = YearMonth.now();
        boolean currentMonthRange = start.equals(currentMonth.atDay(1))
                && end.equals(currentMonth.atEndOfMonth());
        return new ChartUiState(
                type,
                LedgerUiState.formatRange(start, end, context),
                !currentMonthRange,
                loaded,
                slices
        );
    }

    public static final class Slice {
        public final String key;
        public final long cents;
        public final int count;

        public Slice(String key, long cents, int count) {
            this.key = key;
            this.cents = cents;
            this.count = count;
        }
    }
}
