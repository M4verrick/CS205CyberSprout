package cs205.project.cybersprout2;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.util.Random;

import cs205.project.cybersprout2.logic.PlantGame;
import cs205.project.cybersprout2.logic.PlantGame.Weather;

/**
 * Paints the sky, sun or moon, stars and the 2100 skyline of vertical-garden towers.
 * Used by the sky thread for the game and once by the menu for its backdrop.
 */
final class SkyPainter {
    // The team's sky colours from 2024, with a deep blue night instead of pure black.
    private static final int SUNRISE = Color.parseColor("#FFDAB9");
    private static final int DAY = Color.parseColor("#87CEEB");
    private static final int SUNSET = Color.parseColor("#663399");
    private static final int NIGHT = Color.parseColor("#0B1026");
    private static final int HEAT = Color.parseColor("#FF8A3D");
    private static final int STORM = Color.parseColor("#3A4450");

    private final int w;
    private final int h;
    private final Bitmap sun;
    private final Bitmap moon;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] starX = new float[90];
    private final float[] starY = new float[90];
    private final float[] towerX = new float[9];
    private final float[] towerW = new float[9];
    private final float[] towerH = new float[9];
    private final float[] towerHaze = new float[9]; // extra fade for towers behind the plant
    private final Path canopy = new Path();

    SkyPainter(Resources res, int w, int h) {
        this.w = w;
        this.h = h;
        int size = Math.max(8, w / 7);
        sun = scaled(res, R.drawable.sun, size);
        moon = scaled(res, R.drawable.moon, size * 3 / 4);
        Random r = new Random(2100); // the same skyline every game
        for (int i = 0; i < starX.length; i++) {
            starX[i] = r.nextFloat() * w;
            starY[i] = r.nextFloat() * h * 0.6f;
        }
        for (int i = 0; i < towerX.length; i++) {
            towerW[i] = w * (0.08f + r.nextFloat() * 0.05f);
            towerX[i] = w * (i + 0.5f) / towerX.length - towerW[i] / 2 + (r.nextFloat() - 0.5f) * w * 0.05f;
            towerH[i] = h * (0.22f + r.nextFloat() * 0.2f);
            // Towers behind the planter stay low, so the plant stands against open sky.
            float fromCentre = Math.abs(towerX[i] + towerW[i] / 2 - w / 2f) / w;
            if (fromCentre < 0.25f) {
                towerH[i] = h * (0.06f + fromCentre * 0.56f);
                towerHaze[i] = 1 - fromCentre * 4;
            }
        }
    }

    private static Bitmap scaled(Resources res, int id, int width) {
        Bitmap src = BitmapFactory.decodeResource(res, id);
        int height = Math.max(1, Math.round(width * src.getHeight() / (float) src.getWidth()));
        Bitmap out = Bitmap.createScaledBitmap(src, width, height, true);
        if (out != src) src.recycle();
        return out;
    }

    void paint(Canvas c, double time, Weather weather) {
        boolean day = PlantGame.isDay(time);
        double phase = PlantGame.dayPhase(time);
        int top = skyColour(day, phase);
        int horizon = blend(top, day ? Color.parseColor("#FFE7C2") : Color.parseColor("#2A1B4A"), 0.4f);
        if (weather == Weather.HEAT_WAVE) {
            top = blend(top, HEAT, 0.3f);
            horizon = blend(horizon, HEAT, 0.55f);
        } else if (weather == Weather.STORM) {
            top = blend(top, STORM, 0.65f);
            horizon = blend(horizon, STORM, 0.55f);
        }
        fill.setShader(new LinearGradient(0, 0, 0, h, top, horizon, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, fill);
        fill.setShader(null);

        float darkness = darkness(day, phase);
        if (darkness > 0) drawStars(c, darkness, time);
        drawSunOrMoon(c, day, phase, weather);
        drawSkyline(c, top, darkness);
    }

    /** The team's four-colour day cycle: sunrise, day, sunset, night, back to sunrise. */
    private static int skyColour(boolean day, double phase) {
        if (day) {
            float p = (float) (phase / 0.6);
            return p < 0.5f ? blend(SUNRISE, DAY, p * 2) : blend(DAY, SUNSET, (p - 0.5f) * 2);
        }
        float p = (float) ((phase - 0.6) / 0.4);
        return p < 0.5f ? blend(SUNSET, NIGHT, p * 2) : blend(NIGHT, SUNRISE, (p - 0.5f) * 2);
    }

    /** 0 in daylight, rising to 1 in the middle of the night. */
    private static float darkness(boolean day, double phase) {
        if (day) return 0;
        float p = (float) ((phase - 0.6) / 0.4);
        return (float) Math.sin(Math.PI * p);
    }

    private void drawStars(Canvas c, float darkness, double time) {
        paint.setColor(Color.WHITE);
        for (int i = 0; i < starX.length; i++) {
            float twinkle = 0.6f + 0.4f * (float) Math.sin(time * 2 + i);
            paint.setAlpha((int) (255 * darkness * twinkle));
            c.drawCircle(starX[i], starY[i], i % 7 == 0 ? 1.6f : 1f, paint);
        }
        paint.setAlpha(255);
    }

    private void drawSunOrMoon(Canvas c, boolean day, double phase, Weather weather) {
        float p = (float) (day ? phase / 0.6 : (phase - 0.6) / 0.4);
        Bitmap body = day ? sun : moon;
        float x = w * (0.08f + 0.84f * p);
        float y = h * 0.62f - (float) Math.sin(Math.PI * p) * h * 0.5f;
        if (day && weather == Weather.HEAT_WAVE) {
            float r = body.getWidth() * 1.6f;
            fill.setShader(new RadialGradient(x, y, r, Color.argb(150, 255, 170, 60),
                    Color.argb(0, 255, 140, 40), Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, fill);
            fill.setShader(null);
        }
        paint.setAlpha(weather == Weather.STORM ? 90 : 255);
        c.drawBitmap(body, x - body.getWidth() / 2f, y - body.getHeight() / 2f, paint);
        paint.setAlpha(255);
    }

    /**
     * Two layers of towers wrapped in garden terraces (far ones fade into the haze),
     * plus two Supertrees like the ones at Gardens by the Bay.
     */
    private void drawSkyline(Canvas c, int sky, float darkness) {
        int farBody = blend(blend(Color.parseColor("#6F86A0"), sky, 0.55f), Color.parseColor("#1C2645"), darkness);
        int nearBody = blend(blend(Color.parseColor("#465A73"), sky, 0.4f), Color.parseColor("#141B33"), darkness);
        drawSupertree(c, w * 0.18f, h * 0.34f, farBody, darkness);
        for (int i = 0; i < towerX.length; i += 2) drawTower(c, i, 1.0f, farBody, darkness, 0.65f);
        drawSupertree(c, w * 0.82f, h * 0.27f, nearBody, darkness);
        for (int i = 1; i < towerX.length; i += 2) drawTower(c, i, 0.7f, nearBody, darkness, 0.4f);
    }

    private void drawTower(Canvas c, int i, float heightScale, int body, float darkness, float haze) {
        float left = towerX[i];
        float right = left + towerW[i];
        float roof = h - towerH[i] * heightScale;
        paint.setColor(body);
        c.drawRect(left, roof, right, h, paint);
        // glass bands between the terraces: pale by day, lit windows at night
        int glass = blend(Color.argb(60, 210, 240, 255), Color.argb(170, 120, 230, 255), darkness);
        // Green terraces fade towards the tower colour behind the plant, so leaves stand out.
        int hedge = blend(blend(Color.parseColor("#4CAF50"), body, Math.max(haze, towerHaze[i])),
                Color.parseColor("#1E4A2C"), darkness * 0.7f);
        float gap = h * 0.04f;
        float r = h * 0.007f;
        for (float y = roof + gap * 0.5f; y < h; y += gap) {
            paint.setColor(glass);
            c.drawRect(left + r, y + r * 1.5f, right - r, y + gap - r * 1.5f, paint);
            paint.setColor(hedge);
            c.drawRect(left - r * 0.6f, y - r * 0.4f, right + r * 0.6f, y + r * 0.5f, paint);
            for (float x = left; x <= right; x += r * 1.6f) c.drawCircle(x, y - r * 0.3f, r, paint);
        }
        paint.setColor(hedge);
        for (float x = left; x <= right; x += r * 1.6f) c.drawCircle(x, roof, r * 1.4f, paint);
    }

    private void drawSupertree(Canvas c, float x, float height, int body, float darkness) {
        float top = h - height;
        float half = w * 0.07f;
        paint.setColor(blend(body, Color.parseColor("#6D4C8C"), 0.35f));
        c.drawRect(x - w * 0.012f, top, x + w * 0.012f, h, paint);
        canopy.reset();
        canopy.moveTo(x - half, top);
        canopy.lineTo(x + half, top);
        canopy.lineTo(x + w * 0.015f, top + height * 0.2f);
        canopy.lineTo(x - w * 0.015f, top + height * 0.2f);
        canopy.close();
        c.drawPath(canopy, paint);
        if (darkness > 0) {
            paint.setColor(Color.argb((int) (200 * darkness), 255, 90, 200));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f);
            c.drawPath(canopy, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    static int blend(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        return Color.argb(
                (int) (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }
}
