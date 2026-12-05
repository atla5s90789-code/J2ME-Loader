package javax.microedition.shell;

import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.Keep;

import java.util.HashMap;
import java.util.Map;

import javax.microedition.lcdui.Display;

/** {@link java.lang.System} Delegate for Midlet */
@Keep
public final class MidletSystem {
    private static final String TAG = MidletSystem.class.getName();
    private static final Map<String, String> PROPERTY = new HashMap<>();

    static void setProperty(String key, String value) {
        PROPERTY.put(key, value);
    }

    /** Safe fallbacks: many old games call String methods on these values without a null check. */
    private static String defaultProperty(String key) {
        switch (key) {
            case "microedition.platform": return "Nokia6233/05.10";
            case "microedition.encoding": return "UTF-8";
            case "microedition.locale": return "en-US";
            case "microedition.profiles": return "MIDP-2.0";
            case "microedition.configuration": return "CLDC-1.1";
            case "microedition.commports": return "";
            case "file.separator": return "/";
            default: return null;
        }
    }

    public static String getProperty(String key) {
        String value = PROPERTY.get(key);
        if (Display.isMultiTouchSupported() && key.equals("com.nokia.pointer.number")) {
            return Display.getDisplay(null).getPointerNumber();
        }
        if (TextUtils.isEmpty(value)) value = System.getProperty(key);
        if (TextUtils.isEmpty(value)) value = defaultProperty(key);
        // Some games do os.name.substring(0, 7) to detect "Windows"; Android reports just "Linux".
        if ("os.name".equals(key) && (value == null || value.length() < 7)) {
            value = "Linux (Android)";
        }

        Log.d(TAG, "System.getProperty: " + key + "=" + value);
        return value;
    }
}
