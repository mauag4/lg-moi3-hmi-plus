package moi3.performance;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Properties;

/**
 * Extra rows of the HMI+ settings panel (switch rows, like "Vehicle preferences").
 *
 *  - STARTUP (609, h89c14), "Vehicle preferences": the driving profile
 *    requested at every start (StartupProfile), right after the stock driving
 *    profile memory rows. Its label names the choice; each tap moves to the next
 *    profile the car offers, then back to "the last one used".
 *  - "Full Link (Android Auto)" section (h89c15, FULL_LINK_PAGE): the main
 *    menu entry 500 (Display & tiles, not installed in this build) is shown as
 *    "Full Link (Android Auto)" (MenuFilter) and opens page 2, which shows only
 *    these rows (onPage, called first by the panel's visibleOnPage):
 *      FULL_SCREEN (608) Android Auto full screen (was in Vehicle preferences);
 *      COMPACT (610)     compact side bar instead of no bar (experimental);
 *      SIDE (611)        compact bar on the left or on the right;
 *      POSITION (612)    picture position (was in Updates & information, ExtraRows).
 *
 * The settings panel's calls to VehicleSettings (kinds, owns, information,
 * showInformation, label, available, checked, toggle) are redirected here by the
 * build; everything except the new rows goes straight to VehicleSettings.
 *
 * Each setting is saved in its file and published as the system property read
 * by the aa-wide module, which applies it when the next Android Auto session
 * starts (the phone's picture size is fixed per session).
 */
public final class VehicleRows {
    static final int FULL_SCREEN = 608;
    static final int STARTUP = 609;
    static final int COMPACT = 610;
    static final int SIDE = 611;
    static final int POSITION = 612;
    static final int[] FULL_LINK = {FULL_SCREEN, COMPACT, SIDE, POSITION};
    /** Settings page of main menu entry 500 (HmiPlusSettings.destination(500)). */
    static final int FULL_LINK_PAGE = 2;
    static final int VEHICLE_PAGE = 7;
    /** Same properties and files as moi3.aawide.AaWide. */
    static final String ENABLED_PROPERTY = "moi3.aawide.enabled";
    static final File ENABLED_FILE = file("aa-fullscreen.properties", "moi3.aawide.enabledFile");
    static final String COMPACT_PROPERTY = "moi3.aawide.compact";
    static final File COMPACT_FILE = file("aa-compact.properties", "moi3.aawide.compactFile");
    static final String SIDE_PROPERTY = "moi3.aawide.side";
    static final File SIDE_FILE = file("aa-side.properties", "moi3.aawide.sideFile");

    private VehicleRows() {
    }

    static File file(String name, String testProperty) {
        return new File(System.getProperty("moi3.oncar") != null ? "/vw/moi3-hmi-trial/" + name
                : System.getProperty(testProperty, "/tmp/" + name));
    }

    static int[] kinds() {
        int[] base = VehicleSettings.kinds();
        try {
            int[] rows = new int[base.length + 1 + FULL_LINK.length];
            int at = 0;
            boolean placed = false;
            for (int kind : base) {
                rows[at++] = kind;
                if (kind == VehicleSettings.PROFILE_STATUS) {
                    rows[at++] = STARTUP;
                    placed = true;
                }
            }
            if (!placed) {
                rows[at++] = STARTUP;
            }
            for (int kind : FULL_LINK) {
                rows[at++] = kind;
            }
            return rows;
        } catch (Throwable error) {
            return base;
        }
    }

    static boolean fullLink(int kind) {
        for (int value : FULL_LINK) {
            if (value == kind) {
                return true;
            }
        }
        return false;
    }

    /**
     * Called first by the panel's State.visibleOnPage(kind): 1 shown, 0 hidden,
     * -1 decide as before. The Full Link rows show only on their page, and that
     * page shows nothing else (its stock tile rows belong to modules this build
     * does not install).
     */
    public static int onPage(int kind, int page) {
        try {
            if (fullLink(kind)) {
                return page == FULL_LINK_PAGE ? 1 : 0;
            }
            return page == FULL_LINK_PAGE ? 0 : -1;
        } catch (Throwable error) {
            return -1;
        }
    }

