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
import com.pitlane.model.DashboardConfig;
import com.pitlane.model.ObdPid;
import com.pitlane.model.TripComputer;
import com.pitlane.model.VehicleData;

import java.util.List;
import java.util.Locale;

/** Canvas dashboard: fixed gauge page, user-selected tile pages and trip totals. */
public class DashboardView extends View {
    public interface OnDashboardListener {
        void onDashboardTap();
    }

    private static final float RPM_MAX = 8000f;
    private static final float ARC_START = 135f;
    private static final float ARC_SWEEP = 270f;
    private static final float KMH_TO_MPH = 0.621371f;
    private static final float KM_TO_MILES = 0.621371f;
    private static final float LITERS_TO_GALLONS = 0.264172f;
    private static final float KPA_TO_PSI = 0.1450377f;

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
    private TripComputer trip = new TripComputer();
    private DashboardConfig config = DashboardConfig.defaults();
    private float rpmRedline = 6500f;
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

    public void setRedline(int rpm) {
        rpmRedline = Math.max(3000, Math.min(8000, rpm));
        invalidate();
    }

    public void setTrip(TripComputer trip) {
        this.trip = trip;
        invalidate();
    }

    public void setConfig(DashboardConfig config) {
        this.config = config == null ? DashboardConfig.defaults() : config;
        page = Math.min(page, this.config.getPageCount() - 1);
        updateContentDescription();
        invalidate();
    }

    public int getPage() {
        return page;
    }

