package moi3.performance;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.Properties;

/**
 * "Driving profile at start" (h89c14).
 *
 * HMI+ keeps a driving profile memory (DrivingProfileMemory): at every
 * ignition on, with the car at standstill, it asks the car for the saved
 * profile, and while driving it saves each profile the driver selects.
 *
 * The build wraps the memory's preference (DrivingProfileSettings.tick, see
 * patcher/PatchStartupProfile) with wrap(). With a fixed profile chosen
 * (setting 1..20, a CharismaProfiles index), the memory sees "enabled" and that
 * profile as the saved one, so every start requests it; the driver's changes
 * while driving are not saved. With 0 ("remember the last one") everything goes
 * straight to the stock preference, unchanged.
 *
 * Switching "Remember driving profile" off while a fixed profile is set clears
 * the fixed profile too (one switch keeps its meaning: off = HMI+ does not
 * touch the driving profile at start).
 *
 * The setting is saved in FILE and published as PROPERTY. VehicleRows shows it
 * as one row; each tap moves to the next profile the car offers.
 */
final class StartupProfile implements DrivingProfileMemory.Preference {
    static final String PROPERTY = "moi3.startupProfile";
    static final File FILE = new File(System.getProperty("moi3.oncar") != null
            ? "/vw/moi3-hmi-trial/startup-profile.properties"
            : System.getProperty("moi3.startupProfileFile", "/tmp/startup-profile.properties"));
    /** Spanish names by CharismaProfiles index (DSICarDrivingCharacteristics.CHARISMAPROFILES_*). */
    static final String[] NAMES = {null, "Comfort", "Normal", "Sport", "Offroad", "Eco", "CUPRA", "Individual",
            "Range", "Lift", "Offroad 2", "Offroad 3", "Offroad 4", "Offroad 5", "Offroad 6", "Hybrid Sport",
            "Torque Vectoring", "Race Track", "Adaptive", "Traction", "Perfil 20"};

    private static volatile StartupProfile instance;
    private final DrivingProfileMemory.Preference stock;
    /** Last failure saving FILE, shown by VehicleRows. */
    static volatile String failure;

    private StartupProfile(DrivingProfileMemory.Preference stock) {
        this.stock = stock;
    }

    /** Called by the patched DrivingProfileSettings.tick(); never fails. */
    static DrivingProfileMemory.Preference wrap(DrivingProfileMemory.Preference stock) {
        try {
            StartupProfile wrapper = new StartupProfile(stock);
            instance = wrapper;
            return wrapper;
        } catch (Throwable error) {
            return stock;
        }
    }

    public boolean loaded() {
        return stock.loaded();
    }

    public boolean enabled() {
        return fixed() != 0 || stock.enabled();
    }

    public int profile() {
        int fixed = fixed();
        return fixed != 0 ? fixed : stock.profile();
    }

    public boolean saving() {
        return stock.saving();
    }

    public String failure() {
        return stock.failure();
    }

    public void save(boolean enabled, int profile) {
        if (fixed() == 0) {
            stock.save(enabled, profile);
        } else if (!enabled) {
            set(0);
            stock.save(false, stock.profile());
        }
        // Fixed profile and still enabled: the driver's change is not remembered.
    }

    /** The chosen start profile, 0 = remember the last one. */
    static int fixed() {
        String value = System.getProperty(PROPERTY);
        if (value == null) {
            try {
                Properties saved = new Properties();
                FileInputStream in = new FileInputStream(FILE);
                try {
                    saved.load(in);
                } finally {
                    in.close();
                }
                value = saved.getProperty("profile");
            } catch (Exception missing) {
                value = null;
            }
            System.setProperty(PROPERTY, value == null ? "0" : value.trim());
        }
        try {
            int profile = Integer.parseInt(String.valueOf(value).trim());
            return profile > 0 && profile < NAMES.length ? profile : 0;
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }

    static String name(int profile) {
        return profile > 0 && profile < NAMES.length ? NAMES[profile] : "Perfil " + profile;
    }

    /** Profiles the car offers right now, or null while unknown. */
    static boolean[] offered() {
        try {
            DrivingProfileMemory memory = DrivingProfileSettings.state();
            if (memory == null) {
                return null;
            }
            Field field = DrivingProfileMemory.class.getDeclaredField("vehicle");
            field.setAccessible(true);
            DrivingProfileMemory.Vehicle vehicle = (DrivingProfileMemory.Vehicle) field.get(memory);
            DrivingProfileMemory.State state = vehicle == null ? null : vehicle.read();
            if (state == null || !state.optionsValid) {
                return null;
            }
            boolean[] result = new boolean[NAMES.length];
            boolean any = false;
            for (int profile = 1; profile < NAMES.length; profile++) {
                result[profile] = state.exists(profile);
                any |= result[profile];
            }
            return any ? result : null;
        } catch (Throwable error) {
            return null;
        }
    }

    /** Next choice: 0 -> first offered profile -> ... -> last offered -> 0. */
    static int next(int current, boolean[] offered) {
        if (offered == null) {
            return current;
        }
        for (int profile = current + 1; profile < offered.length; profile++) {
            if (offered[profile]) {
                return profile;
            }
        }
        return 0;
    }

    /** One tap on the row. Returns false while the car has not said which profiles it has. */
    static synchronized boolean cycle() {
        boolean[] offered = offered();
        if (offered == null) {
            return false;
        }
        set(next(fixed(), offered));
        return true;
    }

    static void set(int profile) {
        System.setProperty(PROPERTY, Integer.toString(profile));
        try {
            File temp = new File(FILE.getPath() + ".tmp");
            FileOutputStream out = new FileOutputStream(temp);
            try {
                out.write(("profile=" + profile + "\n").getBytes("ISO-8859-1"));
                out.getFD().sync();
            } finally {
                out.close();
            }
            if (!temp.renameTo(FILE)) {
                throw new java.io.IOException("rename failed");
            }
            failure = null;
        } catch (Throwable error) {
            failure = error.getClass().getSimpleName();
        }
    }

    /** For the row label. */
    static String describe() {
        int fixed = fixed();
        String text = fixed == 0 ? "Modo al encender: el ultimo usado" : "Modo al encender: " + name(fixed);
        return failure == null ? text : text + " (no se pudo guardar)";
    }

    /** For tests and diagnostics. */
    static StartupProfile current() {
        return instance;
    }
}
