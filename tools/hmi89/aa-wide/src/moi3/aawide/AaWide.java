package moi3.aawide;

import de.vw.mib.graphics.Insets;
import de.vw.mib.graphics.math.Transform;
import de.vw.mib.graphics.math.Tuple3f;
import de.vw.mib.view.internal.tree.CloneData;
import de.vw.mib.viewmanager.internal.ViewHandler;
import de.vw.mib.widgets.models.CanvasModel;
import de.vw.mib.widgets.models.ContainerModel;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetModel;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * HMI+ "aa-wide" module (build c14) for MOI3 H42.325.89, skin OI37W SPORT.
 *
 * While the Android Auto main view (ANDROIDAUTO_MAIN, class Am__0) is active
 * and really on screen (c14: its view and all its parents visible; c13 only
 * checked "activated", and a phone connected while another screen such as the
 * climate settings was open left the bars and the App Connect tab strip parked
 * with Android Auto not shown):
 *  - its video Canvas widget covers screen x SHIFT..1560, y=4, 696 high (y=4 and
 *    the bottom edge are the skin's own values) instead of x=216/200,
 *    1344x700/696. SHIFT is the user's "Android Auto position" setting (HMI+
 *    Updates menu, ExtraRows), read when an Android Auto session starts;
 *  - the left climate bar (SEAT_CLIMATEBAR_*), menu bar (vSEATMenuBar*) and
 *    status bar (vStatusBar*, notification icon) views are moved off-screen; they come
 *    back as soon as the view is left.
 * h89c15 "compact bar" (Full Link settings, off by default, experimental): the
 * climate and menu bar views are not moved off-screen but drawn at COMPACT_SCALE
 * (their transform, kept on every tick) in a COMPACT_WIDTH column on the left or
 * right edge, centred vertically; each widget's touch area (touch insets) is
 * moved to where it is drawn. The Android Auto canvas leaves that column free.
 * The trees of the compacted views are logged once per session.
 * When a new Android Auto session starts, the phone is asked for a picture
 * with the screen's proportions (see the StartupHandler override):
 *  - skin full-screen size 1344x696 (measured on the car) -> (1560-SHIFT)x696,
 *    the canvas size, so the picture is shown 1:1;
 *  - skin config size 1280x640 (fallback path) -> 1280x574.
 *
 * Everything runs on the HMI UI thread (module tick, view creation and the
 * Android Auto start handler). The module only acts on the exact skin values
 * measured on the target unit and disables itself after three errors,
 * restoring what it changed. Problems with a single bar view (for example a
 * view the HMI destroyed) only drop that view.
 */
