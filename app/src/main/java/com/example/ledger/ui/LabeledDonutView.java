package com.example.ledger.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.ledger.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class LabeledDonutView extends View {
    public static final class Slice {
        public final int color;
        public final String label;
        public final long amount;

        public Slice(int color, String label, long amount) {
            this.color = color;
            this.label = label;
            this.amount = amount;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final int holeColor;
    private final int emptyColor;
    private List<Slice> slices = new ArrayList<>();

    public LabeledDonutView(Context context) {
        this(context, null);
    }

    public LabeledDonutView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        holeColor = ContextCompat.getColor(context, R.color.paper);
        emptyColor = ContextCompat.getColor(context, R.color.ink_soft);
        textPaint.setTextSize(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                12f,
                getResources().getDisplayMetrics()
        ));
    }

    public void setSlices(List<Slice> next) {
        slices = next == null ? new ArrayList<>() : next;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        float width = getWidth();
        float height = getHeight();
        if (width <= 0f || height <= 0f) {
            return;
        }
        float outer = Math.min(52f * density, width * 0.16f);
        float inner = outer * 0.58f;
        float cx = width / 2f;
        float cy = Math.min(height * 0.46f, 148f * density);
        float ring = (outer + inner) / 2f;
        float stroke = outer - inner;

        long total = 0L;
        for (int i = 0; i < slices.size(); i++) {
            if (slices.get(i).amount > 0L) {
                total += slices.get(i).amount;
            }
        }
        if (total <= 0L) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setColor(emptyColor);
            canvas.drawCircle(cx, cy, ring, paint);
            return;
        }

        List<Placed> placed = new ArrayList<>();
        float cursor = -90f;
        int positive = 0;
        for (int i = 0; i < slices.size(); i++) {
            if (slices.get(i).amount > 0L) {
                positive++;
            }
        }
        for (int i = 0; i < slices.size(); i++) {
            Slice slice = slices.get(i);
            if (slice.amount <= 0L) {
                continue;
            }
            float sweep = slice.amount * 360f / total;
            Placed item = new Placed();
            item.color = slice.color;
            item.label = slice.label == null ? "" : slice.label;
            item.start = cursor;
            item.sweep = sweep;
            item.mid = cursor + sweep / 2f;
            double radians = Math.toRadians(item.mid);
            item.side = Math.cos(radians) >= 0d ? 1 : -1;
            item.y = cy + (float) Math.sin(radians) * (outer + 28f * density);
            textPaint.setTextSize(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP,
                    12f,
                    getResources().getDisplayMetrics()
            ));
            item.textWidth = textPaint.measureText(item.label);
            placed.add(item);
            cursor += sweep;
        }
        separate(placed, 1, 16f * density, height);
        separate(placed, -1, 16f * density, height);

        float gap = positive > 1 ? 1.5f : 0f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStrokeWidth(stroke);
        oval.set(cx - ring, cy - ring, cx + ring, cy + ring);
        for (int i = 0; i < placed.size(); i++) {
            Placed item = placed.get(i);
            float drawStart = item.start + gap / 2f;
            float drawSweep = Math.max(0.4f, item.sweep - gap);
            paint.setColor(item.color);
            canvas.drawArc(oval, drawStart, drawSweep, false, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(holeColor);
        canvas.drawCircle(cx, cy, inner - 1f, paint);

        float pad = 4f * density;
        for (int i = 0; i < placed.size(); i++) {
            Placed item = placed.get(i);
            double radians = Math.toRadians(item.mid);
            float rimX = cx + (float) Math.cos(radians) * (outer + 2f * density);
            float rimY = cy + (float) Math.sin(radians) * (outer + 2f * density);
            float textX = item.side > 0 ? width - pad : pad;
            float lineEnd = item.side > 0
                    ? textX - item.textWidth - 6f * density
                    : textX + item.textWidth + 6f * density;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1f * density);
            paint.setColor(item.color);
            canvas.drawLine(rimX, rimY, lineEnd, item.y, paint);
            textPaint.setColor(item.color);
            textPaint.setTextAlign(item.side > 0 ? Paint.Align.RIGHT : Paint.Align.LEFT);
            canvas.drawText(item.label, textX, item.y + textPaint.getTextSize() * 0.35f, textPaint);
        }
    }

    private static void separate(List<Placed> placed, int side, float gap, float height) {
        List<Placed> group = new ArrayList<>();
        for (int i = 0; i < placed.size(); i++) {
            if (placed.get(i).side == side) {
                group.add(placed.get(i));
            }
        }
        Collections.sort(group, (left, right) -> Float.compare(left.y, right.y));
        for (int i = 1; i < group.size(); i++) {
            if (group.get(i).y < group.get(i - 1).y + gap) {
                group.get(i).y = group.get(i - 1).y + gap;
            }
        }
        if (!group.isEmpty() && group.get(0).y < 14f) {
            float shift = 14f - group.get(0).y;
            for (int i = 0; i < group.size(); i++) {
                group.get(i).y += shift;
            }
        }
        if (!group.isEmpty()) {
            float overflow = group.get(group.size() - 1).y - (height - 14f);
            if (overflow > 0f) {
                for (int i = 0; i < group.size(); i++) {
                    group.get(i).y -= overflow;
                }
            }
        }
    }

    private static final class Placed {
        int color;
        String label;
        float start;
        float sweep;
        float mid;
        int side;
        float y;
        float textWidth;
    }
}
