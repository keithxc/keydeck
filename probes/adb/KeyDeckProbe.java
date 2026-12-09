import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.media.Image;
import android.media.ImageReader;
import android.os.Binder;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.view.Surface;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Non-destructive uid=2000 (ADB / Shizuku-equivalent) capability probe for KeyDeck (v0.1.0).
 *
 * Modes:
 *   inspect  Read-only verification of WOC, TaskStackListener, MultiTaskingBinder, and display info.
 *   mode6    Live test of WINDOWING_MODE_MULTI_WINDOW (6) + setBounds(0, 0, W, splitY) using Settings,
 *            with guaranteed cleanup in finally.
 *   vd       Offscreen VirtualDisplay (non-secure TRUSTED) + DISPLAY_IME_POLICY_FALLBACK_DISPLAY probe,
 *            with guaranteed release in finally.
 */
public final class KeyDeckProbe {
    private static final int WINDOWING_MODE_FULLSCREEN = 1;
    private static final int WINDOWING_MODE_MULTI_WINDOW = 6;
    private static final int DISPLAY_IME_POLICY_FALLBACK_DISPLAY = 1;

    private static Object getService(String name, String stubClass) throws Exception {
        Class<?> smClass = Class.forName("android.os.ServiceManager");
        IBinder binder = (IBinder) smClass.getMethod("getService", String.class).invoke(null, name);
        return Class.forName(stubClass).getMethod("asInterface", IBinder.class).invoke(null, binder);
    }

    public static void main(String[] args) throws Exception {
        Looper.prepareMainLooper();
        String mode = args.length > 0 ? args[0] : "inspect";
        int splitY = args.length > 1 ? Integer.parseInt(args[1]) : 2120;

        Object atm = getService("activity_task", "android.app.IActivityTaskManager$Stub");
        Object wm = getService("window", "android.view.IWindowManager$Stub");
        Object dm = getService("display", "android.hardware.display.IDisplayManager$Stub");

        switch (mode) {
            case "inspect":
                runInspect(atm, wm, dm);
                break;
            case "mode6":
                runMode6Check(atm, wm, splitY);
                break;
            case "vd":
                runVirtualDisplayCheck(dm, wm, splitY);
                break;
            default:
                System.err.println("Unknown mode: " + mode + " (expected: inspect | mode6 | vd)");
                System.exit(2);
        }
    }

    private static void runInspect(Object atm, Object wm, Object dm) throws Exception {
        System.out.println("=== KeyDeck Capability Inspect (v0.1.0) ===");

        android.graphics.Point size = new android.graphics.Point();
        wm.getClass().getMethod("getInitialDisplaySize", int.class, android.graphics.Point.class)
            .invoke(wm, 0, size);
        int density = (Integer) wm.getClass().getMethod("getInitialDisplayDensity", int.class).invoke(wm, 0);
        int wmMode = (Integer) wm.getClass().getMethod("getWindowingMode", int.class).invoke(wm, 0);
        System.out.println("Display 0: " + size.x + "x" + size.y + " @" + density + "dpi windowingMode=" + wmMode);

        Object woc = atm.getClass().getMethod("getWindowOrganizerController").invoke(atm);
        System.out.println("WindowOrganizerController: " + (woc != null ? "AVAILABLE" : "NULL"));

        // Verify ITaskStackListener registration permission for uid=2000
        Class<?> iTslClass = Class.forName("android.app.ITaskStackListener");
        Class<?> tslStubClass = Class.forName("android.app.ITaskStackListener$Stub");
        Binder noopBinder = new Binder() {
            @Override
            protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
                return true;
            }
        };
        Object listener = tslStubClass.getMethod("asInterface", IBinder.class).invoke(null, noopBinder);
        Method register = atm.getClass().getMethod("registerTaskStackListener", iTslClass);
        Method unregister = atm.getClass().getMethod("unregisterTaskStackListener", iTslClass);
        register.invoke(atm, listener);
        unregister.invoke(atm, listener);
        System.out.println("ITaskStackListener: GRANTED (register + unregister OK)");

        // Optional Samsung One UI binder
        try {
            Object mtb = atm.getClass().getMethod("getMultiTaskingBinder").invoke(atm);
            System.out.println("Samsung IMultiTaskingBinder: " + (mtb != null ? "AVAILABLE" : "NULL"));
        } catch (Throwable t) {
            System.out.println("Samsung IMultiTaskingBinder: NOT_PRESENT (" + t.getClass().getSimpleName() + ")");
        }

