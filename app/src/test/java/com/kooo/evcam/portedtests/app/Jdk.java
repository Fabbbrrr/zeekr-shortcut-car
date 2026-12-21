package com.kooo.evcam.companion;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Reflective bridge to the JDK-only APIs a few ported tests call: {@code sun.misc.Unsafe}, {@code java.lang.management},
 * {@code java.awt} and {@code javax.imageio}. The source project compiled its tests with javac and the JDK on the class
 * path; the Android unit-test compile uses android.jar as the boot class path, which hides those packages. Reflection
 * reaches the same classes at run time on the test JVM, so every assertion stays exactly as the source wrote it.
 */
public final class Jdk {
    private Jdk() {
    }

    /** Reads a PNG with {@code javax.imageio.ImageIO}; null when the file is missing. */

    /** A bare instance with no constructor run (the source's {@code sun.misc.Unsafe.allocateInstance}). */
    static <T> T allocate(Class<T> type) {
        try {
            Field f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
            f.setAccessible(true);
            Object unsafe = f.get(null);
            Method m = unsafe.getClass().getMethod("allocateInstance", Class.class);
            return type.cast(m.invoke(unsafe, type));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final Object THREAD_BEAN;
    private static final Method THREAD_ALLOCATED;

    static {
        Object bean = null;
        Method m = null;
        try {
            bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null);
            Class<?> sun = Class.forName("com.sun.management.ThreadMXBean");
            if (sun.isInstance(bean) && (Boolean) sun.getMethod("isThreadAllocatedMemorySupported").invoke(bean)) {
                m = sun.getMethod("getThreadAllocatedBytes", long.class);
            }
        } catch (ReflectiveOperationException e) {
            bean = null;
            m = null;
        }
        THREAD_BEAN = bean;
        THREAD_ALLOCATED = m;
        // one warm-up call: the first invoke loads classes and is not part of any measurement
        if (m != null) {
            allocatedBytes();
        }
    }

    /** Bytes this thread has allocated so far, or -1 where the JVM does not say. */
    static long allocatedBytes() {
        if (THREAD_ALLOCATED == null) {
            return -1;
        }
        try {
            return (Long) THREAD_ALLOCATED.invoke(THREAD_BEAN, Thread.currentThread().getId());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** {@code java.awt.Color.RGBtoHSB(r, g, b, null)}. */
    static float[] rgbToHsb(int r, int g, int b) {
        try {
            Class<?> c = Class.forName("java.awt.Color");
            return (float[]) c.getMethod("RGBtoHSB", int.class, int.class, int.class, float[].class)
                    .invoke(null, r, g, b, null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Width in pixels of {@code text} drawn with the JDK's sans-serif bold font at {@code size} px. */
    static double textWidth(String text, float size) {
        try {
            Class<?> fontClass = Class.forName("java.awt.Font");
            Object font = fontClass.getConstructor(String.class, int.class, int.class)
                    .newInstance("SansSerif", 1, Math.round(size));
            Class<?> ctxClass = Class.forName("java.awt.font.FontRenderContext");
            Object ctx = ctxClass.getConstructor(Class.forName("java.awt.geom.AffineTransform"), boolean.class, boolean.class)
                    .newInstance(null, true, true);
            Object bounds = fontClass.getMethod("getStringBounds", String.class, ctxClass).invoke(font, text, ctx);
            return (Double) bounds.getClass().getMethod("getWidth").invoke(bounds);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Reads a PNG with {@code javax.imageio.ImageIO}; null when the file is missing. */
    static Object readPng(File file) {
        if (!file.isFile()) {
            return null;
        }
        try {
            Class<?> io = Class.forName("javax.imageio.ImageIO");
            return io.getMethod("read", File.class).invoke(null, file);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static int pngWidth(Object image) {
        return (Integer) call(image, "getWidth");
    }

    static int pngHeight(Object image) {
        return (Integer) call(image, "getHeight");
    }

    static int pngRgb(Object image, int x, int y) {
        return (Integer) call(image, "getRGB", new Class<?>[] {int.class, int.class}, x, y);
    }

    /** Runs javac the way {@code ToolProvider.getSystemJavaCompiler().run(in, out, err, args)} does; -1 when no compiler. */
    public static int javac(java.io.OutputStream err, String... args) {
        try {
            Object compiler = Class.forName("javax.tools.ToolProvider").getMethod("getSystemJavaCompiler").invoke(null);
            if (compiler == null) {
                return -1;
            }
            return (Integer) Class.forName("javax.tools.JavaCompiler")
                    .getMethod("run", java.io.InputStream.class, java.io.OutputStream.class, java.io.OutputStream.class, String[].class)
                    .invoke(compiler, null, null, err, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object call(Object target, String name, Class<?>[] types, Object... args) {
        try {
            return target.getClass().getMethod(name, types).invoke(target, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object call(Object target, String name) {
        return call(target, name, new Class<?>[0]);
    }
}
