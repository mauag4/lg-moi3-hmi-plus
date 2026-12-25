import java.lang.reflect.Method;
import java.util.Arrays;

/** Offline test of the patched HMI+ main menu (HmiPlusSettings.kinds) in the built tile-runtime. */
public class MenuPatchTest {
    static int failures;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "  ok   " : "  FAIL ") + what);
        if (!ok) failures++;
    }

    static Object call(String name, Class<?>[] types, Object... args) throws Exception {
        Method m = Class.forName("moi3.performance.HmiPlusSettings").getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(null, args);
    }

    public static void main(String[] args) throws Exception {
        int[] kinds = (int[]) call("kinds", new Class<?>[0]);
        System.out.println("  rows " + Arrays.toString(kinds));
        check(Arrays.equals(kinds, new int[]{500, 502, 503, 506}),
                "menu = Full Link, Vehicle preferences, Updates & information, Credits");
        check("Full Link (Android Auto)".equals(call("label", new Class<?>[]{int.class}, 500)), "500 shown as Full Link (Android Auto)");
        check("Full Link (Android Auto)".equals(call("title", new Class<?>[]{int.class}, 2)), "page 2 heading = Full Link (Android Auto)");
        for (int kind : kinds) {
            String label = (String) call("label", new Class<?>[]{int.class}, kind);
            check(label != null && !label.isEmpty(), "row " + kind + " label: " + label);
        }
        Class<?> filter = Class.forName("moi3.performance.MenuFilter");
        Method top = filter.getMethod("top", int[].class);
        check(Arrays.equals((int[]) top.invoke(null, (Object) new int[]{501, 504}), new int[]{501, 504}),
                "never returns an empty menu");
        System.out.println("\nRESULT: " + (failures == 0 ? "ALL PASSED" : failures + " FAILED"));
        System.exit(failures == 0 ? 0 : 1);
    }
}
