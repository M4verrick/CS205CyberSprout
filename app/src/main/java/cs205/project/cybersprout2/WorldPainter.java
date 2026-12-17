package cs205.project.cybersprout2;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.TypedValue;

import java.util.Random;

import cs205.project.cybersprout2.logic.DoubleBuffer;
import cs205.project.cybersprout2.logic.PlantGame;
import cs205.project.cybersprout2.logic.PlantGame.Level;
import cs205.project.cybersprout2.logic.PlantGame.Snapshot;
import cs205.project.cybersprout2.logic.PlantGame.Weather;

/**
 * Draws one frame: sky, weather, clouds, the plant, the tools and the status panel.
 * The menu also uses it for its still garden.
 * Only the game thread uses this object, so its particles and paints need no locks.
 * Bitmaps are decoded and scaled once per screen size, never per frame.
 */
final class WorldPainter {
    private static final int MAX_PARTICLES = 240;
    private static final int RAIN = 140;
    private static final int WARN = 0xFFFFB74D;
    private static final int OK_TEXT = 0xFFA5D6A7;
    private static final int OK_FILL = 0xFF66BB6A;

    private final Resources res;
    private final float dp;
    private final float sp;
    private final Random random = new Random();
    private final String[] labels;

    private int w;
    private int h;
    private int topInset; // camera cutout or notch
    private final Bitmap[] plants = new Bitmap[PlantGame.STAGES];
    private final Bitmap[] clouds = new Bitmap[4];
    private final float[] cloudX = new float[4];
    private Bitmap can;
    private Bitmap box;
    private Bitmap waterIcon;
    private Bitmap nutrientIcon;
    private Bitmap droplet;

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint wiltPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint stormCloudPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Rect skyDst = new Rect();

    // Falling water drops and fertiliser grains: plain arrays, no allocation per frame.
    private final float[] px = new float[MAX_PARTICLES];
    private final float[] py = new float[MAX_PARTICLES];
    private final float[] pv = new float[MAX_PARTICLES];
    private final boolean[] isWater = new boolean[MAX_PARTICLES];
    private int particles = 0;
    private final float[] rainX = new float[RAIN];
    private final float[] rainY = new float[RAIN];
    private float flash = 0;
    private float pulse = 0;
    private float spawnTimer = 0;
    private Weather lastWeather = Weather.CLEAR;

