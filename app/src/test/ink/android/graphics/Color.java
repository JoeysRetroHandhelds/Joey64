package android.graphics;

public class Color {
    public static int alpha(int color) { return color >>> 24; }
    public static int red(int color) { return (color >>> 16) & 255; }
    public static int rgb(int r, int g, int b) { return 0xff000000 | r<<16 | g<<8 | b; }
    public static int parseColor(String s) { return (int)Long.parseLong(s.substring(1), 16); }
    public static int argb(int a, int r, int g, int b) { return a<<24 | r<<16 | g<<8 | b; }
}
