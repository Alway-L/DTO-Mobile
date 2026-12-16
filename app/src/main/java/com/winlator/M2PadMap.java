package com.winlator;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;
import android.view.InputDevice;
import android.view.MotionEvent;

import com.winlator.inputcontrols.ExternalController;
import com.winlator.inputcontrols.GamepadState;
import com.winlator.math.Mathf;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Mapeamento de controle fisico (Bluetooth/USB) feito pelo jogador.
 *
 * Cada botao do controle de Xbox (que e o que o jogo entende) aponta para uma "origem" do controle real:
 *   k:&lt;keycode&gt;      botao comum do Android
 *   a:&lt;eixo&gt;:+ / :-  eixo usado como botao/gatilho (vale a parte positiva ou negativa)
 *   r:&lt;eixo&gt;         gatilho que fica em -1 solto e vai ate +1 apertado
 *   s:&lt;eixo&gt;[:inv]   eixo de analogico
 * Fica salvo por controle (descritor do Android), entao cada controle tem o seu.
 */
public final class M2PadMap {

    public static final String K_HIDE_TOUCH = "m2_pad_hide_touch";
    private static final String PREFIX = "m2_padmap_";

    /** Alvos (nomes iguais aos do editor). */
    public static final String[] BUTTONS = {"A", "B", "X", "Y", "LB", "RB", "BACK", "START", "LS", "RS", "LT", "RT"};
    public static final String[] DPAD = {"DU", "DR", "DD", "DL"};
    public static final String[] STICKS = {"LX", "LY", "RX", "RY"};

    private static Context appContext;
    private static int version = 0;
    private static final HashMap<String, Map<String, String>> cache = new HashMap<>();

    private M2PadMap() {}

    public static void init(Context context) {
        appContext = context.getApplicationContext();
    }

    public static int version() {
        return version;
    }

    private static SharedPreferences prefs() {
        return PreferenceManager.getDefaultSharedPreferences(appContext);
    }

