package android.widget;

import android.content.Context;
import android.view.View;

/** A page is a FrameLayout so its picture shader can lie over it. Measuring draws the page itself only. */
public class FrameLayout extends View {
    public FrameLayout(Context context) { super(context); }
    public void setWillNotDraw(boolean on) {}
    public boolean isHardwareAccelerated() { return false; }
    public void addView(View child, int width, int height) {}
    public void removeView(View child) {}
    protected void onAttachedToWindow() {}
    protected void onDetachedFromWindow() {}
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {}
}
