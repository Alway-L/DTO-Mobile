package com.winlator;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import com.winlator.inputcontrols.ExternalController;
import com.winlator.inputcontrols.GamepadState;

/**
 * Desenho de um controle generico para a tela TESTAR: botoes acendem em laranja,
 * os dois analogicos mostram a posicao (bolinha) e os gatilhos enchem conforme a pressao.
 */
public class M2PadView extends View {
    private static final int ORANGE = M2Ui.ORANGE;
    private static final int BODY = Color.parseColor("#2A3038");
    private static final int EDGE = Color.parseColor("#4A5562");
    private static final int IDLE = Color.parseColor("#3A4350");
    private static final int TEXT = Color.WHITE;
    private static final int TEXT_ON = Color.parseColor("#1B1F24");

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();
    private GamepadState state = new GamepadState();

    public M2PadView(Context context) {
        super(context);
        stroke.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
    }

    public void setState(GamepadState state) {
        this.state = state != null ? state : new GamepadState();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = Math.round(Math.min(w, getResources().getDisplayMetrics().density * 520) * 0.52f);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        float vw = getWidth(), vh = getHeight();
        float w = Math.min(vw, vh / 0.52f);           // largura do desenho
        float ox = (vw - w) / 2f, oy = (vh - w * 0.52f) / 2f;
        float u = w / 100f;                            // unidade: 1% da largura
        GamepadState s = state;

        // gatilhos (barra que enche) e ombros
        trigger(c, ox + 14 * u, oy + 1 * u, 18 * u, 5 * u, s.triggerL, "LT", u);
        trigger(c, ox + 68 * u, oy + 1 * u, 18 * u, 5 * u, s.triggerR, "RT", u);
        pill(c, ox + 13 * u, oy + 7.5f * u, 20 * u, 4.5f * u, s.isPressed(ExternalController.IDX_BUTTON_L1), "LB", u);
        pill(c, ox + 67 * u, oy + 7.5f * u, 20 * u, 4.5f * u, s.isPressed(ExternalController.IDX_BUTTON_R1), "RB", u);

        // corpo
        path.reset();
        path.moveTo(ox + 22 * u, oy + 13 * u);
        path.lineTo(ox + 78 * u, oy + 13 * u);
        path.cubicTo(ox + 92 * u, oy + 13 * u, ox + 99 * u, oy + 30 * u, ox + 98 * u, oy + 44 * u);
        path.cubicTo(ox + 97 * u, oy + 52 * u, ox + 88 * u, oy + 53 * u, ox + 83 * u, oy + 46 * u);
        path.lineTo(ox + 74 * u, oy + 36 * u);
        path.lineTo(ox + 26 * u, oy + 36 * u);
        path.lineTo(ox + 17 * u, oy + 46 * u);
        path.cubicTo(ox + 12 * u, oy + 53 * u, ox + 3 * u, oy + 52 * u, ox + 2 * u, oy + 44 * u);
        path.cubicTo(ox + 1 * u, oy + 30 * u, ox + 8 * u, oy + 13 * u, ox + 22 * u, oy + 13 * u);
        path.close();
        fill.setColor(BODY);
        c.drawPath(path, fill);
        stroke.setColor(EDGE);
        stroke.setStrokeWidth(0.5f * u);
        c.drawPath(path, stroke);

        // direcional
        float dx = ox + 22 * u, dy = oy + 24 * u, a = 3.2f * u;
        dpadArm(c, dx, dy - 2 * a, a, s.dpad[0]);
        dpadArm(c, dx + 2 * a, dy, a, s.dpad[1]);
        dpadArm(c, dx, dy + 2 * a, a, s.dpad[2]);
        dpadArm(c, dx - 2 * a, dy, a, s.dpad[3]);
        fill.setColor(IDLE);
        c.drawRect(dx - a, dy - a, dx + a, dy + a, fill);

        // botoes de face (layout Xbox: Y em cima, A embaixo, X na esquerda, B na direita)
        float fx = ox + 78 * u, fy = oy + 24 * u, g = 6.2f * u, br = 3.2f * u;
        face(c, fx, fy - g, br, s.isPressed(ExternalController.IDX_BUTTON_Y), "Y", u);
        face(c, fx + g, fy, br, s.isPressed(ExternalController.IDX_BUTTON_B), "B", u);
        face(c, fx, fy + g, br, s.isPressed(ExternalController.IDX_BUTTON_A), "A", u);
        face(c, fx - g, fy, br, s.isPressed(ExternalController.IDX_BUTTON_X), "X", u);

        // back / start
        pill(c, ox + 39 * u, oy + 19 * u, 8 * u, 3.6f * u, s.isPressed(ExternalController.IDX_BUTTON_SELECT), "BACK", u * 0.7f);
        pill(c, ox + 53 * u, oy + 19 * u, 8 * u, 3.6f * u, s.isPressed(ExternalController.IDX_BUTTON_START), "START", u * 0.7f);

        // analogicos
        stick(c, ox + 35 * u, oy + 36 * u, 7 * u, s.thumbLX, s.thumbLY, s.isPressed(ExternalController.IDX_BUTTON_L3), "L", u);
        stick(c, ox + 65 * u, oy + 36 * u, 7 * u, s.thumbRX, s.thumbRY, s.isPressed(ExternalController.IDX_BUTTON_R3), "R", u);
    }

