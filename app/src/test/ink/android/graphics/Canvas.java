package android.graphics;

import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Independent horizontal mask rasterizer. All positions are in display
 * pixels, with a right-exclusive bound. Decoration is not part of the ink. */
public final class Canvas {
    private final ArrayDeque<AffineTransform> stack = new ArrayDeque<>();
    private final ArrayDeque<double[]> clips = new ArrayDeque<>();
    private double[] clip = {Double.NEGATIVE_INFINITY,Double.POSITIVE_INFINITY};
    public void clipToPage() { clip = new double[]{0,1240}; }
    private AffineTransform matrix = new AffineTransform();
    public final List<String> trace = new ArrayList<>();
    public boolean blackForeground;
    public boolean alongPanel;

    public int save() {
        stack.push(new AffineTransform(matrix));
        clips.push(clip);
        return stack.size();
    }
    public void restore() { matrix = stack.pop(); clip = clips.pop(); }
    public int saveLayer(RectF box, Paint paint) { return save(); }
    public void restoreToCount(int count) {
        if (count < 1 || count > stack.size()) throw new IllegalArgumentException();
        while (stack.size() >= count) restore();
    }
    public void translate(float x, float y) { matrix.translate(x,y); }
    public void scale(float x, float y) { matrix.scale(x,y); }
    public void rotate(float degrees) { matrix.rotate(Math.toRadians(degrees)); }
    public void rotate(float degrees, float x, float y) { matrix.rotate(Math.toRadians(degrees),x,y); }
    public void skew(float x, float y) { matrix.shear(x,y); }
    public boolean clipPath(Path path) {
        // Clip the horizontal projection of a circular title window.
        if (path.round && matrix.getShearX() == 0) {
            double a = matrix.getTranslateX()+path.minX*matrix.getScaleX();
            double b = matrix.getTranslateX()+path.maxX*matrix.getScaleX();
            clip = new double[]{Math.max(clip[0],Math.min(a,b)),Math.min(clip[1],Math.max(a,b))};
        }
        return clip[0] < clip[1];
    }
    public void scale(float x, float y, float cx, float cy) {
        translate(cx,cy);
        scale(x,y);
        translate(-cx,-cy);
    }
    public Rect getClipBounds() { return new Rect(0,0,1240,1080); }
    public int getWidth() { return 1240; }
    public int getHeight() { return 1080; }
    public boolean clipRect(float l, float t, float r, float b) { return l<r && t<b; }

    public void drawBitmap(Bitmap image, Matrix projection, Paint paint) {
        // The twelve clock rim pieces have opaque corners. The outer edges
        // of their perspective projections are straight between the corners.
        float[] corners = projection.quad.clone();
        for (int y : new int[]{0,image.getHeight()-1}) for (int x : new int[]{0,image.getWidth()-1}) {
            if (image.getPixel(x,y)==0) throw new AssertionError("Transparent rim on "+image.key);
        }
        matrix.transform(corners,0,corners,0,4);
        float left = Float.POSITIVE_INFINITY, right = Float.NEGATIVE_INFINITY;
        for (int i=0; i<8; i+=2) {
            left = Math.min(left,corners[i]);
            right = Math.max(right,corners[i]);
        }
        trace.add(image.key+" "+Math.round(left)+" "+Math.round(right));
    }