    public void setPage(int newPage, boolean fromUser) {
        int clamped = Math.max(0, Math.min(config.getPageCount() - 1, newPage));
        if (clamped == page) {
            return;
        }
        page = clamped;
        updateContentDescription();
        invalidate();
        if (fromUser) {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            announceForAccessibility(pageTitle());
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

    private String pageTitle() {
        if (page == 0) {
            return getResources().getString(R.string.page_title_rpm);
        }
        if (config.isTripPage(page)) {
            return getResources().getString(R.string.page_title_trip);
        }
        return getResources().getString(R.string.page_title_tiles);
    }

    private void updateContentDescription() {
        int count = config.getPageCount();
        String pageText;
        if (page == 0) {
            pageText = getResources().getString(R.string.cd_page_rpm, page + 1, count);
        } else if (config.isTripPage(page)) {
            pageText = getResources().getString(R.string.cd_page_trip, page + 1, count);
        } else {
            pageText = getResources().getString(R.string.cd_page_tiles, page + 1, count);
        }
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
        } else if (config.isTripPage(page)) {
            drawTripPage(canvas, h, s, cx);
        } else {
            drawTilesPage(canvas, h, s, cx, config.tilesOnPage(page));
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

        float redFraction = rpmRedline / RPM_MAX;
        final float warnRpm = Math.max(1000f, rpmRedline - 1500f);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setColor(redlineColor);
        if (redFraction < 1f) {
            canvas.drawArc(arcRect, ARC_START + ARC_SWEEP * redFraction,
                    ARC_SWEEP * (1f - redFraction), false, paint);
        }

        float rpm = data.get(ObdPid.RPM);
        boolean rpmKnown = !Float.isNaN(rpm);
        if (rpmKnown) {
            float fraction = Math.max(0f, Math.min(1f, rpm / RPM_MAX));
            if (fraction > 0.003f) {
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(rpm >= rpmRedline ? dangerColor : rpm >= warnRpm ? warningColor : accentColor);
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

    private void drawTilesPage(Canvas canvas, int h, float s, float cx, List<ObdPid> tiles) {
        boolean dim = stale && !demo;
        float columnOffset = s * 0.205f;
        // Four rows between the status pill and the page dots; an odd last tile is centered.
        float firstRow = h * 0.255f;
        float rowGap = h * 0.17f;
        float maxWidth = s * 0.38f;
        for (int i = 0; i < tiles.size(); i++) {
            boolean alone = i == tiles.size() - 1 && tiles.size() % 2 == 1;
            float x = alone ? cx : cx + (i % 2 == 0 ? -columnOffset : columnOffset);
            float rowCy = firstRow + (i / 2) * rowGap;
            ObdPid pid = tiles.get(i);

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
            String valueText = Float.isNaN(value) ? "--" : formatValue(pid, displayValue(pid, value));
            String unit = Float.isNaN(value) ? "" : displayUnit(pid);
            drawValueWithUnit(canvas, x, rowCy + s * 0.048f, valueText, unit, maxWidth, s, dim);
        }
    }

    private void drawTripPage(Canvas canvas, int h, float s, float cx) {
        boolean dim = stale && !demo;
        float columnOffset = s * 0.205f;
        float firstRow = h * 0.34f;
        float rowGap = h * 0.26f;
        float maxWidth = s * 0.38f;
        float distanceKm = trip.getDistanceKm();
        float fuelL = trip.getFuelLiters();
        float consumption = trip.getConsumptionLPer100Km();

        float distance = unitMph ? distanceKm * KM_TO_MILES : distanceKm;
        String distanceUnit = getResources().getString(unitMph ? R.string.unit_miles : R.string.unit_km);
        String average;
        String consumptionUnit;
        if (Float.isNaN(consumption)) {
            average = "--";
            consumptionUnit = "";
        } else if (unitMph) {
            average = String.format(Locale.FRANCE, "%.1f", 235.214f / consumption);
            consumptionUnit = getResources().getString(R.string.unit_mpg);
        } else {
            average = String.format(Locale.FRANCE, "%.1f", consumption);
            consumptionUnit = getResources().getString(R.string.unit_l_per_100km);
        }
        float fuel = unitMph ? fuelL * LITERS_TO_GALLONS : fuelL;
        String fuelUnit = getResources().getString(unitMph ? R.string.unit_gallon : R.string.unit_liter);

        String[] labels = {
                getResources().getString(R.string.trip_distance),
                getResources().getString(R.string.trip_fuel),
                getResources().getString(R.string.trip_average),
                getResources().getString(R.string.trip_duration)
        };
        String[] values = {
                String.format(Locale.FRANCE, "%.2f", distance),
                String.format(Locale.FRANCE, "%.2f", fuel),
                average,
                formatDuration(trip.getElapsedMs())
        };
        String[] units = {distanceUnit, fuelUnit, consumptionUnit, ""};

        for (int i = 0; i < labels.length; i++) {
            float x = cx + (i % 2 == 0 ? -columnOffset : columnOffset);
            float rowCy = firstRow + (i / 2) * rowGap;
            paint.setTypeface(labelTypeface);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(s * 0.04f);
            paint.setColor(secondaryColor);
            float labelWidth = paint.measureText(labels[i]);
            if (labelWidth > maxWidth) {
                paint.setTextSize(paint.getTextSize() * maxWidth / labelWidth);
            }
            canvas.drawText(labels[i], x, rowCy - s * 0.05f, paint);
            drawValueWithUnit(canvas, x, rowCy + s * 0.048f, values[i], units[i], maxWidth, s, dim);
        }
    }

    private static String formatDuration(long elapsedMs) {
        long totalSeconds = Math.max(0, elapsedMs / 1000L);
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0) {
            return String.format(Locale.FRANCE, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.FRANCE, "%02d:%02d", minutes, seconds);
    }

    private float displayValue(ObdPid pid, float value) {
        if (unitMph) {
            switch (pid) {
                case COOLANT:
                case INTAKE_TEMP:
                case OIL_TEMP:
                    return value * 9f / 5f + 32f;
                case MAP:
                    return value * KPA_TO_PSI;
                default:
                    break;
            }
        }
        return value;
    }

    private String displayUnit(ObdPid pid) {
        if (unitMph) {
            switch (pid) {
                case COOLANT:
                case INTAKE_TEMP:
                case OIL_TEMP:
                    return getResources().getString(R.string.unit_fahrenheit);
                case MAP:
                    return getResources().getString(R.string.unit_psi);
                default:
                    break;
            }
        }
        return pid.getUnit();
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
        int pageCount = config.getPageCount();
        float y = h * 0.925f;
        float radius = s * 0.011f;
        float gap = s * 0.04f;
        float startX = cx - (pageCount - 1) * gap / 2f;
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < pageCount; i++) {
            paint.setColor(i == page ? accentColor : trackColor);
            canvas.drawCircle(startX + i * gap, y, radius, paint);
        }
    }

    private String formatValue(ObdPid pid, float value) {
        switch (pid) {
            case VOLTAGE:
            case MAF:
            case FUEL_TRIM_SHORT:
            case FUEL_TRIM_LONG:
            case TIMING_ADVANCE:
                return String.format(Locale.FRANCE, "%.1f", value);
            case MAP:
                return unitMph ? String.format(Locale.FRANCE, "%.1f", value) : String.valueOf(Math.round(value));
            default:
                return String.valueOf(Math.round(value));
        }
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }
}
