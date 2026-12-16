package com.winlator;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.hardware.input.InputManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.winlator.inputcontrols.ExternalController;
import com.winlator.inputcontrols.GamepadState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Controle fisico (Bluetooth/USB): mostra os controles conectados, testa os botoes ao vivo
 * e deixa mapear cada botao do controle para o botao que o jogo espera (padrao Xbox).
 */
public class M2GamepadActivity extends AppCompatActivity {

    /** Passos do mapeamento: alvo, nome Xbox, nome PlayStation, tipo (b = botao, t = gatilho, s = analogico). */
    private static final String[][] STEPS = {
        {"A", "A", "✕ (xis)", "b"}, {"B", "B", "○ (bola)", "b"}, {"X", "X", "□ (quadrado)", "b"}, {"Y", "Y", "△ (triângulo)", "b"},
        {"LB", "LB", "L1", "b"}, {"RB", "RB", "R1", "b"}, {"LT", "LT (gatilho)", "L2", "t"}, {"RT", "RT (gatilho)", "R2", "t"},
        {"BACK", "Back / View", "Share / Create", "b"}, {"START", "Start / Menu", "Options", "b"},
        {"LS", "Clique do analógico esquerdo", "L3", "b"}, {"RS", "Clique do analógico direito", "R3", "b"},
        {"DU", "Direcional ↑ CIMA", "↑", "b"}, {"DR", "Direcional → DIREITA", "→", "b"},
        {"DD", "Direcional ↓ BAIXO", "↓", "b"}, {"DL", "Direcional ← ESQUERDA", "←", "b"},
        {"LX", "Analógico ESQUERDO para a DIREITA →", "", "s"}, {"LY", "Analógico ESQUERDO para BAIXO ↓", "", "s"},
        {"RX", "Analógico DIREITO para a DIREITA →", "", "s"}, {"RY", "Analógico DIREITO para BAIXO ↓", "", "s"},
    };
    private static final String[] TEST_LABELS = {"A", "B", "X", "Y", "LB", "RB", "LT", "RT", "BACK", "START", "LS", "RS", "↑", "→", "↓", "←"};

    private SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private InputManager.InputDeviceListener deviceListener;

    // teste ao vivo
    private ExternalController tester;
    private int testerDeviceId = -1;
    private final TextView[] testPills = new TextView[TEST_LABELS.length];
    private TextView testSticks;
    private M2PadView padView;

    // mapeamento
    private FrameLayout rootFrame;
    private LinearLayout wizardView;
    private TextView wizardTitle, wizardStep, wizardStatus;
    private int wizardDevice = -1;
    private int step = -1;
    private boolean armed = false;
    private boolean waitingNeutral = false;
    private String pendingKey;
    private final LinkedHashMap<String, String> newMap = new LinkedHashMap<>();
    private final HashMap<Integer, Float> axisRest = new HashMap<>();
    private final HashMap<Integer, Float> axisNow = new HashMap<>();
    private final HashSet<Integer> keysHeld = new HashSet<>();
    private final HashSet<Integer> restKnown = new HashSet<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        M2PadMap.init(this);
        build();

