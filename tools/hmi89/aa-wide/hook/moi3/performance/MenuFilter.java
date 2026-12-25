package moi3.performance;

/**
 * H42.325.89 build: hides HMI+ main menu entries for features that are not
 * installed in this package.
 *
 * HmiPlusSettings.kinds() passes its row list through top() before returning.
 * Removed: Navigation & maps (501: cluster/tile maps, impossible without
 * factory navigation) and Navigation map customization (504). Vehicle
 * preferences, Updates & information and Credits stay. Vehicle preferences
 * already hides the welcome/goodbye rows itself when lifecycle-sound is absent.
 *
 * h89c15: entry 500 (Display & tiles; no tile modules installed) is kept and
 * shown as "Full Link (Android Auto)": HmiPlusSettings.label() asks label()
 * first, and the page it opens shows the Android Auto rows (VehicleRows.onPage).
 * The page heading uses the same label.
 */
public final class MenuFilter {
    static final int FULL_LINK = 500;
    static final String FULL_LINK_LABEL = "Full Link (Android Auto)";
    static final int[] HIDDEN = {501, 504};

    private MenuFilter() {
    }

    public static int[] top(int[] kinds) {
        try {
            int count = 0;
            int[] kept = new int[kinds.length];
            for (int kind : kinds) {
                if (!hidden(kind)) {
                    kept[count++] = kind;
                }
            }
            if (count == 0) {
                return kinds;   // never leave the menu empty
            }
            int[] result = new int[count];
            System.arraycopy(kept, 0, result, 0, count);
            return result;
        } catch (Throwable error) {
            return kinds;
        }
    }

    /** Called first by HmiPlusSettings.label(kind): a replacement label, or null for the stock one. */
    public static String label(int kind) {
        return kind == FULL_LINK ? FULL_LINK_LABEL : null;
    }

    private static boolean hidden(int kind) {
        for (int value : HIDDEN) {
            if (value == kind) {
                return true;
            }
        }
        return false;
    }
}
