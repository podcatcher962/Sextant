/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * 把 Qr.encode() 的矩阵画到屏幕上。四个模块的静区自己留好——
 * 少一圈白边，有些扫码器就找不到边界。
 */
public class QrView extends View {

    private static final int QUIET = 4;

    private final Paint ink = new Paint();
    private final Paint paper = new Paint();
    private boolean[][] m;

    public QrView(Context c) {
        super(c);
        ink.setColor(0xFF000000);
        ink.setAntiAlias(false);
        paper.setColor(0xFFFFFFFF);
        paper.setAntiAlias(false);
    }

    public void setMatrix(boolean[][] mat) {
        this.m = mat;
        invalidate();
    }

    /** 边长固定成正方形，宽度由外面给。 */
    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        setMeasuredDimension(w, w);
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth();
        cv.drawRect(0, 0, w, w, paper);
        if (m == null || m.length == 0) return;
        int n = m.length;
        float cell = (float) w / (n + QUIET * 2);
        for (int y = 0; y < n; y++) {
            int y0 = Math.round((y + QUIET) * cell);
            int y1 = Math.round((y + QUIET + 1) * cell);
            for (int x = 0; x < n; x++) {
                if (!m[y][x]) continue;
                int x0 = Math.round((x + QUIET) * cell);
                int x1 = Math.round((x + QUIET + 1) * cell);
                cv.drawRect(x0, y0, x1, y1, ink);
            }
        }
    }
}
