package android.graphics;

public class Matrix {
    float sx=1, sy=1, tx, ty;
    public void setScale(float x, float y) { sx=x; sy=y; tx=ty=0; }
    public boolean postTranslate(float x, float y) { tx+=x; ty+=y; return true; }
}