    private void trigger(Canvas c, float x, float y, float w, float h, float value, String label, float u) {
        r.set(x, y, x + w, y + h);
        fill.setColor(IDLE);
        c.drawRoundRect(r, h / 2, h / 2, fill);
        if (value > 0.01f) {
            c.save();
            c.clipRect(x, y, x + w * Math.min(1f, value), y + h);
            fill.setColor(ORANGE);
            c.drawRoundRect(r, h / 2, h / 2, fill);
            c.restore();
        }
        drawLabel(c, label, x + w / 2, y + h / 2, h * 0.62f, value > 0.5f);
    }

    private void pill(Canvas c, float x, float y, float w, float h, boolean on, String label, float u) {
        r.set(x, y, x + w, y + h);
        fill.setColor(on ? ORANGE : IDLE);
        c.drawRoundRect(r, h / 2, h / 2, fill);
        drawLabel(c, label, x + w / 2, y + h / 2, h * 0.6f, on);
    }

    private void dpadArm(Canvas c, float cx, float cy, float a, boolean on) {
        r.set(cx - a, cy - a, cx + a, cy + a);
        fill.setColor(on ? ORANGE : IDLE);
        c.drawRoundRect(r, a * 0.35f, a * 0.35f, fill);
    }

    private void face(Canvas c, float cx, float cy, float rad, boolean on, String label, float u) {
        fill.setColor(on ? ORANGE : IDLE);
        c.drawCircle(cx, cy, rad, fill);
        drawLabel(c, label, cx, cy, rad * 1.05f, on);
    }

    private void stick(Canvas c, float cx, float cy, float rad, float x, float y, boolean pressed, String label, float u) {
        fill.setColor(Color.parseColor("#1E2329"));
        c.drawCircle(cx, cy, rad, fill);
        stroke.setColor(pressed ? ORANGE : EDGE);
        stroke.setStrokeWidth((pressed ? 0.9f : 0.4f) * u);
        c.drawCircle(cx, cy, rad, stroke);
        // cruz de referencia
        stroke.setColor(Color.parseColor("#3A4350"));
        stroke.setStrokeWidth(0.25f * u);
        c.drawLine(cx - rad, cy, cx + rad, cy, stroke);
        c.drawLine(cx, cy - rad, cx, cy + rad, stroke);
        // posicao atual
        float px = cx + Math.max(-1f, Math.min(1f, x)) * (rad - 2.2f * u);
        float py = cy + Math.max(-1f, Math.min(1f, y)) * (rad - 2.2f * u);
        boolean moving = Math.abs(x) > 0.05f || Math.abs(y) > 0.05f;
        fill.setColor(moving || pressed ? ORANGE : Color.parseColor("#8A94A0"));
        c.drawCircle(px, py, 2.2f * u, fill);
        drawLabel(c, label, cx, cy + rad + 2.6f * u, 2.4f * u, false);
    }

    private void drawLabel(Canvas c, String s, float cx, float cy, float size, boolean on) {
        text.setTextSize(size);
        text.setColor(on ? TEXT_ON : TEXT);
        Paint.FontMetrics fm = text.getFontMetrics();
        c.drawText(s, cx, cy - (fm.ascent + fm.descent) / 2f, text);
    }
}
