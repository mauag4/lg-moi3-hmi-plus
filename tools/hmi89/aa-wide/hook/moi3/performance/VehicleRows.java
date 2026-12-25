package moi3.performance;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Properties;

/**
 * Extra rows in "Vehicle preferences": FULL_SCREEN (608, h89c13)
 * "Android Auto en pantalla completa", and STARTUP (609, h89c14), the driving
 * profile requested at every start (StartupProfile), shown right after the
 * stock driving profile memory rows. Its label names the choice; each tap moves
 * to the next profile the car offers, then back to "the last one used".
 *
 * The settings panel's calls to VehicleSettings (kinds, owns, information,
 * showInformation, label, available, checked, toggle) are redirected here by the
 * build; everything except the new row goes straight to VehicleSettings.
 *
 * The switch is saved in ENABLED_FILE and published as the system property read
 * by the aa-wide module, which applies it when the next Android Auto session
 * starts (the phone's picture size is fixed per session).
 */
public final class VehicleRows {
    static final int FULL_SCREEN = 608;
    static final int STARTUP = 609;
    /** Same property and file as moi3.aawide.AaWide. */
    static final String ENABLED_PROPERTY = "moi3.aawide.enabled";
    static final File ENABLED_FILE = new File(System.getProperty("moi3.oncar") != null
            ? "/vw/moi3-hmi-trial/aa-fullscreen.properties" : System.getProperty("moi3.aawide.enabledFile", "/tmp/aa-fullscreen.properties"));

    private VehicleRows() {
    }

    static int[] kinds() {
        int[] base = VehicleSettings.kinds();
        try {
            int[] rows = new int[base.length + 2];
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
            rows[at] = FULL_SCREEN;
            return rows;
        } catch (Throwable error) {
            return base;
        }
    }

    static boolean owns(int kind) {
        return mine(kind) || VehicleSettings.owns(kind);
    }

    static boolean mine(int kind) {
        return kind == FULL_SCREEN || kind == STARTUP;
    }

    static boolean information(int kind) {
        return !mine(kind) && VehicleSettings.information(kind);
    }

    static boolean showInformation(int kind) {
        return !mine(kind) && VehicleSettings.showInformation(kind);
    }

    static String label(int kind) {
        if (kind == STARTUP) {
            try {
                return StartupProfile.describe();
            } catch (Throwable error) {
                return "Modo al encender";
            }
        }
        return kind == FULL_SCREEN ? "Android Auto en pantalla completa" : VehicleSettings.label(kind);
    }

    static boolean available(int kind) {
        return mine(kind) || VehicleSettings.available(kind);
    }

    static boolean checked(int kind) {
        if (kind == STARTUP) {
            try {
                return StartupProfile.fixed() != 0;
            } catch (Throwable error) {
                return false;
            }
        }
        return kind == FULL_SCREEN ? enabled() : VehicleSettings.checked(kind);
    }

    static void toggle(int kind) {
        if (kind == STARTUP) {
            try {
                StartupProfile.cycle();
            } catch (Throwable error) {
                // Row keeps its current value.
            }
            return;
        }
        if (kind != FULL_SCREEN) {
            VehicleSettings.toggle(kind);
            return;
        }
        boolean next = !enabled();
        System.setProperty(ENABLED_PROPERTY, Boolean.toString(next));
        try {
            File temp = new File(ENABLED_FILE.getPath() + ".tmp");
            FileOutputStream out = new FileOutputStream(temp);
            try {
                out.write(("enabled=" + next + "\n").getBytes("ISO-8859-1"));
                out.getFD().sync();
            } finally {
                out.close();
            }
            if (!temp.renameTo(ENABLED_FILE)) {
                throw new java.io.IOException("rename failed");
            }
        } catch (Throwable error) {
            // Still applies until the unit restarts (system property).
        }
    }

    /** On unless the user switched it off: property (this session), else the saved file. */
    static boolean enabled() {
        String value = System.getProperty(ENABLED_PROPERTY);
        if (value == null) {
            try {
                Properties saved = new Properties();
                FileInputStream in = new FileInputStream(ENABLED_FILE);
                try {
                    saved.load(in);
                } finally {
                    in.close();
                }
                value = saved.getProperty("enabled");
            } catch (Exception missing) {
                value = null;
            }
        }
        return !"false".equals(String.valueOf(value).trim());
    }
}