public final class AaWide {
    static final String AA_PKG = "generated.de.vw.mib.appui.smartphoneintegration.internal.view";
    static final String AA_CLASS = AA_PKG + ".Am__0";
    static final String CLIMATE_PKG = "generated.de.vw.mib.appui.seatclimatebar.internal.view";
    static final String MENU_PKG = "generated.de.vw.mib.appui.seatmenubar.internal.view";
    static final List<String> MENU_VIEWS = Arrays.asList("Vsb", "Vsbe", "Vsbem");
    static final String STATUS_PKG = "generated.de.vw.mib.appui.seatstatusbar.internal.view";
    static final String DESKTOP_PKG = "generated.de.vw.mib.appui.appconnectdesktop.internal.view";
    static final String DESKTOP_TABBAR = "Container_AppConnectDesktopTabbar";
    /** Bars are moved here instead of being hidden, so the factory's own visibility is never touched. */
    static final int PARK_X = -4000;
    static final List<String> STATUS_VIEWS = Arrays.asList("Vsb", "Vsbe", "Vsbc");
    // Android Auto area inside the 1560x700 screen (car test c4: right edge 1548 is
    // flush with the visible panel; c3 showed y=0 cut at the top).
    // c9 view dump: ANDROIDAUTO_MAIN sits at x=8 inside the App Connect desktop.
    // c11 (screen x 0..1560, car log confirmed) still showed the dark strip: it is
    // part of the Android Auto picture itself. The left edge of the picture is
    // hidden on this panel, so it is moved right by the user's SHIFT setting.
    static final int SCREEN_X0 = -8;   // canvas x of screen x 0
    static final int SCREEN_WIDTH = 1560;
    static final int[] SHIFTS = {0, 4, 8, 12, 16, 20, 24, 32};
    static final int DEFAULT_SHIFT = 8;   // chosen on the car with c12
    /** Written by ExtraRows (tile-runtime) when the user changes the setting. */
    static final String SHIFT_PROPERTY = "moi3.aawide.shift";
    static final File SHIFT_FILE = new File(System.getProperty("moi3.oncar") != null
            ? "/vw/moi3-hmi-trial/aa-position.properties" : System.getProperty("moi3.aawide.shiftFile", "/tmp/aa-position.properties"));
    /** "Android Auto full screen" switch (HMI+ Vehicle preferences, VehicleRows in tile-runtime). */
    static final String ENABLED_PROPERTY = "moi3.aawide.enabled";
    static final File ENABLED_FILE = new File(System.getProperty("moi3.oncar") != null
            ? "/vw/moi3-hmi-trial/aa-fullscreen.properties" : System.getProperty("moi3.aawide.enabledFile", "/tmp/aa-fullscreen.properties"));
    static final String COMPACT_PROPERTY = "moi3.aawide.compact";
    static final File COMPACT_FILE = new File(System.getProperty("moi3.oncar") != null
            ? "/vw/moi3-hmi-trial/aa-compact.properties" : System.getProperty("moi3.aawide.compactFile", "/tmp/aa-compact.properties"));
    static final String SIDE_PROPERTY = "moi3.aawide.side";
    static final File SIDE_FILE = new File(System.getProperty("moi3.oncar") != null
            ? "/vw/moi3-hmi-trial/aa-side.properties" : System.getProperty("moi3.aawide.sideFile", "/tmp/aa-side.properties"));
    /** Factory bar column (x 0..200) drawn at half size. */
    static final float COMPACT_SCALE = 0.5f;
    static final int COMPACT_WIDTH = 100;
    static final int COMPACT_PIVOT_Y = 350;
    static final int DUMP_LINES = 400;
    static final int CANVAS_Y = 4;
    static final int CANVAS_HEIGHT = 696;
    static int CANVAS_X = SCREEN_X0 + DEFAULT_SHIFT;
    static int CANVAS_WIDTH = SCREEN_WIDTH - DEFAULT_SHIFT;
    // Measured skin values (SetDimension script data sources of Am__0):
    // soa4 = canvas height, soa5 = width, soa6 = x, soa7 = y.
    static final String[] SOURCES = {"setDimensionSoa4DataSource", "setDimensionSoa5DataSource",
            "setDimensionSoa6DataSource", "setDimensionSoa7DataSource"};
    static final int[][] STOCK = {{700, 700, 696}, {1344, 1344, 1344}, {216, 216, 200}, {0, 0, 4}};
    static int[] WIDE = {CANVAS_HEIGHT, CANVAS_WIDTH, CANVAS_X, CANVAS_Y};
    // Android Auto picture requested from the phone: {stock w, stock h, new w, new h}.
    static final int[][] STREAM_SIZES = {{1344, 696, CANVAS_WIDTH, CANVAS_HEIGHT}, {1280, 640, 1280, 574}};
    static int geometryShift = DEFAULT_SHIFT;
    /** Full screen for the current Android Auto session (decided when the session starts). */
    static boolean sessionWide = enabled();
    static boolean sessionCompact;
    static boolean sessionRight;
    /** Climate and menu bar view handlers (compacted instead of parked). */
    private static final List<WeakReference<Object>> compactable = new ArrayList<WeakReference<Object>>();
    /** Views drawn compact: root -> true. Widgets with changed touch insets -> original insets (may be null). */
    private static final Map<Object, Boolean> compactRoots = new IdentityHashMap<Object, Boolean>();
    private static final Map<Object, Object[]> compactInsets = new IdentityHashMap<Object, Object[]>();
    private static boolean compactDumped;
    private static int dumpLines;
    private static boolean stockLogged;
    /** c14: on the car the log lives in /data, so it survives the restart that fixes a bad state. */
    static final File LOG = new File(System.getProperty("moi3.aawide.log",
            System.getProperty("moi3.oncar") != null ? "/data/hmiplus-aa-wide.log" : "/tmp/moi3-aa-wide.log"));
    static final long LOG_LIMIT = 64 * 1024;
    /** Every view handler seen, for the "views on screen" log line: {WeakReference, package, name}. */
    private static final List<Object[]> views = new ArrayList<Object[]>();
    private static final int VIEW_LIMIT = 2000;
    private static String lastShown;

    private static WeakReference<Object> aaHandler;
    private static final List<WeakReference<Object>> bars = new ArrayList<WeakReference<Object>>();
    /** Parked widgets and their original x (restored only if still parked). */
    private static final List<Object[]> parked = new ArrayList<Object[]>();
    /** The App Connect desktop view that hosts Android Auto (its tab bar strip covers x 0..15). */
    private static WeakReference<Object> desktopHandler;
    private static Object patchedController;
    private static boolean disabled;
    private static int failures;
    private static boolean wasActive;
    private static boolean started;
    private static int[] pendingStream;

