package com.pitlane.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import com.pitlane.R;
import com.pitlane.model.ObdPid;
import com.pitlane.model.VehicleData;

import java.util.Locale;

/** Canvas dashboard: page 0 is the RPM/speed gauge, page 1 holds the secondary readings. */
public class DashboardView extends View {
    public interface OnDashboardListener {
        void onDashboardTap();
    }

    private static final int PAGE_COUNT = 2;
    private static final float RPM_MAX = 8000f;
    private static final float RPM_WARN = 5000f;
    private static final float RPM_REDLINE = 6500f;
    private static final float ARC_START = 135f;
    private static final float ARC_SWEEP = 270f;
    private static final float KMH_TO_MPH = 0.621371f;
    private static final ObdPid[] TILES = {
            ObdPid.COOLANT, ObdPid.INTAKE_TEMP, ObdPid.LOAD,
            ObdPid.THROTTLE, ObdPid.VOLTAGE, ObdPid.MAF, ObdPid.OIL_TEMP
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final RectF arcRect = new RectF();
    private final Typeface numberTypeface = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private final Typeface labelTypeface = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface bodyTypeface = Typeface.create("sans-serif", Typeface.NORMAL);
    private final int bgColor;
    private final int accentColor;
    private final int textColor;
    private final int secondaryColor;
    private final int trackColor;
    private final int redlineColor;
    private final int successColor;
    private final int warningColor;
    private final int dangerColor;
    private final float minFlingDistance;
    private final GestureDetector gestures;

    private VehicleData data = new VehicleData();
    private int page;
    private boolean stale;
    private boolean demo;
    private boolean unitMph;
    private OnDashboardListener listener;

    public DashboardView(Context context, AttributeSet attrs) {
        super(context, attrs);
        bgColor = getResources().getColor(R.color.bg);
        accentColor = getResources().getColor(R.color.accent);
        textColor = getResources().getColor(R.color.text_primary);
        secondaryColor = getResources().getColor(R.color.text_secondary);
        trackColor = getResources().getColor(R.color.track);
        redlineColor = getResources().getColor(R.color.redline);
        successColor = getResources().getColor(R.color.success);
        warningColor = getResources().getColor(R.color.warning);
        dangerColor = getResources().getColor(R.color.danger);
        minFlingDistance = 28f * getResources().getDisplayMetrics().density;

        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onFling(MotionEvent first, MotionEvent second, float velocityX, float velocityY) {
                if (first == null || second == null) {
                    return false;
                }
                float dx = second.getX() - first.getX();
                float dy = second.getY() - first.getY();
                if (Math.abs(dx) > minFlingDistance && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                    setPage(dx < 0 ? page + 1 : page - 1, true);
                    return true;
                }
                return false;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                return performClick();
            }
        });
        setClickable(true);
        setFocusable(true);
        updateContentDescription();
    }

    public void setOnDashboardListener(OnDashboardListener listener) {
        this.listener = listener;
    }

    public void setData(VehicleData data) {
        this.data = data == null ? new VehicleData() : data;
        invalidate();
    }

    public void setStale(boolean stale) {
        if (this.stale != stale) {
            this.stale = stale;
            invalidate();
        }
    }

    public void setDemo(boolean demo) {
        if (this.demo != demo) {
            this.demo = demo;
            invalidate();
        }
    }

    public void setUnitMph(boolean unitMph) {
        if (this.unitMph != unitMph) {
            this.unitMph = unitMph;
            invalidate();
        }
    }

    public int getPage() {
        return page;
    }

    public void setPage(int newPage, boolean fromUser) {
        int clamped = Math.max(0, Math.min(PAGE_COUNT - 1, newPage));
        if (clamped == page) {
            return;
        }
        page = clamped;
        updateContentDescription();
        invalidate();
        if (fromUser) {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            announceForAccessibility(getResources().getString(
                    page == 0 ? R.string.page_title_rpm : R.string.page_title_engine));
        }
    }

    @SuppressLint("ClickableViewAccessibility") // performClick() is called from onSingleTapUp.
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return gestures.onTouchEvent(event) || super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        if (listener != null) {
            listener.onDashboardTap();
        }
        return true;
    }

    private void updateContentDescription() {
        String pageText = getResources().getString(
                page == 0 ? R.string.cd_page_rpm : R.string.cd_page_engine);
        setContentDescription(pageText + " " + getResources().getString(R.string.cd_dashboard_hint));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) {
            return;
        }
        canvas.drawColor(bgColor);
        float s = Math.min(w, h);
        float cx = w / 2f;
        drawStatus(canvas, cx, h, s);
        if (page == 0) {
            drawMainPage(canvas, h, s, cx);
        } else {
            drawEnginePage(canvas, h, s, cx);
        }
        drawPageDots(canvas, cx, h, s);
    }

    private void drawStatus(Canvas canvas, float cx, int h, float s) {
        String label;
        int color;
        if (demo) {
            label = getResources().getString(R.string.status_demo);
            color = accentColor;
        } else if (stale) {
            label = getResources().getString(R.string.status_stale);
            color = warningColor;
        } else {
            label = getResources().getString(R.string.status_live);
            color = successColor;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(labelTypeface);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(s * 0.045f);
        float dotRadius = s * 0.012f;
        float gap = s * 0.018f;
        float textWidth = paint.measureText(label);
        float total = dotRadius * 2f + gap + textWidth;
        float startX = cx - total / 2f;
        float baseline = h * 0.10f;
        paint.setColor(color);
        canvas.drawCircle(startX + dotRadius, baseline - paint.getTextSize() * 0.35f, dotRadius, paint);
        canvas.drawText(label, startX + dotRadius * 2f + gap, baseline, paint);
    }

    private void drawMainPage(Canvas canvas, int h, float s, float cx) {
        float cy = h * 0.455f;
        float radius = s * 0.255f;
        float stroke = s * 0.065f;
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(trackColor);
        canvas.drawArc(arcRect, ARC_START, ARC_SWEEP, false, paint);

        float redFraction = RPM_REDLINE / RPM_MAX;
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setColor(redlineColor);
        canvas.drawArc(arcRect, ARC_START + ARC_SWEEP * redFraction,
                ARC_SWEEP * (1f - redFraction), false, paint);

        float rpm = data.get(ObdPid.RPM);
        boolean rpmKnown = !Float.isNaN(rpm);
        if (rpmKnown) {
            float fraction = Math.max(0f, Math.min(1f, rpm / RPM_MAX));
            if (fraction > 0.003f) {
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(rpm >= RPM_REDLINE ? dangerColor : rpm >= RPM_WARN ? warningColor : accentColor);
                canvas.drawArc(arcRect, ARC_START, ARC_SWEEP * fraction, false, paint);
            }
        }

        boolean dim = stale && !demo;
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(labelTypeface);
        paint.setTextSize(s * 0.042f);
        paint.setColor(secondaryColor);
        canvas.drawText(ObdPid.RPM.getLabel(), cx, cy - s * 0.085f, paint);

        String rpmText = rpmKnown ? String.valueOf(Math.round(rpm)) : "--";
        float numberSize = s * 0.155f;
        paint.setTypeface(numberTypeface);
        paint.setTextSize(numberSize);
        float maxNumberWidth = radius * 2f - stroke * 1.4f;
        float measured = paint.measureText(rpmText);
        if (measured > maxNumberWidth) {
            paint.setTextSize(numberSize * maxNumberWidth / measured);
        }
        paint.setColor(withAlpha(textColor, dim ? 110 : 255));
        Paint.FontMetrics metrics = paint.getFontMetrics();
        float numberBaseline = cy + s * 0.012f - (metrics.ascent + metrics.descent) / 2f;
        canvas.drawText(rpmText, cx, numberBaseline, paint);

        paint.setTypeface(bodyTypeface);
        paint.setTextSize(s * 0.04f);
        paint.setColor(secondaryColor);
        canvas.drawText(ObdPid.RPM.getUnit(), cx, cy + s * 0.095f, paint);

        float kmh = data.get(ObdPid.SPEED);
        boolean speedKnown = !Float.isNaN(kmh);
        float shown = unitMph ? kmh * KMH_TO_MPH : kmh;
        String speedText = speedKnown ? String.valueOf(Math.round(shown)) : "--";
        String speedUnit = getResources().getString(unitMph ? R.string.unit_mph : R.string.unit_kmh);
        float baseline = h * 0.835f;
        paint.setTextAlign(Paint.Align.LEFT);

        paint.setTypeface(numberTypeface);
        paint.setTextSize(s * 0.12f);
        paint.setColor(withAlpha(textColor, dim ? 110 : 255));
        float valueWidth = paint.measureText(speedText);
        paint.setTypeface(labelTypeface);
        paint.setTextSize(s * 0.045f);
        float unitWidth = paint.measureText(speedUnit);
        float gap = s * 0.02f;
        float startX = cx - (valueWidth + gap + unitWidth) / 2f;

        paint.setTypeface(numberTypeface);
        paint.setTextSize(s * 0.12f);
        canvas.drawText(speedText, startX, baseline, paint);
        paint.setTypeface(labelTypeface);
        paint.setTextSize(s * 0.045f);
        paint.setColor(withAlpha(accentColor, dim ? 110 : 255));
        canvas.drawText(speedUnit, startX + valueWidth + gap, baseline, paint);
    }

    private void drawEnginePage(Canvas canvas, int h, float s, float cx) {
        boolean dim = stale && !demo;
        float columnOffset = s * 0.205f;
        // Four rows between the status pill and the page dots; an odd last tile is centered.
        float firstRow = h * 0.255f;
        float rowGap = h * 0.17f;
        float maxWidth = s * 0.38f;
        for (int i = 0; i < TILES.length; i++) {
            boolean alone = i == TILES.length - 1 && TILES.length % 2 == 1;
            float x = alone ? cx : cx + (i % 2 == 0 ? -columnOffset : columnOffset);
            float rowCy = firstRow + (i / 2) * rowGap;
            ObdPid pid = TILES[i];

            paint.setTypeface(labelTypeface);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(s * 0.04f);
            paint.setColor(secondaryColor);
            float labelWidth = paint.measureText(pid.getLabel());
            if (labelWidth > maxWidth) {
                paint.setTextSize(paint.getTextSize() * maxWidth / labelWidth);
            }
            canvas.drawText(pid.getLabel(), x, rowCy - s * 0.05f, paint);

            float value = data.get(pid);
            String valueText = Float.isNaN(value) ? "--" : formatValue(pid, value);
            String unit = Float.isNaN(value) ? "" : pid.getUnit();
            drawValueWithUnit(canvas, x, rowCy + s * 0.048f, valueText, unit, maxWidth, s, dim);
        }
    }

    private void drawValueWithUnit(Canvas canvas, float centerX, float baseline, String value,
                                   String unit, float maxWidth, float s, boolean dim) {
        float valueSize = s * 0.085f;
        float unitSize = s * 0.044f;
        float gap = s * 0.012f;
        paint.setTypeface(numberTypeface);
        paint.setTextSize(valueSize);
        float valueWidth = paint.measureText(value);
        paint.setTypeface(labelTypeface);
        paint.setTextSize(unitSize);
        float unitWidth = unit.isEmpty() ? 0f : paint.measureText(unit);
        float total = valueWidth + (unit.isEmpty() ? 0f : gap + unitWidth);
        if (total > maxWidth) {
            float scale = maxWidth / total;
            valueSize *= scale;
            unitSize *= scale;
            valueWidth *= scale;
            unitWidth *= scale;
            gap *= scale;
            total = maxWidth;
        }
        float startX = centerX - total / 2f;
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(numberTypeface);
        paint.setTextSize(valueSize);
        paint.setColor(withAlpha(textColor, dim ? 110 : 255));
        canvas.drawText(value, startX, baseline, paint);
        if (!unit.isEmpty()) {
            paint.setTypeface(labelTypeface);
            paint.setTextSize(unitSize);
            paint.setColor(withAlpha(accentColor, dim ? 110 : 255));
            canvas.drawText(unit, startX + valueWidth + gap, baseline, paint);
        }
    }

    private void drawPageDots(Canvas canvas, float cx, int h, float s) {
        float y = h * 0.925f;
        float radius = s * 0.011f;
        float gap = s * 0.04f;
        float startX = cx - (PAGE_COUNT - 1) * gap / 2f;
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < PAGE_COUNT; i++) {
            paint.setColor(i == page ? accentColor : trackColor);
            canvas.drawCircle(startX + i * gap, y, radius, paint);
        }
    }

    private static String formatValue(ObdPid pid, float value) {
        switch (pid) {
            case VOLTAGE:
            case MAF:
                return String.format(Locale.FRANCE, "%.1f", value);
            default:
                return String.valueOf(Math.round(value));
        }
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }
}
