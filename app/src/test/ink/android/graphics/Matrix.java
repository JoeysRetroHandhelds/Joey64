package android.graphics;

public class Matrix {
    float sx=1, sy=1, tx, ty;
    public void setScale(float x, float y) { sx=x; sy=y; tx=ty=0; }
    public boolean postTranslate(float x, float y) { tx+=x; ty+=y; return true; }

    float[] quad;
    public boolean setPolyToPoly(float[] src, int a, float[] dst, int b, int count) {
        if (count != 4 || src[a] != 0 || src[a+1] != 0) throw new AssertionError();
        quad = java.util.Arrays.copyOfRange(dst,b,b+8);
        return true;
    }
}
