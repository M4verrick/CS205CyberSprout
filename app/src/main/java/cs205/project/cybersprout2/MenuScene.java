package cs205.project.cybersprout2;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;

import cs205.project.cybersprout2.logic.PlantGame;
import cs205.project.cybersprout2.logic.PlantGame.Weather;

/** The menu's backdrop: the game's own night skyline and a full-grown plant, painted once. */
public final class MenuScene extends View {
    /** The middle of the night: darkest sky, most stars, the moon at its highest. */
    private static final double NIGHT = PlantGame.DAY_LENGTH * 0.8;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect dst = new Rect();
    private Bitmap scene;
    private int ceiling;
    private int floor;

    public MenuScene(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    /** The free space for the plant, in this view's pixels: below the title, above the buttons. */
    void setSpace(int top, int bottom) {
        if (top == ceiling && bottom == floor) return;
        ceiling = top;
        floor = bottom;
        paintScene();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        paintScene();
    }

    private void paintScene() {
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;
        if (scene != null) scene.recycle();
        // The sky is soft, so like the game it is painted at half size and scaled up.
        Bitmap sky = Bitmap.createBitmap(Math.max(1, w / 2), Math.max(1, h / 2), Bitmap.Config.ARGB_8888);
        new SkyPainter(getResources(), sky.getWidth(), sky.getHeight()).paint(new Canvas(sky), NIGHT, Weather.CLEAR);
        scene = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(scene);
        // The painters size every picture in pixels themselves; stop the canvas rescaling them.
        c.setDensity(Bitmap.DENSITY_NONE);
        dst.set(0, 0, w, h);
        c.drawBitmap(sky, null, dst, paint);
        sky.recycle();
        int ground = floor > 0 ? Math.min(floor, h) : h;
        // The painter makes the full bloom 40% of the height it is given; give it a height that
        // fits the bloom and its planter between the title and the buttons.
        float planter = 48 * getResources().getDisplayMetrics().density;
        int sized = (int) Math.min(ground, Math.max(1, (ground - ceiling - planter) / 0.4f));
        WorldPainter painter = new WorldPainter(getResources());
        painter.resize(w, sized, 0);
        painter.drawPlant(c, PlantGame.STAGES - 1, false, ground);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (scene != null) c.drawBitmap(scene, 0, 0, paint);
    }
}
