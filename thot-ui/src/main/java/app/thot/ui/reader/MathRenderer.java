package app.thot.ui.reader;

import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Renders LaTeX formulas with JLaTeXMath and converts them to JavaFX images.
 *
 * <p>The JLaTeXMath rasterizer is AWT/Swing-based. The calls are reflective so the
 * class can still load and run on Gluon mobile JREs that omit java.desktop: math is
 * then shown as readable LaTeX source instead of crashing the reader. Desktop
 * builds use the native JLaTeXMath typesetting path.</p>
 *
 * <p>The names are Base64-encoded on purpose. GraalVM's static analysis folds
 * constant {@code Class.forName} arguments, which made the Android native image
 * include AWT and require JNI libraries (fontmanager, javajpeg, lcms) that do
 * not exist in the static Android JDK. Decoding at runtime keeps those classes
 * reachable only on desktop, where the jars and java.desktop are present.</p>
 */
final class MathRenderer {

    private static final String JLATEXMATH_PACKAGE =
            "b3JnLnNjaWxhYi5mb3JnZS5qbGF0ZXhtYXRoLg==";
    private static final String AWT_PACKAGE = "amF2YS5hd3Qu";
    private static final String AWT_IMAGE_PACKAGE = "amF2YS5hd3QuaW1hZ2Uu";
    private static final int CACHE_LIMIT = 160;
    private static final Map<String, WritableImage> CACHE = new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, WritableImage> eldest) {
            return size() > CACHE_LIMIT;
        }
    };

    private static volatile boolean unavailable;

    private MathRenderer() {}

    static Node render(String latex, boolean display, boolean dark, double baseSize) {
        String expression = latex == null ? "" : latex.strip();
        if (expression.isEmpty()) return new Label();
        if (!unavailable) {
            try {
                float size = (float) (display ? baseSize + 2 : baseSize);
                String key = (display ? "D:" : "I:") + size + ":" + dark + ":" + expression;
                WritableImage image = CACHE.get(key);
                if (image == null) {
                    image = rasterize(expression, display, size, dark);
                    CACHE.put(key, image);
                }
                ImageView view = new ImageView(image);
                view.setPreserveRatio(true);
                view.setSmooth(true);
                view.getStyleClass().add(display ? "reader-math-block" : "reader-math-inline");
                return view;
            } catch (LinkageError | ClassNotFoundException error) {
                unavailable = true;
            } catch (Throwable error) {
                // Invalid LaTeX or a rasterizer failure: show the source for this formula.
            }
        }
        Label fallback = new Label((display ? "$$" + expression + "$$" : "$" + expression + "$"));
        fallback.getStyleClass().add("reader-missing");
        return fallback;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static WritableImage rasterize(String latex, boolean display, float size, boolean dark)
            throws Exception {
        Class<?> constantsClass = classNamed(JLATEXMATH_PACKAGE, "TeXConstants");
        Class<?> formulaClass = classNamed(JLATEXMATH_PACKAGE, "TeXFormula");
        Class<?> iconClass = classNamed(JLATEXMATH_PACKAGE, "TeXIcon");

        Constructor<?> constructor = formulaClass.getConstructor(String.class);
        Object formula = constructor.newInstance(latex);
        int style = constantsClass.getField(display ? "STYLE_DISPLAY" : "STYLE_TEXT").getInt(null);
        Method createIcon = formulaClass.getMethod("createTeXIcon", int.class, float.class);
        Object icon = createIcon.invoke(formula, style, size);
        int width = Math.max(1, (int) iconClass.getMethod("getIconWidth").invoke(icon));
        int height = Math.max(1, (int) iconClass.getMethod("getIconHeight").invoke(icon));

        // java.awt.image.BufferedImage.TYPE_INT_ARGB == 2.
        Class<?> imageClass = classNamed(AWT_IMAGE_PACKAGE, "BufferedImage");
        Object buffered = imageClass.getConstructor(int.class, int.class, int.class)
                .newInstance(width, height, 2);
        Object graphics = imageClass.getMethod("createGraphics").invoke(buffered);
        try {
            Class<?> componentClass = classNamed(AWT_PACKAGE, "Component");
            Class<?> graphicsClass = classNamed(AWT_PACKAGE, "Graphics");
            Method paint = iconClass.getMethod("paintIcon", componentClass, graphicsClass,
                    int.class, int.class);
            paint.invoke(icon, null, graphics, 0, 0);
        } finally {
            graphics.getClass().getMethod("dispose").invoke(graphics);
        }

        int[] argb = new int[width * height];
        imageClass.getMethod("getRGB", int.class, int.class, int.class, int.class,
                int[].class, int.class, int.class).invoke(buffered, 0, 0, width, height, argb, 0, width);
        int ink = dark ? 0xE8E8E8 : 0x141414;
        for (int i = 0; i < argb.length; i++) {
            int alpha = argb[i] >>> 24;
            argb[i] = alpha == 0 ? 0 : (alpha << 24) | ink;
        }

        WritableImage result = new WritableImage(width, height);
        PixelWriter writer = result.getPixelWriter();
        writer.setPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), argb, 0, width);
        return result;
    }

    private static Class<?> classNamed(String encodedPackage, String simpleName)
            throws ClassNotFoundException {
        String packageName = new String(Base64.getDecoder().decode(encodedPackage),
                StandardCharsets.UTF_8);
        return Class.forName(packageName + simpleName);
    }
}