        InputManager im = (InputManager)getSystemService(Context.INPUT_SERVICE);
        deviceListener = new InputManager.InputDeviceListener() {
            @Override public void onInputDeviceAdded(int id) { if (step < 0) build(); }
            @Override public void onInputDeviceRemoved(int id) { if (step < 0) build(); }
            @Override public void onInputDeviceChanged(int id) {}
        };
        im.registerInputDeviceListener(deviceListener, main);
    }

    @Override
    protected void onDestroy() {
        ((InputManager)getSystemService(Context.INPUT_SERVICE)).unregisterInputDeviceListener(deviceListener);
        super.onDestroy();
    }

    private ArrayList<InputDevice> controllers() {
        ArrayList<InputDevice> list = new ArrayList<>();
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (ExternalController.isGameController(d)) list.add(d);
        }
        return list;
    }

    // ------------------------------------------------------------------ tela

    private void build() {
        rootFrame = new FrameLayout(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(M2Ui.background());
        rootFrame.addView(scroll);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = M2Ui.dp(this, 24);
        root.setPadding(pad, M2Ui.dp(this, 20), pad, M2Ui.dp(this, 24));
        scroll.addView(root);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = M2Ui.text(this, "←  Voltar", 14, Color.WHITE, true);
        back.setPadding(M2Ui.dp(this, 14), M2Ui.dp(this, 8), M2Ui.dp(this, 16), M2Ui.dp(this, 8));
        back.setBackground(M2Ui.rounded(this, M2Ui.BUTTON, 18));
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.rightMargin = M2Ui.dp(this, 16);
        header.addView(back, blp);
        header.addView(M2Ui.text(this, "CONTROLE FÍSICO", 24, M2Ui.ORANGE, true));
        root.addView(header);

        TextView hint = M2Ui.text(this, "Controles Bluetooth ou USB (PS4, PS5, Xbox e outros). O controle conectado vira o jogador 1.",
            13, M2Ui.MUTED, false);
        hint.setPadding(0, M2Ui.dp(this, 4), 0, M2Ui.dp(this, 14));
        root.addView(hint);

        // conectados
        LinearLayout card = M2Ui.card(this);
        root.addView(card);
        ArrayList<InputDevice> list = controllers();
        if (list.isEmpty()) {
            tester = null;
            testerDeviceId = -1;
            card.addView(M2Ui.text(this, "✖  Nenhum controle conectado", 15, Color.WHITE, true));
            card.addView(M2Ui.text(this,
                "Pareie pelo Bluetooth do Android e volte aqui (a tela atualiza sozinha).\n" +
                "PS4: segure PS + Share até a luz piscar rápido.  PS5: segure PS + Create.  Xbox: segure o botão de parear.",
                12, M2Ui.MUTED, false));
        }
        else {
            InputDevice first = list.get(0);
            for (InputDevice d : list) {
                boolean custom = M2PadMap.hasMap(this, d.getDescriptor());
                card.addView(M2Ui.text(this, "🎮  " + d.getName() + (d == first ? "  ·  jogador 1" : ""), 15, Color.WHITE, true));
                card.addView(M2Ui.text(this, custom ? "Usando o seu mapeamento" : "Usando o mapeamento padrão",
                    12, custom ? M2Ui.ORANGE : M2Ui.MUTED, false));
            }
            if (tester == null || testerDeviceId != first.getId()) {
                tester = null;
                for (ExternalController c : ExternalController.getControllers()) {
                    if (c.getId().equals(first.getDescriptor())) tester = c;
                }
                testerDeviceId = first.getId();
            }

            LinearLayout buttons = new LinearLayout(this);
            buttons.setOrientation(LinearLayout.HORIZONTAL);
            card.addView(buttons);
            LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, M2Ui.dp(this, 48), 1f);
            b1.topMargin = M2Ui.dp(this, 12);
            b1.rightMargin = M2Ui.dp(this, 8);
            buttons.addView(M2Ui.button(this, "🎯  Mapear botões", M2Ui.ORANGE, v -> startWizard(first)), b1);
            LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, M2Ui.dp(this, 48), 1f);
            b2.topMargin = M2Ui.dp(this, 12);
            b2.leftMargin = M2Ui.dp(this, 8);
            buttons.addView(M2Ui.button(this, "Usar padrão", M2Ui.BUTTON, v -> {
                M2PadMap.save(this, first.getDescriptor(), null);
                M2Ui.toast(this, "Mapeamento padrão restaurado");
                build();
            }), b2);

            // teste ao vivo
            TextView testTitle = M2Ui.text(this, "TESTAR", 18, M2Ui.ORANGE, true);
            testTitle.setPadding(0, M2Ui.dp(this, 20), 0, M2Ui.dp(this, 8));
            root.addView(testTitle);
            LinearLayout test = M2Ui.card(this);
            root.addView(test);
            test.addView(M2Ui.text(this, "Aperte os botões e gire os dois analógicos: o que o jogo vai receber acende em laranja. Se o analógico direito não mexer o círculo R, toque em Usar padrão.", 12, M2Ui.MUTED, false));
            padView = new M2PadView(this);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            plp.topMargin = M2Ui.dp(this, 10);
            plp.bottomMargin = M2Ui.dp(this, 6);
            test.addView(padView, plp);
            testSticks = M2Ui.text(this, "", 13, Color.WHITE, false);
            testSticks.setTypeface(android.graphics.Typeface.MONOSPACE);
            test.addView(testSticks);
            paintTest();
        }

        // opcoes
        TextView optTitle = M2Ui.text(this, "OPÇÕES", 18, M2Ui.ORANGE, true);
        optTitle.setPadding(0, M2Ui.dp(this, 20), 0, M2Ui.dp(this, 8));
        root.addView(optTitle);
        LinearLayout opt = M2Ui.card(this);
        root.addView(opt);
        opt.addView(M2Ui.text(this, "Esconder os controles de toque quando o controle conectar", 15, Color.WHITE, true));
        opt.addView(M2Ui.text(this, "Eles voltam sozinhos se o controle desconectar. Também dá para mostrar pelo menu do jogo.",
            12, M2Ui.MUTED, false));
        final boolean hide = prefs.getBoolean(M2PadMap.K_HIDE_TOUCH, true);
        LinearLayout yn = new LinearLayout(this);
        yn.setOrientation(LinearLayout.HORIZONTAL);
        yn.setPadding(0, M2Ui.dp(this, 8), 0, 0);
        opt.addView(yn);
        yn.addView(pill("Sim", hide, v -> { prefs.edit().putBoolean(M2PadMap.K_HIDE_TOUCH, true).apply(); build(); }));
        yn.addView(pill("Não", !hide, v -> { prefs.edit().putBoolean(M2PadMap.K_HIDE_TOUCH, false).apply(); build(); }));

        TextView tips = M2Ui.text(this,
            "Dica: conecte o controle antes de tocar em Jogar. Se conectar com o jogo aberto, o app avisa o jogo na hora.",
            12, M2Ui.MUTED, false);
        tips.setPadding(0, M2Ui.dp(this, 14), 0, 0);
        root.addView(tips);

        setContentView(rootFrame);
    }

    private TextView pill(String label, boolean on, View.OnClickListener l) {
        TextView p = M2Ui.text(this, label, 13, on ? Color.parseColor("#1B1F24") : Color.WHITE, true);
        p.setPadding(M2Ui.dp(this, 16), M2Ui.dp(this, 8), M2Ui.dp(this, 16), M2Ui.dp(this, 8));
        p.setBackground(M2Ui.rounded(this, on ? M2Ui.ORANGE : M2Ui.BUTTON, 18));
        p.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = M2Ui.dp(this, 8);
        p.setLayoutParams(lp);
        return p;
    }

    private void paintTest() {
        if (tester == null || testSticks == null) return;
        GamepadState s = tester.getGamepadState();
        if (padView != null) padView.setState(s);
        boolean[] on = {
            s.isPressed(ExternalController.IDX_BUTTON_A), s.isPressed(ExternalController.IDX_BUTTON_B),
            s.isPressed(ExternalController.IDX_BUTTON_X), s.isPressed(ExternalController.IDX_BUTTON_Y),
            s.isPressed(ExternalController.IDX_BUTTON_L1), s.isPressed(ExternalController.IDX_BUTTON_R1),
            s.triggerL > 0.1f, s.triggerR > 0.1f,
            s.isPressed(ExternalController.IDX_BUTTON_SELECT), s.isPressed(ExternalController.IDX_BUTTON_START),
            s.isPressed(ExternalController.IDX_BUTTON_L3), s.isPressed(ExternalController.IDX_BUTTON_R3),
            s.dpad[0], s.dpad[1], s.dpad[2], s.dpad[3]};
        for (int i = 0; i < testPills.length; i++) {
            if (testPills[i] == null) continue;
            testPills[i].setBackground(M2Ui.rounded(this, on[i] ? M2Ui.ORANGE : M2Ui.BUTTON, 18));
            testPills[i].setTextColor(on[i] ? Color.parseColor("#1B1F24") : Color.WHITE);
        }
        testSticks.setText(String.format(Locale.US, "Esquerdo X %+.2f  Y %+.2f    Direito X %+.2f  Y %+.2f    LT %.2f  RT %.2f",
            s.thumbLX, s.thumbLY, s.thumbRX, s.thumbRY, s.triggerL, s.triggerR));
    }

    // ------------------------------------------------------------------ mapeamento passo a passo

    private void startWizard(InputDevice device) {
        wizardDevice = device.getId();
        newMap.clear();
        keysHeld.clear();
        axisRest.clear();
        restKnown.clear();
        // posicao de descanso de cada eixo (gatilhos de alguns controles ficam em -1 soltos);
        // eixo ainda nao visto usa o primeiro valor que chegar
        for (InputDevice.MotionRange r : device.getMotionRanges()) {
            if ((r.getSource() & InputDevice.SOURCE_JOYSTICK) == 0) continue;
            Float now = axisNow.get(r.getAxis());
            if (now != null) {
                axisRest.put(r.getAxis(), now);
                restKnown.add(r.getAxis());
            }
        }

        wizardView = new LinearLayout(this);
        wizardView.setOrientation(LinearLayout.VERTICAL);
        wizardView.setGravity(Gravity.CENTER);
        wizardView.setBackgroundColor(Color.parseColor("#F01B1F24"));
        wizardView.setClickable(true);
        int pad = M2Ui.dp(this, 32);
        wizardView.setPadding(pad, pad, pad, pad);
        wizardStep = M2Ui.text(this, "", 14, M2Ui.MUTED, true);
        wizardStep.setGravity(Gravity.CENTER);
        wizardView.addView(wizardStep);
        wizardTitle = M2Ui.text(this, "", 30, M2Ui.ORANGE, true);
        wizardTitle.setGravity(Gravity.CENTER);
        wizardTitle.setPadding(0, M2Ui.dp(this, 8), 0, M2Ui.dp(this, 8));
        wizardView.addView(wizardTitle);
        wizardStatus = M2Ui.text(this, "", 15, Color.WHITE, false);
        wizardStatus.setGravity(Gravity.CENTER);
        wizardView.addView(wizardStatus);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER);
        buttons.setPadding(0, M2Ui.dp(this, 24), 0, 0);
        wizardView.addView(buttons);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(M2Ui.dp(this, 180), M2Ui.dp(this, 48));
        lp.rightMargin = M2Ui.dp(this, 12);
        buttons.addView(M2Ui.button(this, "Pular (não tem)", M2Ui.BUTTON, v -> nextStep()), lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(M2Ui.dp(this, 180), M2Ui.dp(this, 48));
        buttons.addView(M2Ui.button(this, "Cancelar", M2Ui.BUTTON_DARK, v -> closeWizard(false)), lp2);

        rootFrame.addView(wizardView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        step = -1;
        nextStep();
    }

    private void nextStep() {
        pendingKey = null;
        step++;
        if (step >= STEPS.length) {
            closeWizard(true);
            return;
        }
        String[] s = STEPS[step];
        wizardStep.setText("PASSO " + (step + 1) + " DE " + STEPS.length);
        if (s[3].equals("s")) {
            wizardTitle.setText("Empurre o " + s[1]);
            wizardStatus.setText("Empurre até o fim e solte.");
        }
        else {
            wizardTitle.setText("Aperte  " + s[1]);
            wizardStatus.setText(s[2].isEmpty() ? "" : "No controle de PlayStation: " + s[2]);
        }
        waitingNeutral = true; // so arma depois de soltar tudo
        armed = false;
        checkNeutral();
    }

    private void closeWizard(boolean save) {
        step = -1;
        armed = false;
        if (wizardView != null) rootFrame.removeView(wizardView);
        wizardView = null;
        if (save) {
            InputDevice d = InputDevice.getDevice(wizardDevice);
            if (d != null && !newMap.isEmpty()) {
                M2PadMap.save(this, d.getDescriptor(), newMap);
                M2Ui.toast(this, "✔ Controle mapeado! Teste os botões abaixo.");
            }
        }
        build();
    }

    private void capture(String source) {
        if (!armed || step < 0) return;
        armed = false;
        pendingKey = null;
        String target = STEPS[step][0];
        if (source.startsWith("s:")) {
            // analogico: nao deixa o esquerdo ser gravado como o direito (e vice-versa)
            String axis = source.split(":")[1];
            String other = target.startsWith("L") ? "R" : "L";
            for (String t : new String[]{other + "X", other + "Y"}) {
                String used = newMap.get(t);
                if (used != null && used.split(":")[1].equals(axis)) {
                    wizardStatus.setText("Esse é o analógico " + (other.equals("L") ? "ESQUERDO" : "DIREITO") +
                        ". Solte e use o " + (other.equals("L") ? "DIREITO" : "ESQUERDO") + ".");
                    waitingNeutral = true;
                    main.postDelayed(this::checkNeutral, 300);
                    return;
                }
            }
        }
        // o mesmo botao fisico nao pode ficar em dois lugares
        newMap.values().remove(source);
        newMap.put(target, source);
        wizardStatus.setText("✔  " + M2PadMap.describe(source) + "\nAgora solte…");
        main.postDelayed(this::nextStep, 350);
    }

    private void checkNeutral() {
        if (!waitingNeutral || step < 0) return;
        if (!keysHeld.isEmpty()) return;
        for (Map.Entry<Integer, Float> e : axisNow.entrySet()) {
            Float rest = axisRest.get(e.getKey());
            if (rest != null && Math.abs(e.getValue() - rest) > 0.3f) return;
        }
        waitingNeutral = false;
        armed = true;
    }

    // ------------------------------------------------------------------ eventos do controle

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        InputDevice device = event.getDevice();
        if (!ExternalController.isGameController(device)) return super.dispatchKeyEvent(event);
        int code = event.getKeyCode();
        if (event.getAction() == KeyEvent.ACTION_DOWN) keysHeld.add(code);
        else if (event.getAction() == KeyEvent.ACTION_UP) keysHeld.remove(code);

        if (step >= 0 && event.getDeviceId() == wizardDevice) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && armed) {
                String kind = STEPS[step][3];
                if (kind.equals("t")) {
                    // gatilho: prefere o eixo analogico; se nao vier eixo, fica o botao
                    pendingKey = "k:" + code;
                    final int stepAt = step;
                    main.postDelayed(() -> {
                        if (step == stepAt && pendingKey != null && armed) capture(pendingKey);
                    }, 300);
                }
                else if (!kind.equals("s")) capture("k:" + code);
            }
            if (event.getAction() == KeyEvent.ACTION_UP) checkNeutral();
            return true;
        }

        if (tester != null && event.getDeviceId() == testerDeviceId && event.getRepeatCount() == 0) {
            tester.updateStateFromKeyEvent(event);
            paintTest();
        }
        return true; // nao deixa o "B" do controle fechar a tela
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if ((event.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK) return super.dispatchGenericMotionEvent(event);
        InputDevice device = event.getDevice();
        if (device == null) return super.dispatchGenericMotionEvent(event);

        float bestDelta = 0;
        int bestAxis = -1;
        for (InputDevice.MotionRange r : device.getMotionRanges()) {
            if ((r.getSource() & InputDevice.SOURCE_JOYSTICK) == 0) continue;
            int axis = r.getAxis();
            float v = event.getAxisValue(axis);
            axisNow.put(axis, v);
            if (step >= 0 && !restKnown.contains(axis)) {
                restKnown.add(axis);
                axisRest.put(axis, Math.abs(v) > 0.9f ? Math.signum(v) : 0f);
                continue;
            }
            Float rest = axisRest.get(axis);
            float d = v - (rest != null ? rest : 0f);
            if (Math.abs(d) > Math.abs(bestDelta)) {
                bestDelta = d;
                bestAxis = axis;
            }
        }

        if (step >= 0 && event.getDeviceId() == wizardDevice) {
            if (armed && bestAxis >= 0) {
                String kind = STEPS[step][3];
                Float rest = axisRest.get(bestAxis);
                if (kind.equals("s") && Math.abs(bestDelta) > 0.6f) {
                    capture("s:" + bestAxis + (bestDelta < 0 ? ":inv" : ""));
                }
                else if (kind.equals("t") && Math.abs(bestDelta) > 0.5f) {
                    capture(rest != null && rest < -0.5f ? "r:" + bestAxis : "a:" + bestAxis + ":" + (bestDelta > 0 ? "+" : "-"));
                }
                else if (kind.equals("b") && Math.abs(bestDelta) > 0.6f) {
                    capture("a:" + bestAxis + ":" + (bestDelta > 0 ? "+" : "-"));
                }
            }
            checkNeutral();
            return true;
        }

        if (tester != null && event.getDeviceId() == testerDeviceId) {
            tester.updateStateFromMotionEvent(event);
            paintTest();
            return true;
        }
        return super.dispatchGenericMotionEvent(event);
    }
}
