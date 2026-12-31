package android.graphics;

public class Paint {
    public enum Style { FILL, STROKE, FILL_AND_STROKE }
    public enum Join { ROUND }
    public enum Cap { ROUND, SQUARE }
    public void setStrokeCap(Cap cap) {}
    int alpha = 255;
    float textSize;
    ColorFilter filter;
    public Paint() {}
    public Paint(int flags) {}
    public void setFilterBitmap(boolean b) {}
    public Xfermode setXfermode(Xfermode mode) { return mode; }
    int color;
    int run;
    public void setColor(int color) { this.color = color; run++; }
    public int getColor() { return color; }
    Shader shader;
    public Shader setShader(Shader shader) { return this.shader = shader; }
    private Style style = Style.FILL;
    public void setStyle(Style style) { this.style = style; }
    public Style getStyle() { return style; }
    public void setStrokeJoin(Join join) {}
    private float strokeWidth;
    public void setStrokeWidth(float w) { strokeWidth = w; }
    public float getStrokeWidth() { return strokeWidth; }
    public void setAlpha(int value) { alpha = value; }
    public ColorFilter setColorFilter(ColorFilter value) { return filter = value; }
    private Typeface family;
    public Typeface setTypeface(Typeface typeface) { return family = typeface; }
    public void setShadowLayer(float radius, float x, float y, int color) {}
    public void clearShadowLayer() {}
    public void setTextSize(float value) { textSize = value; }
    java.awt.Font font() {
        String name = family == Typeface.MONOSPACE ? "Monospaced" : "SansSerif";
        return new java.awt.Font(name, java.awt.Font.BOLD, Math.round(textSize));
    }
    public void getTextBounds(String text, int start, int end, Rect out) {
        var context = new java.awt.font.FontRenderContext(null, true, false);
        var glyphs = font().createGlyphVector(context, text.substring(start, end));
        var b = glyphs.getPixelBounds(context, 0, 0);
        out.set(b.x, b.y, b.x + b.width, b.y + b.height);
    }
    public void setAntiAlias(boolean enabled) {}
}