    public void drawBitmap(Bitmap image, Rect src, RectF dst, Paint paint) {
        if (image.lights != null) drawBitmap(image.lights,src,dst,paint);
        if (paint != null && (paint.alpha == 0 ||
            !blackForeground && paint.filter instanceof PorterDuffColorFilter tint && tint.shadow)) return;
        if (src == null) src = new Rect(0,0,image.getWidth(),image.getHeight());
        if (src.width() <= 0 || src.height() <= 0 || dst.width() <= 0) return;
        if (alongPanel && Math.abs(matrix.getShearX()) > 1e-9) {
            // Measure a row along the tilted board's own horizontal axis.
            // Retain page translation and scale while undoing just the tilt.
            save();
            rotate((float)-Math.toDegrees(Math.atan2(matrix.getShearY(),matrix.getScaleX())));
            drawBitmap(image,src,dst,paint);
            restore();
            return;
        }
        if (Math.abs(matrix.getShearX()) > 1e-9) {
            // Project each visible column of the tilted photograph, including
            // the translation from rotating around the paper's center.
            double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
            for (int col = src.left; col < src.right; col++) {
                int first = src.top, last = src.bottom;
                while (first < last && image.getPixel(col,first) == 0) first++;
                if (first == last) continue;
                while (image.getPixel(col,last-1) == 0) last--;
                double dy = (dst.bottom-dst.top) / src.height();
                double top = dst.top + (first-src.top)*dy;
                double bottom = dst.top + (last-src.top)*dy;
                double step = dst.width() / src.width();
                double l = dst.left + step * (col-src.left);
                double[] corners = {l,top,l+step,top,l,bottom,l+step,bottom};
                matrix.transform(corners,0,corners,0,4);
                for (int i=0; i<8; i+=2) {
                    min = Math.min(min,corners[i]);
                    max = Math.max(max,corners[i]);
                }
            }
            if (min < max) trace.add(image.key + " " + Math.round(min) + " " + Math.round(max));
            return;
        }
        double x0 = matrix.getTranslateX() + dst.left*matrix.getScaleX();
        double x1 = matrix.getTranslateX() + dst.right*matrix.getScaleX();
        int left = Integer.MAX_VALUE, right = Integer.MIN_VALUE;
        // Sample the destination pixel centers. Do not call production PageInk
        // or infer a center from the destination rectangle.
        int last = -1;
        boolean visible = false;
        for (int x = (int)Math.floor(Math.min(x0,x1)); x < Math.max(x0,x1); x++) {
            if (x+.5 < clip[0] || x+.5 >= clip[1]) continue;
            double u = (x + .5 - x0) / (x1 - x0);
            if (u < 0 || u >= 1) continue;
            int column = src.left + (int)(u * src.width());
            if (column != last) {
                last = column;
                visible = image.visible(column, src.top, src.bottom);
            }
            if (image.hasPeaks()) {
                visible = image.filtered(src.left + u*src.width() - .5, paint.filter != null);
            }
            if (visible) {
                left = Math.min(left, x);
                right = x + 1;
            }
        }
        if (left < right) {
            double[] center = {(dst.left+dst.right)/2.0, (dst.top+dst.bottom)/2.0};
            matrix.transform(center,0,center,0,1);
            trace.add(image.key + " " + left + " " + right + " " + Math.round(center[1]));
        }
    }

    public void drawBitmap(Bitmap image, float x, float y, Paint paint) {
        drawBitmap(image, null, new RectF(x,y,x+image.getWidth(),y+image.getHeight()),paint);
    }

    public void drawText(String s, float x, float y, Paint paint) {
        int height = (int)(paint.textSize*2 + 8);
        BufferedImage mask = new BufferedImage(1240,height,BufferedImage.TYPE_BYTE_GRAY);
        var g = mask.createGraphics();
        try {
            g.setFont(paint.font());
            g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
                java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.drawString(s,x,height*2/3f);
        } finally {
            g.dispose();
        }
        int first = 1240, last = 0;
        var raster = mask.getRaster();
        for (int i = 0; i < 1240; i++) for (int j = 0; j < height; j++) {
            if (raster.getSample(i,j,0) >= 128) {
                first = Math.min(first, i);
                last = i+1;
                break;
            }
        }
        if (last > first) trace.add("text " + first + " " + last);
    }

