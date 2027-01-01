import android.graphics.Bitmap;
import android.graphics.Canvas;
import com.joeysretro.joey64.companion.PagePanel;
import com.joeysretro.joey64.companion.PageBanks;
import com.joeysretro.joey64.companion.LineMap;
import com.joeysretro.joey64.companion.MapLayer;
import com.joeysretro.joey64.companion.Course;
import com.joeysretro.joey64.companion.Survey;
import com.joeysretro.joey64.companion.HallSurvey;
import java.util.HashMap;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Loaded with test graphics isolated from the rest of the Android unit tests. */
public final class Measure {
    public static List<String> draw(String profile, String pictures, String frame) throws Exception {
        var spec = new JSONObject(profile);
        var shapes = new JSONObject(pictures);
        Canvas canvas = new Canvas();
        canvas.alongPanel = shapes.remove("@alongPanel") != null;
        // Full-bleed scenery extends past both sides of the narrow display.
        if (shapes.remove("@viewport") != null) canvas.clipToPage();
        // The badge and lettering on this title are black foreground masks.
        canvas.blackForeground = frame.equals("title") &&
            spec.getJSONArray("page").getJSONArray(0).getString(0).equals("pitWall");
        JSONArray layers = shapes.optJSONArray("@layers");
        if (layers != null) {
            shapes.remove("@layers");
            for (int i = 0; i < layers.length(); i++) {
                var edges = layers.getJSONArray(i);
                canvas.layers.add(new int[]{edges.getInt(0),edges.getInt(1)});
            }
        }
        var colors = shapes.optJSONObject("@cells");
        if (colors != null) {
            for (var key : colors.keySet()) canvas.cellColors.put(colors.getInt(key),key);
            shapes.remove("@cells");
        }
        var peaks = shapes.optJSONObject("@peaks");
        shapes.remove("@peaks");
        var images = new HashMap<String, Bitmap>();
        var courses = shapes.optJSONArray("@route");
        shapes.remove("@route");
        for (var key : shapes.keySet()) {
            JSONArray a = shapes.getJSONArray(key);
            int w = a.getInt(0), h = a.getInt(1);
            Bitmap b = new Bitmap(key, w, h);
            b.darkInk = spec.getJSONArray("page").getJSONArray(0).getString(0).equals("poolRoom")
                && key.matches("[0-9]+");
            if (a.length() == 2) b.fill(0,0,w,h);
            for (int i = 2; i < a.length(); i += 4) {
                b.fill(a.getInt(i),a.getInt(i+1),a.getInt(i+2),a.getInt(i+3));
            }
            images.put(key,b);
        }
        if (peaks != null) {
            for (String key : peaks.keySet()) {
                JSONArray columns = peaks.getJSONArray(key);
                int[] a = new int[columns.length()];
                for (int i=0; i<a.length; i++) a[i] = columns.getInt(i);
                images.get(key).setPeaks(a);
                int[] padded = new int[a.length+2];
                System.arraycopy(a,0,padded,1,a.length);
                images.get("@padded/"+key).setPeaks(padded);
            }
        }
        Bitmap.beginFrame(images);
        if (courses != null) {
            // Three connected points with unequal spacing exercise route fitting.
            var data = java.nio.ByteBuffer.allocate(20);
            data.asShortBuffer().put(new short[]{3, -20,0,60, 30,0,70, 100,0,50});
            var road = com.joeysretro.joey64.companion.RushNeon.INSTANCE.route(data,0);
            for (int i=0; i<courses.length(); i++) images.put("road"+courses.getInt(i),road);
        }
        if (images.containsKey("@lights")) images.get("board").setLights(images.get("@lights"));
        if (images.containsKey("@raisedApostrophe")) images.putIfAbsent("'",images.get("@raisedApostrophe"));
        if (frame.equals("title")) {
            for (var key : shapes.keySet()) {
                if (key.startsWith("@title/")) images.putIfAbsent(key.substring(7),images.get(key));
                else images.putIfAbsent("@title/"+key,images.get(key));
            }
            var logo = spec.getJSONObject("logo");
            if (layers != null && logo.has("resident") &&
                    "baseArmory".equals(logo.getJSONObject("resident").getString("layout"))) {
                // Populate the renderer's path cache without any display list data.
                images.put("@made/320x288",images.get("logo"));
                com.joeysretro.joey64.companion.BaseArmory.INSTANCE.compose(new Bitmap("empty",512,512));
            }
            PageBanks.INSTANCE.drawTitle(canvas, logo, images, images.get("logo"));
            if (!canvas.layers.isEmpty()) throw new AssertionError("Missing title layers");
        } else {
            // Substitute width-only glyphs for decoded cartridge words. Always
            // read positions, sizes and spacing from the production page.
            var words = spec.optJSONObject("measuredWords");
            if (words != null) {
                var page = spec.getJSONArray("page");
                for (int i = 0; i < page.length(); i++) {
                    var widget = page.getJSONArray(i);
                    if (widget.getString(0).equals("word")) {
                        String name = widget.getString(4);
                        if (spec.has("rosterOffsets")) {
                            String field = spec.getJSONObject("residentWords").getString(name);
                            String id = Integer.toString(new JSONObject(frame).getInt(field));
                            widget.put(4,words.getString(id));
                        } else {
                            widget.put(4,words.getString(name));
                        }
                        widget.put(0, "text");
                    }
                }
            }
            var values = new HashMap<String,Integer>();
            var row = new JSONObject(frame);
            for (var key : row.keySet()) values.put(key,row.getInt(key));
            var panel = new PagePanel(new android.content.Context(),spec,()->kotlin.Unit.INSTANCE);
            MapLayer map = null;
            var extents = spec.optJSONArray("courseBounds");
            if (extents != null) {
                // The straight route's extreme coordinates determine its fit.
                var data = java.nio.ByteBuffer.allocate(16);
                for (int i=0; i<4; i++) data.putFloat((float)extents.getDouble(i));
                var route = new JSONArray("[\"0\",2,8,0,4]");
                map = new Course(data,route,spec.getJSONArray("page").getJSONArray(1));
            }
            if (spec.has("hallArchive")) {
                // One stationary wall exercises the moving camera. Only the
                // rotating player marker is meant to stay on the page axis.
                map = new Survey(java.nio.ByteBuffer.allocate(8),
                    new HallSurvey.Level(1,new int[]{0,0},new boolean[]{true}));
            }
            var span = spec.optJSONArray("measuredLine");
            if (span != null) {
                // Only the outermost pen positions are needed to replay the
                // world-to-panel transform. Keep the actual map out of fixtures.
                var data = java.nio.ByteBuffer.allocate(24);
                for (int i=0; i<2; i++) data.putFloat(0).putFloat((float)span.getDouble(i)).putFloat(i);
                var layout = new JSONArray(spec.getJSONArray("lineMap").toString());
                layout.put(0,0).put(1,2);
                map = new LineMap(data,layout);
            }
            int[] board = null;
            if (spec.has("sparseBoard")) {
                // Opposite corners exercise the fit without storing an island.
                board = new int[1281];
                board[0] = values.get("left") << 24 | values.get("bottom") << 16;
                board[6] = values.get("right") << 24 | values.get("top") << 16;
                board[1] = board[7] = 4 << 16;
            }
            panel.present(values,images,map,board);
            if (images.containsKey("@made/48x56") &&
                    spec.getJSONArray("page").getJSONArray(0).getString(0).equals("lakeCast")) {
                // The opaque LCD always fills the frame, regardless of depth.
                var plane = PagePanel.class.getDeclaredField("lastPlane");
                plane.setAccessible(true);
                plane.set(panel,new int[1281]);
            }
            // A full opaque mask tracks the projected radar plane independently
            // of the moving blips or selected palette.
            if (images.containsKey("@plane")) {
                var field = PagePanel.class.getDeclaredField("minimap");
                field.setAccessible(true);
                field.set(panel,images.get("@plane"));
            }
            var draw = PagePanel.class.getDeclaredMethod("drawPage",Canvas.class);
            draw.setAccessible(true);
            draw.invoke(panel,canvas);
        }
        return canvas.trace;
    }
}
