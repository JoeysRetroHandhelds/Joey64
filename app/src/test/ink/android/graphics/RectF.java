package android.graphics;

public class RectF {
    public float left, top, right, bottom;
    public RectF() {}
    public RectF(float l, float t, float r, float b) { set(l, t, r, b); }
    public RectF(RectF b) { this(b.left, b.top, b.right, b.bottom); }
    public void set(float l, float t, float r, float b) { left=l; top=t; right=r; bottom=b; }
    public float width() { return right-left; }
    public float height() { return bottom-top; }
    public void offset(float x, float y) { left+=x; right+=x; top+=y; bottom+=y; }
    public void inset(float x, float y) { left+=x; right-=x; top+=y; bottom-=y; }
}
