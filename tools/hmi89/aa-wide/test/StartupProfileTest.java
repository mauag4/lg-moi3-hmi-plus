import de.vw.mib.asl.framework.api.dsiproxy.DSIProxy;
import org.dsi.ifc.cardrivingcharacteristics.CharismaConfiguration;
import org.dsi.ifc.cardrivingcharacteristics.CharismaProfiles;
import org.dsi.ifc.cardrivingcharacteristics.CharismaViewOptions;
import org.dsi.ifc.cardrivingcharacteristics.DSICarDrivingCharacteristicsListener;
import org.dsi.ifc.generalvehiclestates.DSIGeneralVehicleStatesListener;
import org.dsi.ifc.global.CarViewOption;
import org.dsi.ifc.powermanagement.ClampSignal;
import org.dsi.ifc.powermanagement.DSIPowerManagementListener;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/**
 * h89c14 "driving profile at start" against the real HMI+ DrivingProfileMemory,
 * the patched backend and the patched DrivingProfileSettings.tick().
 * Run with -Dmoi3.startupProfileFile=<temp file>.
 */
public class StartupProfileTest {
    static int failures;
    static final List<Integer> requests = new ArrayList<Integer>();
    static final int[] saved = {1};
    static final boolean[] savedEnabled = {true};
    static Object memory;
    static Method tick, status;
    static DSICarDrivingCharacteristicsListener car;
    static DSIPowerManagementListener power;
    static DSIGeneralVehicleStatesListener general;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "  ok   " : "  FAIL ") + what);
        if (!ok) failures++;
    }

    static Object service(final Class<?> type) {
        return Proxy.newProxyInstance(StartupProfileTest.class.getClassLoader(), new Class<?>[]{type},
                new InvocationHandler() {
                    public Object invoke(Object p, Method m, Object[] a) {
                        if (m.getName().equals("setCharismaActiveProfile")) requests.add((Integer) a[0]);
                        return m.getName().equals("hashCode") ? Integer.valueOf(0) : null;
                    }
                });
    }

    static Object field(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    static Object hook(String name, Class<?>[] types, Object... args) throws Exception {
        Method m = Class.forName("moi3.performance.StartupProfile").getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(null, args);
    }

    static Object rows(String name, int kind) throws Exception {
        Method m = Class.forName("moi3.performance.VehicleRows").getDeclaredMethod(name, int.class);
        m.setAccessible(true);
        return m.invoke(null, kind);
    }

    static CarViewOption opt() {
        CarViewOption o = new CarViewOption();
        o.state = 2;
        o.reason = 0;
        return o;
    }

    static void step(String what) throws Exception {
        Class.forName("moi3.performance.DrivingProfileHook").getMethod("tick").invoke(null);
        tick.invoke(memory, Long.valueOf(System.nanoTime()));
        System.out.println("       " + what + " -> status \"" + status.invoke(memory) + "\" requests=" + requests
                + " saved=" + saved[0]);
    }

    /** One drive: ignition on (car starts in Comfort), optional driver change, ignition off. */
    static void drive(int driverChoice) throws Exception {
        ClampSignal on = new ClampSignal();
        on.clamp15 = true;
        requests.clear();
        power.updateClampSignal(on, 1);
        step("ignition on");
        car.updateCharismaActiveProfile(1, 1);
        step("car reports Comfort");
        if (!requests.isEmpty()) {
            car.updateCharismaActiveProfile(requests.get(requests.size() - 1).intValue(), 1);
            step("car confirms " + requests.get(requests.size() - 1));
        }
        if (driverChoice != 0) {
            car.updateCharismaActiveProfile(driverChoice, 1);
            step("driver selects " + driverChoice);
        }
        power.updateClampSignal(new ClampSignal(), 1);
        step("ignition off");
    }

    public static void main(String[] args) throws Exception {
        new File(System.getProperty("moi3.startupProfileFile")).delete();
        Class<?> prefIfc = Class.forName("moi3.performance.DrivingProfileMemory$Preference");
        Object stock = Proxy.newProxyInstance(StartupProfileTest.class.getClassLoader(), new Class<?>[]{prefIfc},
                new InvocationHandler() {
                    public Object invoke(Object p, Method m, Object[] a) {
                        String n = m.getName();
                        if (n.equals("loaded")) return Boolean.TRUE;
                        if (n.equals("enabled")) return Boolean.valueOf(savedEnabled[0]);
                        if (n.equals("saving")) return Boolean.FALSE;
                        if (n.equals("profile")) return Integer.valueOf(saved[0]);
                        if (n.equals("save")) {
                            savedEnabled[0] = ((Boolean) a[0]).booleanValue();
                            saved[0] = ((Integer) a[1]).intValue();
                            return null;
                        }
                        if (n.equals("hashCode")) return Integer.valueOf(0);
                        return null;
                    }
                });
        Object pref = hook("wrap", new Class<?>[]{prefIfc}, stock);
        check(pref.getClass().getName().equals("moi3.performance.StartupProfile"), "preference wrapped");
        Constructor<?> mc = Class.forName("moi3.performance.DrivingProfileMemory").getDeclaredConstructor(prefIfc);
        mc.setAccessible(true);
        memory = mc.newInstance(pref);
        Field sm = Class.forName("moi3.performance.DrivingProfileSettings").getDeclaredField("memory");
        sm.setAccessible(true);
        sm.set(null, memory);
        DSIProxy proxy = (DSIProxy) Proxy.newProxyInstance(StartupProfileTest.class.getClassLoader(), new Class<?>[]{DSIProxy.class},
                new InvocationHandler() {
                    public Object invoke(Object p, Method m, Object[] a) {
                        if (m.getName().equals("getService")) return service((Class<?>) a[1]);
                        return m.getName().equals("hashCode") ? Integer.valueOf(0) : null;
                    }
                });
        Constructor<?> bc = Class.forName("moi3.performance.DrivingProfileBackend").getDeclaredConstructor(DSIProxy.class);
        bc.setAccessible(true);
        Object backend = bc.newInstance(proxy);
        Field vf = memory.getClass().getDeclaredField("vehicle");
        vf.setAccessible(true);
        vf.set(memory, backend);
        tick = memory.getClass().getDeclaredMethod("tick", long.class);
        tick.setAccessible(true);
        status = memory.getClass().getDeclaredMethod("status");
        status.setAccessible(true);
        car = (DSICarDrivingCharacteristicsListener) field(backend, "drivingListener");
        power = (DSIPowerManagementListener) field(backend, "powerListener");
        general = (DSIGeneralVehicleStatesListener) field(backend, "generalListener");

        check(Boolean.FALSE.equals(hook("cycle", new Class<?>[0])), "no change while the car has not sent its profiles");
        check(Boolean.FALSE.equals(rows("checked", 609)), "default: remember the last one (row off)");
        check(String.valueOf(rows("label", 609)).endsWith("el ultimo usado"), "label: " + rows("label", 609));

        CharismaViewOptions options = new CharismaViewOptions();
        options.configuration = new CharismaConfiguration();
        options.configuration.profilesAvailable = new CharismaProfiles();
        options.configuration.profilesAvailable.comfort = true;
        options.configuration.profilesAvailable.dynamic = true;
        options.configuration.profilesAvailable.racesport = true;
        options.configuration.profilesAvailable.individual = true;
        options.profileComfort = opt();
        options.profileDynamic = opt();
        options.profileRaceSport = opt();
        options.profileIndividual = opt();
        options.activeProfile = opt();
        options.charismaList = opt();
        general.updateVehicleStandstill(true, 1);
        car.updateCharismaViewOptions(options, 1);
        car.updateCharismaActiveProfile(1, 1);

        System.out.println("== remember the last one (stock behaviour)");
        drive(7);
        check(saved[0] == 7, "driver's Individual saved");
        drive(0);
        check(requests.contains(Integer.valueOf(7)), "Individual requested at start");

        System.out.println("== row cycles through the profiles the car offers");
        int[] expected = {1, 3, 6, 7, 0};
        boolean cycled = true;
        for (int want : expected) {
            rows("toggle", 609);
            int got = ((Integer) hook("fixed", new Class<?>[0])).intValue();
            System.out.println("       tap -> " + got + " \"" + rows("label", 609) + "\"");
            cycled &= got == want;
        }
        check(cycled, "0 -> Comfort -> Sport -> CUPRA -> Individual -> last used");
        rows("toggle", 609);
        rows("toggle", 609);
        check(((Integer) hook("fixed", new Class<?>[0])).intValue() == 3 && Boolean.TRUE.equals(rows("checked", 609)),
                "Sport chosen, row on");
        System.clearProperty("moi3.startupProfile");
        check(((Integer) hook("fixed", new Class<?>[0])).intValue() == 3, "Sport read back from the file");

        System.out.println("== fixed Sport (3)");
        drive(7);
        check(requests.contains(Integer.valueOf(3)), "Sport requested at start");
        check(saved[0] == 7, "driver's Individual not saved over the stock memory");
        drive(0);
        check(requests.contains(Integer.valueOf(3)), "Sport requested again at the next start");

        System.out.println("== 'Remember driving profile' switched off while Sport is fixed");
        Method toggle = memory.getClass().getDeclaredMethod("toggle");
        toggle.setAccessible(true);
        toggle.invoke(memory);
        check(((Integer) hook("fixed", new Class<?>[0])).intValue() == 0 && !savedEnabled[0],
                "fixed profile cleared and memory off");
        drive(0);
        check(requests.isEmpty(), "nothing requested at start");

        System.out.println("\nRESULT: " + (failures == 0 ? "ALL PASSED" : failures + " FAILED"));
        System.exit(failures == 0 ? 0 : 1);
    }
}
