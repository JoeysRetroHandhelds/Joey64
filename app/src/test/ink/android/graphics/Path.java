package android.graphics;

/** Clipping outlines and decorative strokes don't contribute label ink. */
public class Path {
    public enum FillType { EVEN_ODD }
    public void setFillType(FillType type) {}
    public enum Direction { CW, CCW }
    float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
    public void rewind() { reset(); }
    boolean round;
    final java.util.List<float[]> vertices = new java.util.ArrayList<>();
    public void reset() {
        minX = Float.POSITIVE_INFINITY;
        maxX = Float.NEGATIVE_INFINITY;
        round = false;
        vertices.clear();
    }
    public void addCircle(float x, float y, float radius, Direction direction) {
        round = true;
        moveTo(x-radius,y);
        moveTo(x+radius,y);
    }
    public void moveTo(float x, float y) {
        vertices.add(new float[]{x,y});
        minX = Math.min(minX,x);
        maxX = Math.max(maxX,x);
    }
    public void lineTo(float x, float y) { moveTo(x,y); }
    public void rLineTo(float dx, float dy) {
        float[] last = vertices.isEmpty() ? new float[2] : vertices.get(vertices.size()-1);
        lineTo(last[0]+dx,last[1]+dy);
    }
    public void quadTo(float cx, float cy, float x, float y) {}
    public void cubicTo(float ax, float ay, float bx, float by, float x, float y) {}
    public void close() {}
}
