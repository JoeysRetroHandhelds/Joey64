package android.graphics;

public class PorterDuffColorFilter extends ColorFilter {
    final boolean shadow;
    public PorterDuffColorFilter(int color, PorterDuff.Mode mode) {
        shadow = (color & 0xffffff) == 0;
    }
}