    private AaWide() {
    }

    /** Called by the tile-runtime view hook for every created view handler. */
    public static void observe(Object handler, String pkg, String name) {
        if (disabled || handler == null || pkg == null || name == null) {
            return;
        }
        try {
            if (views.size() < VIEW_LIMIT) {
                views.add(new Object[]{new WeakReference<Object>(handler), pkg, name});
            }
            int at = name.indexOf('@');
            String base = at >= 0 ? name.substring(0, at) : name;
            if (DESKTOP_PKG.equals(pkg) && "Am".equals(base)) {
                desktopHandler = new WeakReference<Object>(handler);
                log("observed App Connect desktop handler " + name);
            }
            if (AA_PKG.equals(pkg) && "Am".equals(base)) {
                aaHandler = new WeakReference<Object>(handler);
                log("observed AA view handler " + name);
            } else if ((CLIMATE_PKG.equals(pkg) && base.startsWith("Sc")) || (MENU_PKG.equals(pkg) && MENU_VIEWS.contains(base))
                    || (STATUS_PKG.equals(pkg) && STATUS_VIEWS.contains(base))) {
                bars.add(new WeakReference<Object>(handler));
                if (!STATUS_PKG.equals(pkg)) {
                    compactable.add(new WeakReference<Object>(handler));
                }
                log("observed bar view handler " + name);
            }
        } catch (Throwable error) {
            fail("observe", error);
        }
    }

    /**
     * Called by the StartupHandler override with the canvas size the HMI is
     * about to request from the phone; returns the height to request instead.
     * streamWidth is called right after it with the new height.
     */
    public static int streamHeight(int width, int height) {
        pendingStream = null;
        try {
            if (!disabled) {
                sessionWide = enabled();
                if (!sessionWide) {
                    stockLogged = false;
                    log("Android Auto session left at " + width + "x" + height + " (full screen switched off)");
                    return height;
                }
                if (width == STREAM_SIZES[0][0] && height == STREAM_SIZES[0][1]) {
                    sessionCompact = compact();
                    sessionRight = right();
                    compactDumped = false;
                    useGeometry(shift(), sessionCompact, sessionRight);
                }
                for (int[] size : STREAM_SIZES) {
                    if (width == size[0] && height == size[1]) {
                        pendingStream = size;
                        log("Android Auto session requested at " + size[2] + "x" + size[3] + " (stock " + width + "x" + height + ")");
                        return size[3];
                    }
                }
            }
            log("Android Auto session left at " + width + "x" + height + (disabled ? " (module disabled)" : " (unexpected stock size)"));
        } catch (Throwable ignored) {
            // Never affect the Android Auto start.
        }
        return height;
    }

    /** A user setting: system property (set live by tile-runtime), else the saved file, else null. */
    static String setting(String property, File file, String key) {
        String value = System.getProperty(property);
        if (value == null) {
            try {
                java.util.Properties saved = new java.util.Properties();
                java.io.FileInputStream in = new java.io.FileInputStream(file);
                try {
                    saved.load(in);
                } finally {
                    in.close();
                }
                value = saved.getProperty(key);
            } catch (Exception missing) {
                value = null;
            }
        }
        return value;
    }

    /** "Android Auto full screen" switch; on unless the user switched it off. */
    static boolean enabled() {
        return !"false".equals(String.valueOf(setting(ENABLED_PROPERTY, ENABLED_FILE, "enabled")).trim());
    }

    /** Compact bar (Full Link settings): off unless switched on. */
    static boolean compact() {
        return "true".equals(String.valueOf(setting(COMPACT_PROPERTY, COMPACT_FILE, "enabled")).trim());
    }

    /** Compact bar side: left unless "right". */
    static boolean right() {
        return "right".equals(String.valueOf(setting(SIDE_PROPERTY, SIDE_FILE, "side")).trim());
    }

    /** The user's position setting (ExtraRows), else the default. */
    static int shift() {
        String value = setting(SHIFT_PROPERTY, SHIFT_FILE, "shift");
        try {
            int shift = Integer.parseInt(String.valueOf(value).trim());
            for (int allowed : SHIFTS) {
                if (allowed == shift) {
                    return shift;
                }
            }
        } catch (NumberFormatException invalid) {
            // default below
        }
        return DEFAULT_SHIFT;
    }

    /** Canvas geometry for a position setting: screen x shift..1560. */
    static void useShift(int shift) {
        useGeometry(shift, false, false);
    }