    /** Mapeamento salvo deste controle, ou null (usa o padrao do Android). */
    public static synchronized Map<String, String> get(String descriptor) {
        if (appContext == null || descriptor == null) return null;
        if (cache.containsKey(descriptor)) return cache.get(descriptor);
        Map<String, String> map = null;
        String json = prefs().getString(PREFIX + descriptor, null);
        if (json != null) {
            try {
                JSONObject o = new JSONObject(json);
                map = new LinkedHashMap<>();
                for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                    String k = it.next();
                    map.put(k, o.getString(k));
                }
            }
            catch (Exception e) {
                map = null;
            }
        }
        cache.put(descriptor, map);
        return map;
    }

    public static synchronized void save(Context context, String descriptor, Map<String, String> map) {
        init(context);
        SharedPreferences.Editor e = prefs().edit();
        if (map == null || map.isEmpty()) e.remove(PREFIX + descriptor);
        else e.putString(PREFIX + descriptor, new JSONObject(map).toString());
        e.commit();
        cache.remove(descriptor);
        version++;
    }

    public static synchronized void invalidate() {
        cache.clear();
        version++;
    }

    public static boolean hasMap(Context context, String descriptor) {
        init(context);
        return prefs().contains(PREFIX + descriptor);
    }

    // ------------------------------------------------------------------ aplicar no estado do controle

    private static int buttonIdx(String target) {
        switch (target) {
            case "A": return ExternalController.IDX_BUTTON_A;
            case "B": return ExternalController.IDX_BUTTON_B;
            case "X": return ExternalController.IDX_BUTTON_X;
            case "Y": return ExternalController.IDX_BUTTON_Y;
            case "LB": return ExternalController.IDX_BUTTON_L1;
            case "RB": return ExternalController.IDX_BUTTON_R1;
            case "BACK": return ExternalController.IDX_BUTTON_SELECT;
            case "START": return ExternalController.IDX_BUTTON_START;
            case "LS": return ExternalController.IDX_BUTTON_L3;
            case "RS": return ExternalController.IDX_BUTTON_R3;
            case "LT": return ExternalController.IDX_BUTTON_L2;
            case "RT": return ExternalController.IDX_BUTTON_R2;
        }
        return -1;
    }

    private static int dpadIdx(String target) {
        for (int i = 0; i < DPAD.length; i++) if (DPAD[i].equals(target)) return i;
        return -1;
    }

    /** Botao apertado/solto. Retorna true se o botao faz parte do mapeamento. */
    public static boolean applyKey(Map<String, String> map, GamepadState state, int keyCode, boolean pressed) {
        String src = "k:" + keyCode;
        boolean found = false;
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (!e.getValue().equals(src)) continue;
            found = true;
            setTarget(state, e.getKey(), pressed ? 1f : 0f);
        }
        return found;
    }

    /** Eixos (analogicos, gatilhos e d-pad que chega como eixo). */
    public static void applyMotion(Map<String, String> map, GamepadState state, MotionEvent event, int historyPos) {
        for (Map.Entry<String, String> e : map.entrySet()) {
            String target = e.getKey(), src = e.getValue();
            if (src.startsWith("k:")) continue;
            String[] p = src.split(":");
            int axis;
            try {
                axis = Integer.parseInt(p[1]);
            }
            catch (Exception ex) {
                continue;
            }
            float raw = historyPos < 0 ? event.getAxisValue(axis) : event.getHistoricalAxisValue(axis, historyPos);
            if (p[0].equals("s")) {
                float v = deadZone(event, axis, raw);
                if (p.length > 2 && p[2].equals("inv")) v = -v;
                switch (target) {
                    case "LX": state.thumbLX = v; break;
                    case "LY": state.thumbLY = v; break;
                    case "RX": state.thumbRX = v; break;
                    case "RY": state.thumbRY = v; break;
                }
            }
            else if (historyPos < 0) {
                float v;
                if (p[0].equals("r")) v = (raw + 1f) * 0.5f;
                else v = p.length > 2 && p[2].equals("-") ? -raw : raw;
                v = Mathf.clamp(v, 0f, 1f);
                if (v < 0.08f) v = 0f;
                setTarget(state, target, v);
            }
        }
    }

    /** Eixos padrao do Android para o que o jogador nao mapeou (ex.: pulou o analogico direito). */
    private static final Object[][] FALLBACK = {
        {"LX", MotionEvent.AXIS_X}, {"LY", MotionEvent.AXIS_Y},
        {"RX", MotionEvent.AXIS_Z}, {"RY", MotionEvent.AXIS_RZ},
    };

    private static boolean axisUsed(Map<String, String> map, int axis) {
        for (String src : map.values()) {
            if (src.startsWith("k:")) continue;
            String[] p = src.split(":");
            if (p.length > 1 && p[1].equals(String.valueOf(axis))) return true;
        }
        return false;
    }

    /** Completa com o padrao o que faltou no mapeamento: analogicos (camera!), gatilhos e direcional. */
    public static void applyFallback(Map<String, String> map, GamepadState state, MotionEvent event, int historyPos) {
        InputDevice device = event.getDevice();
        if (device == null) return;
        for (Object[] f : FALLBACK) {
            String target = (String)f[0];
            int axis = (Integer)f[1];
            if (map.containsKey(target) || axisUsed(map, axis) || device.getMotionRange(axis, event.getSource()) == null) continue;
            float raw = historyPos < 0 ? event.getAxisValue(axis) : event.getHistoricalAxisValue(axis, historyPos);
            float v = deadZone(event, axis, raw);
            switch (target) {
                case "LX": state.thumbLX = v; break;
                case "LY": state.thumbLY = v; break;
                case "RX": state.thumbRX = v; break;
                case "RY": state.thumbRY = v; break;
            }
        }
        if (historyPos >= 0) return;
        if (!map.containsKey("LT")) {
            int a = device.getMotionRange(MotionEvent.AXIS_LTRIGGER, event.getSource()) != null ? MotionEvent.AXIS_LTRIGGER : MotionEvent.AXIS_BRAKE;
            if (device.getMotionRange(a, event.getSource()) != null && !axisUsed(map, a)) setTarget(state, "LT", Mathf.clamp(event.getAxisValue(a), 0f, 1f));
        }
        if (!map.containsKey("RT")) {
            int a = device.getMotionRange(MotionEvent.AXIS_RTRIGGER, event.getSource()) != null ? MotionEvent.AXIS_RTRIGGER : MotionEvent.AXIS_GAS;
            if (device.getMotionRange(a, event.getSource()) != null && !axisUsed(map, a)) setTarget(state, "RT", Mathf.clamp(event.getAxisValue(a), 0f, 1f));
        }
        boolean hatX = device.getMotionRange(MotionEvent.AXIS_HAT_X, event.getSource()) != null && !axisUsed(map, MotionEvent.AXIS_HAT_X);
        boolean hatY = device.getMotionRange(MotionEvent.AXIS_HAT_Y, event.getSource()) != null && !axisUsed(map, MotionEvent.AXIS_HAT_Y);
        float hx = event.getAxisValue(MotionEvent.AXIS_HAT_X), hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y);
        if (hatY && !map.containsKey("DU")) state.dpad[0] = hy < -0.5f;
        if (hatX && !map.containsKey("DR")) state.dpad[1] = hx > 0.5f;
        if (hatY && !map.containsKey("DD")) state.dpad[2] = hy > 0.5f;
        if (hatX && !map.containsKey("DL")) state.dpad[3] = hx < -0.5f;
    }

    private static float deadZone(MotionEvent event, int axis, float value) {
        InputDevice device = event.getDevice();
        float flat = 0.1f;
        if (device != null) {
            InputDevice.MotionRange range = device.getMotionRange(axis, event.getSource());
            if (range != null) flat = Math.max(range.getFlat(), 0.06f);
        }
        return Math.abs(value) > flat ? Mathf.clamp(value, -1f, 1f) : 0f;
    }

    private static void setTarget(GamepadState state, String target, float value) {
        boolean pressed = value >= 0.5f;
        if (target.equals("LT")) {
            state.triggerL = value;
            state.setPressedFlag(ExternalController.IDX_BUTTON_L2, value > 0.1f);
            return;
        }
        if (target.equals("RT")) {
            state.triggerR = value;
            state.setPressedFlag(ExternalController.IDX_BUTTON_R2, value > 0.1f);
            return;
        }
        int d = dpadIdx(target);
        if (d >= 0) {
            state.dpad[d] = pressed;
            return;
        }
        int b = buttonIdx(target);
        if (b >= 0) state.setPressed(b, pressed);
    }

    /** Nome amigavel de uma origem, para a tela de mapeamento. */
    public static String describe(String src) {
        if (src == null) return "—";
        String[] p = src.split(":");
        try {
            int n = Integer.parseInt(p[1]);
            if (p[0].equals("k")) {
                String name = android.view.KeyEvent.keyCodeToString(n).replace("KEYCODE_", "").replace("BUTTON_", "");
                return "Botão " + name;
            }
            String axis = MotionEvent.axisToString(n).replace("AXIS_", "");
            if (p[0].equals("s")) return "Eixo " + axis + (p.length > 2 ? " (invertido)" : "");
            if (p[0].equals("r")) return "Gatilho " + axis;
            return "Eixo " + axis + " " + (p.length > 2 ? p[2] : "+");
        }
        catch (Exception e) {
            return src;
        }
    }
}