    WorldPainter(Resources res) {
        this.res = res;
        dp = res.getDisplayMetrics().density;
        sp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 1, res.getDisplayMetrics());
        labels = new String[]{res.getString(R.string.hud_water), res.getString(R.string.hud_nutrients)};
        ColorMatrix grey = new ColorMatrix();
        grey.setSaturation(0.3f);
        wiltPaint.setColorFilter(new ColorMatrixColorFilter(grey));
        ColorMatrix dark = new ColorMatrix();
        dark.setScale(0.55f, 0.58f, 0.65f, 1f);
        stormCloudPaint.setColorFilter(new ColorMatrixColorFilter(dark));
        text.setColor(Color.WHITE);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        small.setColor(Color.WHITE);
        small.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        ring.setStyle(Paint.Style.STROKE);
        halo.setShader(new RadialGradient(0, 0, 1, Color.argb(56, 220, 255, 235),
                Color.argb(0, 220, 255, 235), Shader.TileMode.CLAMP));
    }

    /** Scale every picture for this screen size. Called before the game thread starts. */
    void resize(int width, int height, int topInset) {
        w = width;
        h = height;
        this.topInset = topInset;
        // One factor for all seven pictures, so the plant grows evenly; the full bloom
        // (336 px tall in the file) fills about 40% of the screen height.
        int[] plantIds = {R.drawable.plant0, R.drawable.plant1, R.drawable.plant2, R.drawable.plant3,
                R.drawable.plant4, R.drawable.plant5, R.drawable.plant6};
        float plantScale = Math.min(h * 0.40f, w * 0.75f) / 336f;
        for (int i = 0; i < plants.length; i++) {
            Bitmap src = decode(plantIds[i]);
            plants[i] = scale(src, src.getWidth() * plantScale);
        }
        int[] cloudIds = {R.drawable.cloud1, R.drawable.cloud2, R.drawable.cloud3, R.drawable.cloud4};
        for (int i = 0; i < 4; i++) {
            clouds[i] = scale(decode(cloudIds[i]), w * 0.24f);
            cloudX[i] = w * i / 4f;
        }
        can = rotate(scale(decode(R.drawable.wateringcan), Math.min(w, h) * 0.28f), -45);
        box = rotate(scale(decode(R.drawable.fertilizerbox), Math.min(w, h) * 0.2f), 45);
        int icon = Math.round(24 * dp);
        waterIcon = scale(decode(R.drawable.saturation_icon), icon);
        nutrientIcon = scale(decode(R.drawable.nutrition_icon), icon);
        droplet = scale(decode(R.drawable.waterdroplet), 7 * dp);
        for (int i = 0; i < RAIN; i++) {
            rainX[i] = random.nextFloat() * w;
            rainY[i] = random.nextFloat() * h;
        }
        particles = 0;
        text.setTextSize(17 * sp);
        small.setTextSize(14 * sp);
    }

    // Status panel geometry. The pause button in activity_game.xml sits at MARGIN + PAD (20 dp).
    private static final float MARGIN_DP = 12;
    private static final float PAD_DP = 8;
    private static final float TOP_ROW_DP = 48;
    private static final float ROW_DP = 40;

    private float panelTop() {
        return topInset + MARGIN_DP * dp;
    }

    private float panelHeight() {
        return (PAD_DP + TOP_ROW_DP + 2 * ROW_DP + PAD_DP + 2) * dp;
    }

    /** Bottom of the status panel, measured from below the camera cutout, so views can sit under it. */
    int panelBottom() {
        return Math.round(panelTop() - topInset + panelHeight());
    }

    private Bitmap decode(int id) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false; // use the file's real pixels; we scale once ourselves
        return BitmapFactory.decodeResource(res, id, o);
    }

    private static Bitmap scale(Bitmap src, float width) {
        int wi = Math.max(1, Math.round(width));
        int he = Math.max(1, Math.round(wi * src.getHeight() / (float) src.getWidth()));
        Bitmap out = Bitmap.createScaledBitmap(src, wi, he, true);
        if (out != src) src.recycle();
        return out;
    }

    private static Bitmap rotate(Bitmap src, float degrees) {
        Matrix m = new Matrix();
        m.postRotate(degrees);
        Bitmap out = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
        if (out != src) src.recycle();
        return out;
    }

    /**
     * One game frame. coachStep is the first-game lesson in progress (0 none, 1 water,
     * 2 feed, 3 the ideal band); it decides which part of the screen pulses.
     */
    void draw(Canvas c, Snapshot s, float dt, GameView.Tools tools, DoubleBuffer<Bitmap> sky, int coachStep) {
        skyDst.set(0, 0, w, h);
        sky.withFront(b -> c.drawBitmap(b, null, skyDst, bitmapPaint));
        boolean playing = s.result == PlantGame.Result.PLAYING;
        if (!playing) {
            // The end screen is a still garden: nothing left hanging in the air.
            particles = 0;
            flash = 0;
            drawClouds(c, s.weather, 0);
            drawPlant(c, s.stage, s.result == PlantGame.Result.LOST, h - 18 * dp);
            return;
        }
        pulse += dt;
        drawWeather(c, s, dt);
        drawClouds(c, s.weather, dt);
        float groundY = drawPlant(c, s.stage, !s.healthy, h - 18 * dp);
        drawTools(c, dt, tools, groundY);
        if (coachStep == 1 || coachStep == 2) drawTouchTarget(c, coachStep == 1);
        drawPanel(c, s, coachStep == 3);
        if (flash > 0) {
            c.drawColor(Color.argb((int) (170 * flash), 255, 255, 255));
            flash = Math.max(0, flash - dt * 3);
        }
    }

    private void drawWeather(Canvas c, Snapshot s, float dt) {
        if (s.weather == Weather.STORM && lastWeather != Weather.STORM) flash = 1;
        lastWeather = s.weather;
        if (s.weather == Weather.HEAT_WAVE) {
            c.drawColor(Color.argb(45, 255, 120, 30));
            // heat haze: soft bands drifting upwards
            fill.setColor(Color.argb(28, 255, 230, 180));
            for (int i = 0; i < 6; i++) {
                float y = (float) ((h * (i / 6.0) - s.time * 40 * dp) % h + h) % h;
                c.drawRect(0, y, w, y + 6 * dp, fill);
            }
        } else if (s.weather == Weather.STORM) {
            c.drawColor(Color.argb(70, 10, 20, 40));
            if (random.nextFloat() < dt * 0.25f) flash = 0.8f;
            fill.setColor(Color.argb(150, 200, 220, 255));
            fill.setStrokeWidth(1.5f * dp);
            float fall = 1400 * dp / 2.6f * dt;
            for (int i = 0; i < RAIN; i++) {
                rainY[i] += fall;
                rainX[i] -= fall * 0.25f;
                if (rainY[i] > h) {
                    rainY[i] -= h;
                    rainX[i] = random.nextFloat() * w * 1.2f;
                }
                c.drawLine(rainX[i], rainY[i], rainX[i] - 4 * dp, rainY[i] + 16 * dp, fill);
            }
        }
    }

    void drawClouds(Canvas c, Weather weather, float dt) {
        float[] speed = {0.03f, -0.025f, 0.02f, -0.015f};
        float[] height = {0.10f, 0.16f, 0.23f, 0.30f};
        float boost = weather == Weather.STORM ? 4 : 1;
        for (int i = 0; i < 4; i++) {
            Bitmap b = clouds[i];
            cloudX[i] += speed[i] * w * boost * dt;
            if (cloudX[i] > w) cloudX[i] = -b.getWidth();
            if (cloudX[i] < -b.getWidth()) cloudX[i] = w;
            c.drawBitmap(b, cloudX[i], h * height[i], weather == Weather.STORM ? stormCloudPaint : bitmapPaint);
        }
    }

    /** Draws the floating planter with its base at floorY, and the plant. Returns the soil line (y). */
    float drawPlant(Canvas c, int stage, boolean wilting, float floorY) {
        float padH = 26 * dp;
        float padW = Math.max(plants[PlantGame.STAGES - 1].getWidth() * 1.3f, Math.min(w, h) * 0.38f);
        float padTop = floorY - padH;
        Bitmap plant = plants[stage];
        float x = (w - plant.getWidth()) / 2f;
        float y = padTop - plant.getHeight() + 6 * dp;

        // A soft lamp glow keeps the leaves readable against the towers, day or night.
        float r = plants[PlantGame.STAGES - 1].getHeight() * 0.7f;
        c.save();
        c.translate(w / 2f, padTop - plant.getHeight() * 0.45f);
        c.scale(r, r);
        c.drawCircle(0, 0, 1, halo);
        c.restore();

        rect.set((w - padW) / 2, padTop, (w + padW) / 2, padTop + padH);
        fill.setColor(Color.argb(90, 77, 208, 225));
        c.drawOval(rect.left - 10 * dp, rect.bottom - 6 * dp, rect.right + 10 * dp, rect.bottom + 14 * dp, fill);
        fill.setColor(Color.parseColor("#263445"));
        c.drawRoundRect(rect, 10 * dp, 10 * dp, fill);
        fill.setColor(Color.parseColor("#4DD0E1"));
        c.drawRect(rect.left + 10 * dp, padTop, rect.right - 10 * dp, padTop + 3 * dp, fill);

        if (!wilting) {
            c.drawBitmap(plant, x, y, bitmapPaint);
        } else {
            // A wilting plant droops and loses its colour (the panel also says "Wilting").
            c.save();
            c.rotate(-5, w / 2f, padTop);
            c.drawBitmap(plant, x, y, wiltPaint);
            c.restore();
        }
        return padTop;
    }

    private void drawTools(Canvas c, float dt, GameView.Tools t, float groundY) {
        spawnTimer += dt;
        boolean spawn = spawnTimer >= 0.05f;
        if (spawn) spawnTimer = 0;
        if (t.water) {
            float left = t.waterX - can.getWidth() * 0.95f;
            float top = t.waterY - can.getHeight() * 1.05f;
            c.drawBitmap(can, left, top, bitmapPaint);
            if (spawn) addParticle(left + can.getWidth() * 0.1f, top + can.getHeight() * 0.62f, true);
        }
        if (t.feed) {
            float left = t.feedX - box.getWidth() * 0.1f;
            float top = t.feedY - box.getHeight() * 1.05f;
            c.drawBitmap(box, left, top, bitmapPaint);
            if (spawn) addParticle(left + box.getWidth() * 0.82f, top + box.getHeight() * 0.7f, false);
        }
        float gravity = 1800 * dp / 2.6f;
        fill.setColor(Color.parseColor("#7B4A2A"));
        for (int i = particles - 1; i >= 0; i--) {
            pv[i] += gravity * dt;
            py[i] += pv[i] * dt;
            if (py[i] > groundY) {
                particles--; // remove by moving the last particle into this slot
                px[i] = px[particles];
                py[i] = py[particles];
                pv[i] = pv[particles];
                isWater[i] = isWater[particles];
                continue;
            }
            if (isWater[i]) {
                c.drawBitmap(droplet, px[i], py[i], bitmapPaint);
            } else {
                c.drawCircle(px[i], py[i], 3.5f * dp, fill);
            }
        }
    }

    private void addParticle(float x, float y, boolean water) {
        for (int k = 0; k < 3 && particles < MAX_PARTICLES; k++) {
            px[particles] = x + (random.nextFloat() - 0.5f) * 24 * dp;
            py[particles] = y;
            pv[particles] = random.nextFloat() * 120 * dp / 2.6f;
            isWater[particles] = water;
            particles++;
        }
    }

    /** First game: a ripple where to hold, on the right half for water or the left for fertiliser. */
    private void drawTouchTarget(Canvas c, boolean right) {
        float x = right ? w * 0.75f : w * 0.25f;
        float y = h * 0.62f;
        float wave = (pulse % 1.4f) / 1.4f;
        ring.setStrokeWidth(3 * dp);
        ring.setColor(Color.argb((int) (220 * (1 - wave)), 255, 255, 255));
        c.drawCircle(x, y, (22 + 40 * wave) * dp, ring);
        fill.setColor(Color.argb(150, 255, 255, 255));
        c.drawCircle(x, y, 14 * dp, fill);
    }

    /** Status panel: pause slot, stage, growth and score on top; water and nutrients below. */
    private void drawPanel(Canvas c, Snapshot s, boolean showBand) {
        float pad = PAD_DP * dp;
        float left = MARGIN_DP * dp;
        float top = panelTop();
        float width = Math.min(w - 2 * left, 440 * dp);
        rect.set(left, top, left + width, top + panelHeight());
        fill.setColor(Color.argb(205, 12, 22, 38));
        c.drawRoundRect(rect, 16 * dp, 16 * dp, fill);

        // Top row: the pause button (a real view) sits in the first 48 dp.
        float tx = left + pad + 48 * dp + 10 * dp;
        float right = left + width - pad - 4 * dp;
        float line1 = top + pad + 20 * dp;
        text.setTextAlign(Paint.Align.LEFT);
        c.drawText(res.getString(R.string.hud_stage, s.stage + 1, PlantGame.STAGES), tx, line1, text);
        text.setTextAlign(Paint.Align.RIGHT);
        c.drawText(res.getString(R.string.hud_score, s.score), right, line1, text);

        String state;
        if (!s.healthy) state = "! " + res.getString(R.string.hud_wilting);
        else state = res.getString(s.day ? R.string.hud_growing : R.string.hud_growing_night);
        small.setTextAlign(Paint.Align.RIGHT);
        small.setColor(s.healthy ? OK_TEXT : WARN);
        c.drawText(state, right, line1 + 21 * dp, small);
        small.setColor(Color.WHITE);
        float barRight = right - small.measureText(state) - 10 * dp;
        drawBar(c, tx, barRight, line1 + 10 * dp, s.growth, !s.healthy, false, false);

        float y = top + pad + TOP_ROW_DP * dp;
        drawRow(c, waterIcon, labels[0], s.water, left + pad, y, width - 2 * pad, showBand);
        drawRow(c, nutrientIcon, labels[1], s.nutrients, left + pad, y + ROW_DP * dp, width - 2 * pad, showBand);
    }

    private void drawRow(Canvas c, Bitmap icon, String label, double value, float x, float y,
                         float width, boolean highlightBand) {
        Level level = PlantGame.level(value);
        boolean warn = level != Level.OK;
        float baseline = y + 16 * dp;
        c.drawBitmap(icon, x + 12 * dp, y + 18 * dp - icon.getHeight() / 2f, bitmapPaint);
        float tx = x + 48 * dp + 10 * dp;
        small.setTextAlign(Paint.Align.LEFT);
        small.setColor(Color.WHITE);
        c.drawText(label + "  " + PlantGame.displayPercent(value) + "%", tx, baseline, small);
        // Status words carry the meaning; colour only repeats it.
        small.setTextAlign(Paint.Align.RIGHT);
        small.setColor(warn ? WARN : OK_TEXT);
        String status = res.getString(level == Level.LOW ? R.string.hud_low
                : level == Level.HIGH ? R.string.hud_high : R.string.hud_ok);
        c.drawText((warn ? "! " : "") + status, x + width - 4 * dp, baseline, small);
        small.setColor(Color.WHITE);
        drawBar(c, tx, x + width - 4 * dp, y + 24 * dp, value, warn, true, highlightBand);
    }

    /** A bar from left to right: track, then the fill, then the ideal-band marks on top. */
    private void drawBar(Canvas c, float left, float right, float top, double value, boolean warn,
                         boolean band, boolean highlightBand) {
        float barH = 8 * dp;
        float span = right - left;
        rect.set(left, top, right, top + barH);
        fill.setColor(Color.argb(70, 255, 255, 255));
        c.drawRoundRect(rect, barH / 2, barH / 2, fill);
        float a = left + span * (float) (PlantGame.IDEAL_LOW / 100);
        float b = left + span * (float) (PlantGame.IDEAL_HIGH / 100);
        if (band) {
            fill.setColor(Color.argb(highlightBand ? (int) (90 + 80 * Math.abs(Math.sin(pulse * 4))) : 60, 165, 214, 167));
            c.drawRect(a, top, b, top + barH, fill);
        }
        float filled = fillWidth(span, value);
        if (filled > 0) {
            rect.set(left, top, left + filled, top + barH);
            float radius = Math.min(barH, filled) / 2;
            fill.setColor(warn ? WARN : OK_FILL);
            c.drawRoundRect(rect, radius, radius, fill);
        }
        if (band) {
            fill.setColor(Color.WHITE);
            c.drawRect(a - dp, top - 3 * dp, a + dp, top + barH + 3 * dp, fill);
            c.drawRect(b - dp, top - 3 * dp, b + dp, top + barH + 3 * dp, fill);
        }
    }

    /** Width of a bar's fill for a 0..100 value; nothing at all at zero. */
    static float fillWidth(float span, double value) {
        return span * (float) Math.max(0, Math.min(1, value / 100));
    }
}