    /** Canvas {x, width} on the screen for a position setting and compact bar choice. */
    static int[] geometry(int shift, boolean compact, boolean right) {
        if (!compact) {
            return new int[]{SCREEN_X0 + shift, SCREEN_WIDTH - shift};
        }
        if (right) {
            return new int[]{SCREEN_X0 + shift, SCREEN_WIDTH - COMPACT_WIDTH - shift};
        }
        return new int[]{SCREEN_X0 + COMPACT_WIDTH, SCREEN_WIDTH - COMPACT_WIDTH};
    }

    /** Canvas geometry: screen x shift..1560, or the part next to the compact bar. */
    static void useGeometry(int shift, boolean compact, boolean right) {
        if (shift != geometryShift) {
            log("Android Auto position: picture moved " + shift + " px right (was " + geometryShift + ")");
        }
        geometryShift = shift;
        int[] geometry = geometry(shift, compact, right);
        if (compact) {
            log("compact bar on the " + (right ? "right" : "left") + ": canvas x=" + geometry[0] + " width=" + geometry[1]);
        }
        CANVAS_X = geometry[0];
        CANVAS_WIDTH = geometry[1];
        WIDE = new int[]{CANVAS_HEIGHT, CANVAS_WIDTH, CANVAS_X, CANVAS_Y};
        STREAM_SIZES[0][2] = CANVAS_WIDTH;
    }