        int[] displayIds = (int[]) dm.getClass().getMethod("getDisplayIds", boolean.class).invoke(dm, true);
        System.out.println("Active display count: " + (displayIds != null ? displayIds.length : 0));
    }

    private static void runMode6Check(Object atm, Object wm, int splitY) throws Exception {
        System.out.println("=== KeyDeck mode=6 Viewport Check (splitY=" + splitY + ") ===");
        android.graphics.Point size = new android.graphics.Point();
        wm.getClass().getMethod("getInitialDisplaySize", int.class, android.graphics.Point.class)
            .invoke(wm, 0, size);

        Object woc = atm.getClass().getMethod("getWindowOrganizerController").invoke(atm);
        Class<?> wctClass = Class.forName("android.window.WindowContainerTransaction");
        Class<?> tokenClass = Class.forName("android.window.WindowContainerToken");
        Method applyTx = woc.getClass().getMethod("applyTransaction", wctClass);
        Method setWmMode = wctClass.getMethod("setWindowingMode", tokenClass, int.class);
        Method setBounds = wctClass.getMethod("setBounds", tokenClass, Rect.class);

        int testTaskId = -1;
        try {
            Process start = Runtime.getRuntime().exec(new String[]{
                "am", "start", "--display", "0", "-n", "com.android.settings/.Settings"
            });
            start.waitFor();
            Thread.sleep(1200);

            List<?> tasks = (List<?>) atm.getClass()
                .getMethod("getAllRootTaskInfosOnDisplay", int.class).invoke(atm, 0);
            Object token = null;
            for (Object task : tasks) {
                if (task.toString().contains("com.android.settings")) {
                    testTaskId = task.getClass().getField("taskId").getInt(task);
                    token = task.getClass().getField("token").get(task);
                    break;
                }
            }
            if (testTaskId < 0 || token == null) {
                throw new IllegalStateException("Could not locate launched Settings task");
            }

            Rect target = new Rect(0, 0, size.x, splitY);
            Object wct = wctClass.getConstructor().newInstance();
            setWmMode.invoke(wct, token, WINDOWING_MODE_MULTI_WINDOW);
            setBounds.invoke(wct, token, target);
            applyTx.invoke(woc, wct);
            Thread.sleep(800);

            Rect actual = (Rect) atm.getClass().getMethod("getTaskBounds", int.class).invoke(atm, testTaskId);
            boolean matched = target.equals(actual);
            System.out.println("Target bounds: " + target + " | Actual bounds: " + actual + " | Match=" + matched);

            // Restore to fullscreen before removing task
            Object restore = wctClass.getConstructor().newInstance();
            setWmMode.invoke(restore, token, WINDOWING_MODE_FULLSCREEN);
            setBounds.invoke(restore, token, new Rect());
            applyTx.invoke(woc, restore);
        } finally {
            if (testTaskId > 0) {
                try {
                    atm.getClass().getMethod("removeTask", int.class).invoke(atm, testTaskId);
                    System.out.println("Removed probe Settings task " + testTaskId);
                } catch (Throwable t) {
                    t.printStackTrace(System.out);
                }
            }
        }
    }

    private static void runVirtualDisplayCheck(Object dm, Object wm, int splitY) throws Exception {
        System.out.println("=== KeyDeck VirtualDisplay Fallback Check (height=" + splitY + ") ===");
        android.graphics.Point size = new android.graphics.Point();
        wm.getClass().getMethod("getInitialDisplaySize", int.class, android.graphics.Point.class)
            .invoke(wm, 0, size);
        int density = (Integer) wm.getClass().getMethod("getInitialDisplayDensity", int.class).invoke(wm, 0);

        ImageReader reader = ImageReader.newInstance(size.x, splitY, PixelFormat.RGBA_8888, 2);
        Surface surface = reader.getSurface();
        Class<?> dmgCbClass = Class.forName("android.hardware.display.DisplayManagerGlobal$VirtualDisplayCallback");
        Constructor<?> cbCtor = dmgCbClass.getDeclaredConstructors()[0];
        cbCtor.setAccessible(true);
        Object vdCallback = cbCtor.newInstance(null, null);

        Class<?> vdcBuilderClass = Class.forName("android.hardware.display.VirtualDisplayConfig$Builder");
        int flags = 0x1 | 0x8 | 0x40 | 0x100 | 0x400 | 0x1000;
        Object builder = vdcBuilderClass
            .getConstructor(String.class, int.class, int.class, int.class)
            .newInstance("KeyDeckProbeVD", size.x, splitY, density);
        vdcBuilderClass.getMethod("setFlags", int.class).invoke(builder, flags);
        vdcBuilderClass.getMethod("setSurface", Surface.class).invoke(builder, surface);
        vdcBuilderClass.getMethod("setHomeSupported", boolean.class).invoke(builder, false);
        vdcBuilderClass.getMethod("setIgnoreActivitySizeRestrictions", boolean.class).invoke(builder, true);
        Object vdc = vdcBuilderClass.getMethod("build").invoke(builder);

        Method createVd = dm.getClass().getMethod(
            "createVirtualDisplay",
            Class.forName("android.hardware.display.VirtualDisplayConfig"),
            Class.forName("android.hardware.display.IVirtualDisplayCallback"),
            Class.forName("android.media.projection.IMediaProjection"),
            String.class
        );
        Method releaseVd = dm.getClass().getMethod(
            "releaseVirtualDisplay",
            Class.forName("android.hardware.display.IVirtualDisplayCallback")
        );

        int vdId = -1;
        try {
            vdId = (Integer) createVd.invoke(dm, vdc, vdCallback, null, "com.android.shell");
            wm.getClass().getMethod("setWindowingMode", int.class, int.class)
                .invoke(wm, vdId, WINDOWING_MODE_FULLSCREEN);
            wm.getClass().getMethod("setDisplayImePolicy", int.class, int.class)
                .invoke(wm, vdId, DISPLAY_IME_POLICY_FALLBACK_DISPLAY);
            int imePolicy = (Integer) wm.getClass().getMethod("getDisplayImePolicy", int.class).invoke(wm, vdId);
            System.out.println("Created VD id=" + vdId + " imePolicy=" + imePolicy + " (1=FALLBACK_DISPLAY)");
            Image maybeFrame = reader.acquireLatestImage();
            if (maybeFrame != null) maybeFrame.close();
        } finally {
            if (vdId > 0) {
                releaseVd.invoke(dm, vdCallback);
                System.out.println("Released VD id=" + vdId);
            }
            reader.close();
        }
    }
}