    public void drawColor(int color) {}
    public void drawPoints(float[] points, Paint paint) {}
    public void drawPoints(float[] points, int start, int count, Paint paint) {}
    public void drawPaint(Paint paint) {}
    public void drawRect(RectF box, Paint paint) {
        drawRect(box.left,box.top,box.right,box.bottom,paint);
    }
    public void drawRect(Rect box, Paint paint) {
        // Measure the primary tile. Reflected sky only extends the backdrop.
        if (paint.shader instanceof BitmapShader fill) {
            Matrix m = fill.transform;
            drawBitmap(fill.image,null,new RectF(m.tx,m.ty,
                m.tx+m.sx*fill.image.getWidth(),m.ty+m.sy*fill.image.getHeight()),paint);
        } else drawRect(box.left,box.top,box.right,box.bottom,paint);
    }
    public void drawLine(float x, float y, float u, float v, Paint paint) {}
    // Vertex lists stay in the cartridge. Replay only the horizontal limits
    // of each projected title layer through its actual canvas transform.
    public final java.util.Queue<int[]> layers = new java.util.ArrayDeque<>();
    public void drawPath(Path path, Paint paint) {
        if (!layers.isEmpty()) {
            int[] bounds = layers.remove();
            double[] corners = {bounds[0],0,bounds[1],0};
            matrix.transform(corners,0,corners,0,2);
            trace.add("layer " + Math.round(Math.min(corners[0],corners[2])) + " " +
                    Math.round(Math.max(corners[0],corners[2])));
            return;
        }
        if ("map".equals(cellColors.get(paint.color)) && !path.vertices.isEmpty()) {
            double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
            for (var point : path.vertices) {
                double[] dest = new double[2];
                matrix.transform(point,0,dest,0,1);
                left = Math.min(left,dest[0]);
                right = Math.max(right,dest[0]);
            }
            double radius = paint.getStrokeWidth()/2;
            trace.add("map " + Math.round(left-radius) + " " + Math.round(right+radius));
        } else if (path.minX < path.maxX && "field".equals(cellColors.get(paint.color))) {
            drawRect(path.minX,0,path.maxX,1,paint);
        }
    }
    public void drawArc(RectF box, float start, float sweep, boolean center, Paint paint) {}
    public void drawArc(float l, float t, float r, float b, float start, float sweep,
                        boolean center, Paint paint) {}
    public boolean clipRect(int l, int t, int r, int b) { return clipRect((float)l,t,r,b); }
    // Some cartridge letters are drawn one cell at a time. A fresh paint
    // color starts a new run even if the letters share the previous tint.
    private Paint cellPaint;
    private int run;
    private int cellIndex;
    private long cellLeft, cellRight;
    public final java.util.Map<Integer,String> cellColors = new java.util.HashMap<>();
    public void drawRect(float l, float t, float r, float b, Paint p) {
        String name = cellColors.get(p.color);
        if (name == null || p.alpha == 0 || r <= l || b <= t) return;
        double[] corners = {l,t,r,t,l,b,r,b};
        matrix.transform(corners,0,corners,0,4);
        long left = Math.round(Math.min(Math.min(corners[0],corners[2]),Math.min(corners[4],corners[6])));
        long right = Math.round(Math.max(Math.max(corners[0],corners[2]),Math.max(corners[4],corners[6])));
        if (right <= left) return;
        if (p != cellPaint || run != p.run) {
            cellPaint = p;
            run = p.run;
            cellIndex = trace.size();
            cellLeft = left;
            cellRight = right;
            trace.add("");
        }
        cellLeft = Math.min(cellLeft,left);
        cellRight = Math.max(cellRight,right);
        trace.set(cellIndex, name + " " + cellLeft + " " + cellRight);
    }
    public void drawRoundRect(float l, float t, float r, float b, float rx, float ry, Paint p) {}
    public void drawCircle(float x, float y, float radius, Paint p) {
        if (p.shader == null && "symbol".equals(cellColors.get(p.color))) {
            drawRect(x-radius,y-radius,x+radius,y+radius,p);
        }
    }
    public void drawOval(float l, float t, float r, float b, Paint p) {}
    public void drawOval(RectF rect, Paint p) {}
    public void drawARGB(int a, int r, int g, int b) {}
}
