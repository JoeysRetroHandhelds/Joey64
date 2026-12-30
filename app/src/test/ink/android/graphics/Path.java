package android.graphics;

/** Clipping outlines and decorative strokes don't contribute label ink. */
public class Path {
    public enum Direction { CW, CCW }
    public void rewind() {}
    public void reset() {}
    public void addCircle(float x, float y, float radius, Direction direction) {}
    public void moveTo(float x, float y) {}
    public void lineTo(float x, float y) {}
    public void quadTo(float cx, float cy, float x, float y) {}
    public void cubicTo(float ax, float ay, float bx, float by, float x, float y) {}
    public void close() {}
}