    /**
     * The panel toggles vehicle rows and refreshes their values only on the
     * Vehicle preferences page (7); the build passes the page through here at
     * those two checks, so the Full Link page behaves the same.
     */
    public static int vehiclePage(int page) {
        return page == FULL_LINK_PAGE ? VEHICLE_PAGE : page;
    }

    static boolean mine(int kind) {
        return kind == STARTUP || fullLink(kind);
    }

    static boolean owns(int kind) {
        return mine(kind) || VehicleSettings.owns(kind);
    }

    static boolean information(int kind) {
        return !mine(kind) && VehicleSettings.information(kind);
    }

    static boolean showInformation(int kind) {
        return !mine(kind) && VehicleSettings.showInformation(kind);
    }

    static String label(int kind) {
        try {
            switch (kind) {
                case STARTUP:
                    return StartupProfile.describe();
                case FULL_SCREEN:
                    return "Android Auto en pantalla completa";
                case COMPACT:
                    return "Barra lateral compacta (experimental)";
                case SIDE:
                    return right() ? "Barra compacta: lado derecho" : "Barra compacta: lado izquierdo";
                case POSITION:
                    return "Posicion de la imagen: " + ExtraRows.shift() + " px (toca para mover)";
                default:
                    return VehicleSettings.label(kind);
            }
        } catch (Throwable error) {
            return kind == STARTUP ? "Modo al encender" : "Full Link";
        }
    }

    static boolean available(int kind) {
        return mine(kind) || VehicleSettings.available(kind);
    }

    static boolean checked(int kind) {
        try {
            switch (kind) {
                case STARTUP:
                    return StartupProfile.fixed() != 0;
                case FULL_SCREEN:
                    return enabled();
                case COMPACT:
                    return compact();
                case SIDE:
                    return right();
                case POSITION:
                    return ExtraRows.shift() != 0;
                default:
                    return VehicleSettings.checked(kind);
            }
        } catch (Throwable error) {
            return false;
        }
    }

    static void toggle(int kind) {
        try {
            switch (kind) {
                case STARTUP:
                    StartupProfile.cycle();
                    return;
                case FULL_SCREEN:
                    save(ENABLED_PROPERTY, ENABLED_FILE, "enabled", Boolean.toString(!enabled()));
                    return;
                case COMPACT:
                    save(COMPACT_PROPERTY, COMPACT_FILE, "enabled", Boolean.toString(!compact()));
                    return;
                case SIDE:
                    save(SIDE_PROPERTY, SIDE_FILE, "side", right() ? "left" : "right");
                    return;
                case POSITION:
                    ExtraRows.nextPosition();
                    return;
                default:
                    VehicleSettings.toggle(kind);
            }
        } catch (Throwable error) {
            // Row keeps its current value.
        }
    }

    /** Publishes the value for this session, then saves it (best effort). */
    static void save(String property, File file, String key, String value) {
        System.setProperty(property, value);
        try {
            File temp = new File(file.getPath() + ".tmp");
            FileOutputStream out = new FileOutputStream(temp);
            try {
                out.write((key + "=" + value + "\n").getBytes("ISO-8859-1"));
                out.getFD().sync();
            } finally {
                out.close();
            }
            if (!temp.renameTo(file)) {
                throw new java.io.IOException("rename failed");
            }
        } catch (Throwable error) {
            // Still applies until the unit restarts (system property).
        }
    }

    /** Property (this session), else the saved file, else null. */
    static String setting(String property, File file, String key) {
        String value = System.getProperty(property);
        if (value == null) {
            try {
                Properties saved = new Properties();
                FileInputStream in = new FileInputStream(file);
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
        return value == null ? null : value.trim();
    }

    /** Full screen: on unless the user switched it off. */
    static boolean enabled() {
        return !"false".equals(setting(ENABLED_PROPERTY, ENABLED_FILE, "enabled"));
    }

    /** Compact bar: off unless the user switched it on. */
    static boolean compact() {
        return "true".equals(setting(COMPACT_PROPERTY, COMPACT_FILE, "enabled"));
    }

    /** Compact bar side: left unless the user chose right. */
    static boolean right() {
        return "right".equals(setting(SIDE_PROPERTY, SIDE_FILE, "side"));
    }
}
