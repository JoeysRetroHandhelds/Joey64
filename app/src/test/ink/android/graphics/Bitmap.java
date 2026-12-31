package android.graphics;

/**
 * ROM-free test mask. A sample specifies the first and last opaque columns
 * for a source tile. Never retain the picture, its colors, or a glyph outline.
 */
public final class Bitmap {
    public enum Config { ARGB_8888 }

    // Reuse measured extents when the renderer assembles an atlas at draw time.
    // The isolated test loader renders one frame at a time.
    private static java.util.Map<String,Bitmap> generated = java.util.Map.of();
    private static String source;
    private static int variant;

    public static void beginFrame(java.util.Map<String,Bitmap> masks) {
        generated = masks;
        variant = 0;
        source = null;
    }

    public static Bitmap createBitmap(int[] colors, int w, int h, Config config) {
        // Cropped letters and badges can share dimensions but have different ink.
        Bitmap crop = generated.get("@from/" + source);
        source = null;
        if (crop != null && crop.width == w && crop.height == h) return crop;
        String key = "@made/" + w + "x" + h;
        // The same seven-segment source produces ten distinct lamp masks.
        if (generated.containsKey(key + "/" + variant)) key += "/" + variant++;
        return java.util.Objects.requireNonNull(generated.get(key), key);
    }

    public static Bitmap createBitmap(int w, int h, Config config) {
        return new Bitmap("@made/" + w + "x" + h,w,h);
    }

    public void setPixels(int[] colors, int offset, int stride, int x, int y, int w, int h) {
        for (int j=0; j<h; j++) for (int i=0; i<w; i++) {
            pixels.set((y+j)*width+x+i,(colors[offset+j*stride+i] >>> 24) >= 128);
        }
    }

    final String key;
    private final int width;
    private final int height;
    private final java.util.BitSet pixels = new java.util.BitSet();

    public Bitmap(String key, int width, int height) {
        this.key = key;
        this.width = width;
        this.height = height;
    }

    public int getWidth() { return width; }
    public int getHeight() { return height; }
    Bitmap lights;
    public boolean darkInk;
    // One horizontal projection for the two scoreboard inks. The tinted
    // numbers use coverage alone, regular ones use premultiplied intensity.
    private int[] peaks;
    public void setPeaks(int[] columns) {
        if (columns.length != width) throw new IllegalArgumentException(key);
        peaks = columns;
    }
    private double level(int x, boolean tinted) {
        if (x < 0 || x >= width) return 0;
        return (peaks[x] >>> 8) * (tinted ? 1 : (peaks[x] & 255)/255.0);
    }
    boolean filtered(double x, boolean tinted) {
        int i = (int)Math.floor(x);
        double t = x-i;
        return level(i,tinted)*(1-t)+level(i+1,tinted)*t >= 128;
    }
    boolean hasPeaks() { return peaks != null; }

    public int getPixel(int x, int y) {
        if (peaks != null) return peaks[x] << 16;
        if (lights != null && lights.getPixel(x,y) != 0) return 0xffffff00;
        return pixels.get(y * width + x) ? (darkInk ? 0xff000000 : -1) : 0;
    }

    public void setLights(Bitmap mask) { lights = mask; }

    public void getPixels(int[] dst, int offset, int stride, int x, int y, int w, int h) {
        String slice = key + "/" + x + "/" + y;
        source = generated.containsKey("@from/" + slice) ? slice : key;
        // DirtTrack stores millimetre coordinates in three columns. Rebuild
        // only a line across the course bounds to measure its projection.
        if (key.startsWith("sp2/") && width == 3 && height == 2) {
            String[] limits = key.split("/");
            for (int i=0; i<2; i++) {
                dst[offset+i*stride] = Integer.parseInt(limits[1+2*i]);
                dst[offset+i*stride+1] = Integer.parseInt(limits[2+2*i]);
                dst[offset+i*stride+2] = 1-i;
            }
            return;
        }
        for (int row = 0; row < h; row++) {
            for (int col = 0; col < w; col++) {
                dst[offset + row * stride + col] = getPixel(x + col,y + row);
            }
        }
    }

    public void fill(int left, int top, int right, int bottom) {
        if (left < 0 || top < 0 || right > width || bottom > height) {
            throw new IllegalArgumentException(key);
        }
        for (int y = top; y < bottom; y++) pixels.set(y*width + left, y*width + right);
    }

    boolean visible(int x, int top, int bottom) {
        for (int y = top; y < bottom; y++) if (getPixel(x, y) != 0) return true;
        return false;
    }
}
