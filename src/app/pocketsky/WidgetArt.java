// Changelog
// 0.8.0: new. Night-mountain background for both widgets.
package app.pocketsky;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * Drawn in code at the widget's real size, so the scenery follows the
 * rounded corners and the trees keep their shape at any width.
 */
final class WidgetArt {
    private WidgetArt() {}

    // x, y pairs as fractions of the widget width and height.
    private static final float[] FAR_HILLS = {
            0f, .72f, .14f, .80f, .28f, .88f, .45f, .80f, .60f, .86f,
            .76f, .80f, .93f, .57f, 1f, .66f};
    private static final float[] PEAK = {
            .76f, .82f, .93f, .55f, .955f, .55f, 1f, .66f, 1f, .82f};
    private static final float[] SNOW = {
            .885f, .62f, .93f, .555f, .955f, .555f, .995f, .655f,
            .965f, .64f, .945f, .66f, .92f, .63f};
    private static final float[] NEAR_HILLS = {
            0f, .80f, .16f, .71f, .34f, .90f, .52f, .86f, .70f, .93f,
            .86f, .84f, 1f, .88f};
    // x as a fraction of width, base y of height, tree height of widget height.
    private static final float[] TREES = {
            .012f, .90f, .24f, .030f, .91f, .30f, .050f, .93f, .22f, .068f, .94f, .25f,
            .090f, .96f, .17f, .112f, .95f, .21f, .135f, .98f, .15f, .160f, 1f, .13f,
            .190f, 1.01f, .11f, .810f, 1.01f, .11f, .840f, 1f, .13f, .868f, .99f, .12f,
            .895f, .97f, .16f, .920f, .96f, .19f, .945f, .93f, .22f, .968f, .92f, .29f,
            .990f, .90f, .23f};

    static Bitmap background(int w, int h, float density) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        float radius = Math.min(28 * density, h / 2f);
        Path frame = new Path();
        frame.addRoundRect(new RectF(0, 0, w, h), radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(frame);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, 0, h,
                0xFF0F1F3D, 0xFF213D66, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);

        paint.setColor(0x407A9CCB);
        cloud(canvas, paint, .09f * w, .58f * h, .15f * h);
        cloud(canvas, paint, .90f * w, .38f * h, .13f * h);

        paint.setColor(0xFF233F68);
        ridge(canvas, paint, FAR_HILLS, w, h);
        paint.setColor(0xFF2C4A76);
        shape(canvas, paint, PEAK, w, h);
        paint.setColor(0xFF85A5CF);
        shape(canvas, paint, SNOW, w, h);
        paint.setColor(0xFF182F52);
        ridge(canvas, paint, NEAR_HILLS, w, h);

        paint.setColor(0xFF0C1C36);
        for (int i = 0; i < TREES.length; i += 3) {
            tree(canvas, paint, TREES[i] * w, TREES[i + 1] * h, TREES[i + 2] * .75f * h);
        }
        canvas.drawRect(0, .96f * h, w, h, paint);
        canvas.restore();

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density);
        paint.setColor(0xFF3C5A8A);
        float inset = density / 2f;
        canvas.drawRoundRect(new RectF(inset, inset, w - inset, h - inset),
                radius - inset, radius - inset, paint);
        return bmp;
    }

    private static void shape(Canvas canvas, Paint paint, float[] p, int w, int h) {
        Path path = new Path();
        path.moveTo(p[0] * w, p[1] * h);
        for (int i = 2; i < p.length; i += 2) path.lineTo(p[i] * w, p[i + 1] * h);
        path.close();
        canvas.drawPath(path, paint);
    }

    /** A skyline closed along the bottom edge. */
    private static void ridge(Canvas canvas, Paint paint, float[] p, int w, int h) {
        Path path = new Path();
        path.moveTo(0, h);
        for (int i = 0; i < p.length; i += 2) path.lineTo(p[i] * w, p[i + 1] * h);
        path.lineTo(w, h);
        path.close();
        canvas.drawPath(path, paint);
    }

    private static void cloud(Canvas canvas, Paint paint, float x, float y, float r) {
        Path path = new Path();
        path.addRoundRect(new RectF(x - 2.6f * r, y - .35f * r, x + 2.6f * r, y + .35f * r),
                .35f * r, .35f * r, Path.Direction.CW);
        path.addCircle(x - .6f * r, y - .35f * r, .8f * r, Path.Direction.CW);
        path.addCircle(x + .7f * r, y - .25f * r, .55f * r, Path.Direction.CW);
        canvas.drawPath(path, paint);
    }

    /** Three stacked triangles. */
    private static void tree(Canvas canvas, Paint paint, float x, float base, float size) {
        for (int tier = 0; tier < 3; tier++) {
            float bottom = base - tier * size * .26f;
            float half = size * (.26f - tier * .06f);
            Path path = new Path();
            path.moveTo(x - half, bottom);
            path.lineTo(x, bottom - size * .48f);
            path.lineTo(x + half, bottom);
            path.close();
            canvas.drawPath(path, paint);
        }
        canvas.drawRect(x - size * .04f, base, x + size * .04f, base + size * .3f, paint);
    }
}
