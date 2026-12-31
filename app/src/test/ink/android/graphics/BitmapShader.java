package android.graphics;

public class BitmapShader extends Shader {
    final Bitmap image;
    Matrix transform = new Matrix();
    public BitmapShader(Bitmap bitmap, TileMode x, TileMode y) { image=bitmap; }
    public void setLocalMatrix(Matrix matrix) { transform=matrix; }
}
