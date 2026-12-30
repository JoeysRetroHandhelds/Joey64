package android.graphics;

/** Clipping outlines and decorative strokes don't contribute label ink. */
public class Path {
    public void moveTo(float x, float y) {}
    public void lineTo(float x, float y) {}
    public void quadTo(float cx, float cy, float x, float y) {}
    public void cubicTo(float ax, float ay, float bx, float by, float x, float y) {}
    public void close() {}
}