    private static boolean knownGeometry(int[][] sources) {
        for (int shift : SHIFTS) {
            for (int mode = 0; mode < 3; mode++) {
                int[] canvas = geometry(shift, mode > 0, mode == 2);
                int[] geometry = {CANVAS_HEIGHT, canvas[1], canvas[0], CANVAS_Y};
                boolean match = true;
                for (int i = 0; i < sources.length; i++) {
                    match &= allEqual(sources[i], geometry[i]);
                }
                if (match) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Second half of the size change: returns the width matching streamHeight's answer. */
    public static int streamWidth(int width, int height) {
        int[] size = pendingStream;
        pendingStream = null;
        if (size != null && width == size[0] && height == size[3]) {
            return size[2];
        }
        return width;
    }

    /** Module entry point (Moi3-Module-Api 1). Runs on the HMI UI thread. */
    public static void tick() {
        ProfileProbe.tick();   // drives the .89 driving profile fix in tile-runtime, independent of aa-wide
        if (disabled) {
            return;
        }
        try {
            if (!started) {
                started = true;
                log("aa-wide c15 started (Android Auto position " + shift() + " px)");
            }
            step();
        } catch (Throwable error) {
            fail("tick", error);
        }
    }

    private static void step() throws Exception {
        Object handler = aaHandler == null ? null : aaHandler.get();
        if (handler == null) {
            return;
        }
        Object controller = field(handler, "viewNodeController");
        if (!sessionWide) {
            // Full screen switched off for this session: factory layout, bars untouched.
            if (controller != null && AA_CLASS.equals(controller.getClass().getName())) {
                restoreDataSources(controller);
            }
            patchedController = null;
            boolean active = "ACTIVATED".equals(String.valueOf(field(handler, "lifeCycle")));
            if (active != wasActive) {
                log("AA view " + (active ? "activated" : "left") + " (full screen off)");
                wasActive = active;
            }
            restoreCompact();
            updateBars(false);
            return;
        }
        if (controller != null && AA_CLASS.equals(controller.getClass().getName())) {
            patchDataSources(controller);
            if (disabled) {
                return;
            }
        }
        boolean active = "ACTIVATED".equals(String.valueOf(field(handler, "lifeCycle")));
        if (active != wasActive) {
            log("AA view " + (active ? "activated" : "left"));
            wasActive = active;
        }
        boolean shown = active && shown(handler);
        boolean widened = shown && controller != null && controller == patchedController;
        if (widened) {
            applyCanvas(controller);
        }
        // The bars are only hidden (or compacted) while the video really covers the screen.
        boolean compactNow = widened && sessionCompact;
        if (!compactNow) {
            restoreCompact();
        }
        updateBars(widened);
        if (compactNow) {
            compactBars();
        }
    }

    private static boolean isCompactable(Object handler) {
        for (WeakReference<Object> ref : compactable) {
            if (ref.get() == handler) {
                return true;
            }
        }
        return false;
    }

    /** Draws the climate and menu bar views compact (see class comment); called on every tick while shown. */
    private static void compactBars() {
        for (Iterator<WeakReference<Object>> it = compactable.iterator(); it.hasNext();) {
            Object bar = it.next().get();
            if (bar == null) {
                it.remove();
                continue;
            }
            try {
                String state = lifeCycle(bar);
                if ("DESTROYED".equals(state)) {
                    it.remove();
                    continue;
                }
                if ("CTOR".equals(state) || !(bar instanceof ViewHandler)) {
                    continue;
                }
                ViewModel view = ((ViewHandler) bar).getView();
                if (view == null) {
                    continue;
                }
                compact(view, ((ViewHandler) bar).getName());
            } catch (Throwable error) {
                it.remove();
                log("compact bar view dropped after error: " + error);
            }
        }
        if (!compactDumped) {
            compactDumped = true;
            dumpLines = 0;
            for (WeakReference<Object> ref : compactable) {
                Object bar = ref.get();
                if (bar instanceof ViewHandler && !"DESTROYED".equals(lifeCycle(bar)) && !"CTOR".equals(lifeCycle(bar))) {
                    try {
                        dump(((ViewHandler) bar).getView(), ((ViewHandler) bar).getName(), 0, 0, 0);
                    } catch (Throwable error) {
                        log("dump failed: " + error);
                    }
                }
            }
        }
    }

    /** Screen x where a factory x (0..200 column) is drawn. */
    static float drawnX(float x) {
        return (sessionRight ? SCREEN_WIDTH - COMPACT_WIDTH : 0) + COMPACT_SCALE * x;
    }

    static float drawnY(float y) {
        return COMPACT_PIVOT_Y + COMPACT_SCALE * (y - COMPACT_PIVOT_Y);
    }

    private static void compact(ViewModel view, String name) throws Exception {
        int absX = view.getAbsX();
        int absY = view.getAbsY();
        int parentX = absX - view.get_x();
        int parentY = absY - view.get_y();
        Transform local = view.getLocalTransform();
        if (local != null) {
            float tx = drawnX(absX) - parentX;
            float ty = drawnY(absY) - parentY;
            Tuple3f scale = local.getScale();
            Tuple3f move = local.getTranslation();
            if (scale == null || move == null || Math.abs(scale.x - COMPACT_SCALE) > 0.001f
                    || Math.abs(scale.y - COMPACT_SCALE) > 0.001f || Math.abs(move.x - tx) > 0.5f || Math.abs(move.y - ty) > 0.5f) {
                float z = move == null ? 0f : move.z;
                local.setScale(COMPACT_SCALE, COMPACT_SCALE, 1f);
                local.setTranslation(tx, ty, z);
                invalidateTransform(view, "invalidateGlobalTransform");
                view.repaint();
                if (compactRoots.put(view, Boolean.TRUE) == null) {
                    log("compact: " + name + " drawn at " + (int) drawnX(absX) + "," + (int) drawnY(absY) + " scale "
                            + COMPACT_SCALE + " (" + view.get_width() + "x" + view.get_height() + " at " + absX + "," + absY + ")");
                }
            }
        }
        touch(view, absX, absY, 0);
    }

    /** Moves the touch area of a widget and its children to where they are drawn. */
    private static void touch(WidgetModel widget, int absX, int absY, int depth) {
        if (widget == null || depth > 12) {
            return;
        }
        Object[] original = compactInsets.get(widget);
        if (original == null) {
            Insets current = widget.get_touchInsets();
            original = new Object[]{current == null ? null : current.clone()};
            compactInsets.put(widget, original);
        }
        Insets base = (Insets) original[0];
        int oTop = base == null ? 0 : base.top, oLeft = base == null ? 0 : base.left;
        int oBottom = base == null ? 0 : base.bottom, oRight = base == null ? 0 : base.right;
        int w = widget.get_width(), h = widget.get_height();
        Insets wanted = new Insets();
        wanted.left = Math.round(drawnX(absX + oLeft) - absX);
        wanted.right = Math.round(absX + w - drawnX(absX + w - oRight));
        wanted.top = Math.round(drawnY(absY + oTop) - absY);
        wanted.bottom = Math.round(absY + h - drawnY(absY + h - oBottom));
        Insets now = widget.get_touchInsets();
        if (now == null || now.left != wanted.left || now.right != wanted.right || now.top != wanted.top
                || now.bottom != wanted.bottom) {
            widget.set_touchInsets(wanted);
        }
        if (widget instanceof ContainerModel) {
            WidgetModel[] children = ((ContainerModel) widget).getChildren();
            if (children != null) {
                for (WidgetModel child : children) {
                    if (child != null) {
                        touch(child, absX + child.get_x(), absY + child.get_y(), depth + 1);
                    }
                }
            }
        }
    }

    /** Factory transforms and touch areas back (next paint recomputes the stock transform). */
    private static void restoreCompact() {
        if (compactRoots.isEmpty() && compactInsets.isEmpty()) {
            return;
        }
        int views = 0;
        for (Object root : compactRoots.keySet()) {
            try {
                Transform local = ((WidgetModel) root).getLocalTransform();
                if (local != null) {
                    local.setScale(1f, 1f, 1f);
                }
                invalidateTransform(root, "invalidateLocalTransform");
                invalidateTransform(root, "invalidateGlobalTransform");
                ((WidgetModel) root).repaint();
                views++;
            } catch (Throwable error) {
                log("compact restore skipped: " + error);
            }
        }
        int widgets = 0;
        for (Map.Entry<Object, Object[]> entry : compactInsets.entrySet()) {
            try {
                ((WidgetModel) entry.getKey()).set_touchInsets((Insets) entry.getValue()[0]);
                widgets++;
            } catch (Throwable error) {
                // Widget gone.
            }
        }
        log("compact bar restored (" + views + " views, " + widgets + " touch areas)");
        compactRoots.clear();
        compactInsets.clear();
    }

    /** Calls a protected AbstractWidget/Container transform invalidation method. */
    private static void invalidateTransform(Object widget, String method) throws Exception {
        for (Class<?> type = widget.getClass(); type != null; type = type.getSuperclass()) {
            try {
                java.lang.reflect.Method m = type.getDeclaredMethod(method);
                m.setAccessible(true);
                m.invoke(widget);
                return;
            } catch (NoSuchMethodException next) {
                // Try the superclass.
            }
        }
        ((WidgetModel) widget).invalidate();
    }

    /** One log line per widget: geometry for the next compact layout. */
    private static void dump(WidgetModel widget, String name, int absX, int absY, int depth) {
        if (widget == null || dumpLines >= DUMP_LINES || depth > 10) {
            return;
        }
        if (depth == 0) {
            absX = widget.getAbsX();
            absY = widget.getAbsY();
            log("compact dump " + name);
        }
        StringBuilder line = new StringBuilder("  ");
        for (int i = 0; i < depth; i++) {
            line.append("  ");
        }
        String type = widget.getClass().getName();
        line.append(type.substring(type.lastIndexOf('.') + 1)).append(" '").append(widget.get_name()).append("' ")
                .append(absX).append(',').append(absY).append(' ').append(widget.get_width()).append('x')
                .append(widget.get_height()).append(widget.is_visible() ? "" : " hidden");
        log(line.toString());
        dumpLines++;
        if (widget instanceof ContainerModel) {
            WidgetModel[] children = ((ContainerModel) widget).getChildren();
            if (children != null) {
                for (WidgetModel child : children) {
                    if (child != null) {
                        dump(child, null, absX + child.get_x(), absY + child.get_y(), depth + 1);
                    }
                }
            }
        }
    }

    /**
     * True only while the Android Auto view itself and all its parents are
     * visible. A handler that is not a ViewHandler, or any error, counts as not
     * shown: the bars then stay where the factory put them. Each change is
     * logged with the views that are activated at that moment.
     */
    static boolean shown(Object handler) {
        boolean shown = false;
        String detail;
        try {
            ViewModel view = handler instanceof ViewHandler ? ((ViewHandler) handler).getView() : null;
            if (view == null) {
                detail = "no view";
            } else {
                boolean visible = view.is_visible();
                boolean parents = view.areParentsVisible();
                shown = visible && parents;
                detail = "visible=" + visible + " parents=" + parents + " alpha=" + view.getAbsAlpha();
            }
        } catch (Throwable error) {
            detail = "error " + error;
        }
        String state = shown + " " + detail;
        if (!state.equals(lastShown)) {
            lastShown = state;
            log("AA view " + (shown ? "on screen" : "activated but not on screen") + " (" + detail + "); activated views: "
                    + activatedViews());
        }
        return shown;
    }

    /** Short list of the activated view handlers (diagnostics only). */
    static String activatedViews() {
        StringBuilder text = new StringBuilder();
        for (Iterator<Object[]> it = views.iterator(); it.hasNext();) {
            Object[] entry = it.next();
            Object view = ((WeakReference<?>) entry[0]).get();
            if (view == null) {
                it.remove();
                continue;
            }
            if ("ACTIVATED".equals(lifeCycle(view))) {
                text.append(text.length() == 0 ? "" : ", ").append(app(String.valueOf(entry[1]))).append('/').append(entry[2]);
                if (text.length() > 1500) {
                    return text.append(", ...").toString();
                }
            }
        }
        return text.length() == 0 ? "none" : text.toString();
    }

    /** "generated.de.vw.mib.appui.seatclimatebar.internal.view" -> "seatclimatebar". */
    static String app(String pkg) {
        int start = pkg.indexOf(".appui.");
        if (start < 0) {
            return pkg;
        }
        start += 7;
        int end = pkg.indexOf('.', start);
        return end < 0 ? pkg.substring(start) : pkg.substring(start, end);
    }

    /** Puts the factory values back into data sources this module had changed. */
    private static void restoreDataSources(Object controller) throws Exception {
        int[][] sources = new int[SOURCES.length][];
        boolean stock = true;
        for (int i = 0; i < SOURCES.length; i++) {
            sources[i] = (int[]) field(controller, SOURCES[i]);
            if (sources[i] == null || sources[i].length != STOCK[i].length) {
                return;
            }
            stock &= Arrays.equals(sources[i], STOCK[i]);
        }
        if (stock || !knownGeometry(sources)) {
            return;
        }
        for (int i = 0; i < SOURCES.length; i++) {
            System.arraycopy(STOCK[i], 0, sources[i], 0, STOCK[i].length);
        }
        if (!stockLogged) {
            stockLogged = true;
            log("full screen off: factory canvas values restored");
        }
    }

    /** Rewrites the canvas data sources in place, so the skin's own script keeps our values. */
    private static void patchDataSources(Object controller) throws Exception {
        int[][] sources = new int[SOURCES.length][];
        boolean wide = true;
        boolean stock = true;
        boolean ours = true;
        for (int i = 0; i < SOURCES.length; i++) {
            sources[i] = (int[]) field(controller, SOURCES[i]);
            if (sources[i] == null) {
                return;
            }
            wide &= allEqual(sources[i], WIDE[i]);
            stock &= Arrays.equals(sources[i], STOCK[i]);
        }
        // Values written by this module for another position setting (earlier session).
        ours = !wide && !stock && knownGeometry(sources);
        stock |= ours;
        if (wide) {
            patchedController = controller;
            return;
        }
        if (!stock) {
            StringBuilder found = new StringBuilder();
            for (int[] source : sources) {
                found.append(Arrays.toString(source));
            }
            log("unexpected skin values " + found + "; module stays inactive");
            disabled = true;
            restoreBars();
            restoreCompact();
            return;
        }
        for (int i = 0; i < SOURCES.length; i++) {
            Arrays.fill(sources[i], WIDE[i]);
        }
        patchedController = controller;
        log("skin data sources patched: canvas " + CANVAS_X + "," + CANVAS_Y + " " + CANVAS_WIDTH + "x" + CANVAS_HEIGHT);
    }

    private static void applyCanvas(Object controller) throws Exception {
        Object master = field(controller, "cloneMaster");
        if (!(master instanceof CloneData)) {
            return;
        }
        Iterator<CloneData> clones = ((CloneData) master).iterator();
        while (clones.hasNext()) {
            CloneData clone = clones.next();
            for (int i = 0; i < clone.widgetCount(); i++) {
                WidgetModel widget = clone.widget(i);
                if (widget instanceof CanvasModel && (widget.get_x() != CANVAS_X || widget.get_y() != CANVAS_Y
                        || widget.get_width() != CANVAS_WIDTH || widget.get_height() != CANVAS_HEIGHT)) {
                    log("canvas before x=" + widget.get_x() + " y=" + widget.get_y() + " w=" + widget.get_width()
                            + " h=" + widget.get_height() + " -> " + CANVAS_X + "," + CANVAS_Y + " " + CANVAS_WIDTH + "x" + CANVAS_HEIGHT);
                    widget.set_x(CANVAS_X);
                    widget.set_y(CANVAS_Y);
                    widget.set_width(CANVAS_WIDTH);
                    widget.set_height(CANVAS_HEIGHT);
                }
            }
        }
    }

    private static void updateBars(boolean hide) {
        if (!hide) {
            if (!parked.isEmpty()) {
                restoreBars();
            }
            return;
        }
        for (Iterator<WeakReference<Object>> it = bars.iterator(); it.hasNext();) {
            Object bar = it.next().get();
            if (bar == null) {
                it.remove();
                continue;
            }
            try {
                String state = lifeCycle(bar);
                if ("DESTROYED".equals(state)) {
                    it.remove();
                    continue;
                }
                if ("CTOR".equals(state)) {
                    continue;   // not created yet: no view to move
                }
                if (sessionCompact && isCompactable(bar)) {
                    continue;   // drawn compact instead (compactBars)
                }
                park(((ViewHandler) bar).getView(), ((ViewHandler) bar).getName());
            } catch (Throwable error) {
                it.remove();
                log("bar view dropped after error: " + error);
            }
        }
        Object desktop = desktopHandler == null ? null : desktopHandler.get();
        if (desktop instanceof ViewHandler) {
            try {
                if (!"DESTROYED".equals(lifeCycle(desktop)) && !"CTOR".equals(lifeCycle(desktop))) {
                    park(find(((ViewHandler) desktop).getView(), DESKTOP_TABBAR, 4), DESKTOP_TABBAR);
                }
            } catch (Throwable error) {
                desktopHandler = null;
                log("desktop tab bar dropped after error: " + error);
            }
        }
    }

    /** Move a widget off-screen (left), remembering its x. Visibility is left to the factory. */
    private static void park(WidgetModel widget, String name) {
        if (widget == null || widget.get_x() == PARK_X) {
            return;
        }
        Object[] entry = null;
        for (Object[] candidate : parked) {
            if (((WeakReference<?>) candidate[0]).get() == widget) {
                entry = candidate;
            }
        }
        if (entry == null) {
            parked.add(new Object[]{new WeakReference<WidgetModel>(widget), Integer.valueOf(widget.get_x()), name});
            log("parked off-screen: " + name + " (x=" + widget.get_x() + ")");
        } else {
            entry[1] = Integer.valueOf(widget.get_x());   // the factory moved it meanwhile
        }
        widget.set_x(PARK_X);
    }

    private static WidgetModel find(WidgetModel widget, String name, int depth) {
        if (widget == null || depth < 0) {
            return null;
        }
        if (name.equals(widget.get_name())) {
            return widget;
        }
        if (widget instanceof ContainerModel) {
            WidgetModel[] children = ((ContainerModel) widget).getChildren();
            if (children != null) {
                for (WidgetModel child : children) {
                    WidgetModel found = find(child, name, depth - 1);
                    if (found != null) {
                        return found;
                    }
                }
            }
        }
        return null;
    }

    private static void restoreBars() {
        int restored = 0;
        for (Object[] entry : parked) {
            WidgetModel widget = (WidgetModel) ((WeakReference<?>) entry[0]).get();
            if (widget != null) {
                try {
                    if (widget.get_x() == PARK_X) {
                        widget.set_x(((Integer) entry[1]).intValue());
                    }
                    restored++;
                } catch (Throwable error) {
                    log("restore skipped for " + entry[2] + ": " + error);
                }
            }
        }
        if (!parked.isEmpty()) {
            log("bars restored (" + restored + "/" + parked.size() + ")");
        }
        parked.clear();
    }

    private static void restoreDataSources() {
        try {
            Object controller = patchedController;
            patchedController = null;
            if (controller == null) {
                return;
            }
            for (int i = 0; i < SOURCES.length; i++) {
                int[] source = (int[]) field(controller, SOURCES[i]);
                if (source != null && source.length == STOCK[i].length) {
                    System.arraycopy(STOCK[i], 0, source, 0, source.length);
                }
            }
        } catch (Throwable ignored) {
            // Best effort only: the next view creation uses the skin's own values.
        }
    }

    private static void fail(String where, Throwable error) {
        failures++;
        log("error in " + where + " (" + failures + "/3): " + error);
        if (failures >= 3) {
            disabled = true;
            try {
                restoreBars();
                restoreCompact();
            } catch (Throwable ignored) {
                // Nothing else to do.
            }
            restoreDataSources();
            log("aa-wide disabled after repeated errors");
        }
    }

    /** Lifecycle name of a raw view handler, or null when it cannot be read. */
    private static String lifeCycle(Object handler) {
        try {
            return String.valueOf(field(handler, "lifeCycle"));
        } catch (Throwable unknown) {
            return null;
        }
    }

    private static boolean allEqual(int[] values, int expected) {
        for (int value : values) {
            if (value != expected) {
                return false;
            }
        }
        return true;
    }

    static Object field(Object target, String name) throws Exception {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException next) {
                // Try the superclass.
            }
        }
        throw new NoSuchFieldException(target.getClass().getName() + "." + name);
    }

    static void log(String message) {
        System.out.println("[AA WIDE] " + message);
        FileOutputStream out = null;
        try {
            if (LOG.exists() && LOG.length() >= LOG_LIMIT) {
                File old = new File(LOG.getPath() + ".1");
                old.delete();
                LOG.renameTo(old);
            }
            out = new FileOutputStream(LOG, true);
            out.write((new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date()) + " "
                    + message + "\n").getBytes("UTF-8"));
        } catch (Throwable ignored) {
            // Logging must never affect the HMI.
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Throwable ignored) {
                    // Ignore.
                }
            }
        }
    }
}
