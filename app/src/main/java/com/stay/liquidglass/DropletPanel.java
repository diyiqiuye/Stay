package com.stay.liquidglass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;

final class DropletPanel extends View {

    private static final float REFRACTION_DP = 10f;

    private static final float AMOUNT_DP = 14f;

    private static final float ABERRATION = 0.5f;

    private static final float REFRACTION_FRACTION = 0.18f;

    private static final float BACKDROP_BLUR_DP = 4f;
    private static final float BACKDROP_SATURATION = 1.5f;

    private static final float TAB_ZOOM = 0.1f;

    private static final String LENS_SHADER = ""
            + "uniform shader content;\n"
            + "uniform float2 size;\n"
            + "uniform float2 offset;\n"
            + "uniform float4 cornerRadii;\n"
            + "uniform float refractionHeight;\n"
            + "uniform float refractionAmount;\n"
            + "uniform float depthEffect;\n"
            + "uniform float chromaticAberration;\n"
            + LiquidGlassPanel.SDF_SOURCE
            + "float circleMap(float x) { return 1.0 - sqrt(1.0 - x * x); }\n"
            + "half4 main(float2 coord) {\n"
            + "    float2 halfSize = size * 0.5;\n"
            + "    float2 centeredCoord = (coord + offset) - halfSize;\n"
            + "    float radius = radiusAt(coord, cornerRadii);\n"
            + "    float sd = sdRoundedRect(centeredCoord, halfSize, radius);\n"
            + "    if (-sd >= refractionHeight) { return content.eval(coord); }\n"
            + "    sd = min(sd, 0.0);\n"
            + "    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;\n"
            + "    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));\n"
            + "    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize,"
            + "            gradRadius) + depthEffect * normalize(centeredCoord));\n"
            + "    float2 refractedCoord = coord + d * grad;\n"
            + "    float dispersionIntensity = chromaticAberration"
            + "            * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));\n"
            + "    float2 dispersedCoord = d * grad * dispersionIntensity;\n"
            + "    half4 color = half4(0.0);\n"
            + "    half4 red = content.eval(refractedCoord + dispersedCoord);\n"
            + "    color.r += red.r / 3.5; color.a += red.a / 7.0;\n"
            + "    half4 orange = content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0));\n"
            + "    color.r += orange.r / 3.5; color.g += orange.g / 7.0; color.a += orange.a / 7.0;\n"
            + "    half4 yellow = content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0));\n"
            + "    color.r += yellow.r / 3.5; color.g += yellow.g / 3.5; color.a += yellow.a / 7.0;\n"
            + "    half4 green = content.eval(refractedCoord);\n"
            + "    color.g += green.g / 3.5; color.a += green.a / 7.0;\n"
            + "    half4 cyan = content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0));\n"
            + "    color.g += cyan.g / 3.5; color.b += cyan.b / 3.0; color.a += cyan.a / 7.0;\n"
            + "    half4 blue = content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0));\n"
            + "    color.b += blue.b / 3.0; color.a += blue.a / 7.0;\n"
            + "    half4 purple = content.eval(refractedCoord - dispersedCoord);\n"
            + "    color.r += purple.r / 7.0; color.b += purple.b / 3.0; color.a += purple.a / 7.0;\n"
            + "    return color;\n"
            + "}\n";

    private static final String INNER_SHADOW_SHADER = ""
            + "uniform float2 size;\n"
            + "uniform float radius;\n"
            + "uniform float blur;\n"
            + "uniform float alpha;\n"
            + LiquidGlassPanel.SDF_SOURCE
            + "half4 main(float2 coord) {\n"
            + "    float2 halfSize = size * 0.5;\n"
            + "    float sd = sdRoundedRect(coord - halfSize, halfSize, radius);\n"
            + "    float t = 1.0 - smoothstep(0.0, blur, -sd);\n"
            + "    half a = half(alpha * t * t);\n"
            + "    return half4(0.0, 0.0, 0.0, a);\n"
            + "}\n";

    private final WeakReference<ViewGroup> mPagerRef;
    private WeakReference<ViewGroup> mTabRowRef;
    private final float mDensity;
    private final int mPad;
    private boolean mNight;

    private final RenderNode mNode = new RenderNode("wxDroplet");

    private final RenderNode mBackdropNode = new RenderNode("wxDropletBackdrop");
    private RenderEffect mBackdropEffect;

    private RuntimeShader mLens;
    private RuntimeShader mInnerShader;

    private final Paint mWash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPressTint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHighlight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mInnerShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mClip = new Path();
    private final Paint mPillSurface = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final int[] mTmp = new int[2];
    private final int[] mSelf = new int[2];
    private final int[] mSrc = new int[2];
    private WeakReference<View> mPillRef = new WeakReference<>(null);

    void setPill(View pill) {
        mPillRef = new WeakReference<>(pill);
    }

    private static final android.graphics.PorterDuffXfermode SRC_ATOP =
            new android.graphics.PorterDuffXfermode(
                    android.graphics.PorterDuff.Mode.SRC_ATOP);
    private final Paint mAccent = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int mAccentCache;

    private int accentColour(ViewGroup tabRow) {
        for (int i = 0; i < tabRow.getChildCount(); i++) {
            View tab = tabRow.getChildAt(i);
            if (!tab.isSelected()) {
                continue;
            }
            int c = firstLabelColour(tab, 0);

            if (c != 0 && !isNeutral(c)) {
                mAccentCache = c;
                return c;
            }
        }
        return mAccentCache != 0 ? mAccentCache : 0xFF07C160;
    }

    private static boolean isNeutral(int c) {
        int r = (c >> 16) & 0xFF;
        int g = (c >> 8) & 0xFF;
        int b = c & 0xFF;
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        return max - min < 24;
    }

    private int firstLabelColour(View v, int depth) {
        if (depth > 4 || v.getVisibility() != VISIBLE) {
            return 0;
        }
        if (v instanceof android.widget.TextView) {
            android.widget.TextView tv = (android.widget.TextView) v;
            if (tv.getBackground() == null && tv.getText() != null
                    && tv.getText().length() > 0) {
                return tv.getCurrentTextColor() | 0xFF000000;
            }
            return 0;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                int c = firstLabelColour(g.getChildAt(i), depth + 1);
                if (c != 0) {
                    return c;
                }
            }
        }
        return 0;
    }

    private void drawTab(Canvas c, View tab, int accent) {
        if (tab.getVisibility() != VISIBLE
                || tab.getWidth() <= 0 || tab.getHeight() <= 0) {
            return;
        }
        if (tab.isSelected()) {

            tab.draw(c);
            return;
        }
        int w = tab.getWidth();
        int h = tab.getHeight();

        float pad = h * 0.5f;
        int l = c.saveLayer(-pad, -pad, w + pad, h + pad, null);
        tab.draw(c);
        mAccent.setColor(accent);
        mAccent.setXfermode(SRC_ATOP);
        c.drawRect(-pad, -pad, w + pad, h + pad, mAccent);
        mAccent.setXfermode(null);
        c.restoreToCount(l);

        if (tab instanceof ViewGroup) {
            mBadgeCount = 0;
            collectBadges((ViewGroup) tab, 0f, 0f, 0);
            if (mBadgeCount > 0) {
                int s = c.save();
                mBadgeClip.reset();
                for (int i = 0; i < mBadgeCount; i++) {
                    android.graphics.RectF r = mBadges.get(i);
                    float rr = r.height() * 0.5f;
                    mBadgeClip.addRoundRect(r, rr, rr, Path.Direction.CW);
                }
                c.clipPath(mBadgeClip);
                tab.draw(c);
                c.restoreToCount(s);
            }
        }
    }

    private static boolean ownsItsColour(View v) {
        HostApp app = LiquidGlassModule.app();
        if (app != null && app.isTabIconClass(v.getClass().getName())) {
            return false;
        }
        return !(v instanceof android.widget.TextView && v.getBackground() == null);
    }

    private final java.util.ArrayList<android.graphics.RectF> mBadges =
            new java.util.ArrayList<>(4);
    private int mBadgeCount;
    private final Path mBadgeClip = new Path();

    private void addBadge(float l, float t, float r, float b) {
        if (mBadgeCount == mBadges.size()) {
            mBadges.add(new android.graphics.RectF());
        }
        mBadges.get(mBadgeCount++).set(l, t, r, b);
    }

    private void collectBadges(ViewGroup parent, float ox, float oy, int depth) {
        if (depth > 4) {
            return;
        }
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child.getVisibility() != VISIBLE
                    || child.getWidth() <= 0 || child.getHeight() <= 0) {
                continue;
            }

            float cx = ox + child.getLeft() + child.getTranslationX();
            float cy = oy + child.getTop() + child.getTranslationY();
            if (child instanceof ViewGroup && ((ViewGroup) child).getChildCount() > 0) {
                collectBadges((ViewGroup) child, cx, cy, depth + 1);
            } else if (ownsItsColour(child) && !child.willNotDraw()) {
                addBadge(cx, cy, cx + child.getWidth(), cy + child.getHeight());
            }
        }
    }

    private static float contentHalfHeight(ViewGroup tabRow) {
        if (tabRow == null || tabRow.getChildCount() == 0) {
            return 0f;
        }
        View tab = TabBarBridge.tabAt(tabRow, 0);
        if (tab == null || tab.getHeight() <= 0) {
            return 0f;
        }
        float centre = tab.getHeight() * 0.5f;
        if (!(tab instanceof ViewGroup) || ((ViewGroup) tab).getChildCount() == 0) {
            return centre;
        }
        View content = ((ViewGroup) tab).getChildAt(0);

        if (content.getVisibility() != VISIBLE || content.getHeight() <= 0
                || (content.getTop() <= 1
                && content.getBottom() >= tab.getHeight() - 1)) {
            return -1f;
        }
        return Math.max(centre - content.getTop(),
                content.getTop() + content.getHeight() - centre);
    }

    private float mProgress;

    DropletPanel(Context ctx, ViewGroup pager, ViewGroup tabRow,
                 float density, boolean night) {
        super(ctx);
        mPagerRef = new WeakReference<>(pager);
        mTabRowRef = new WeakReference<>(tabRow);
        mDensity = density;
        mPad = Math.round(AMOUNT_DP * density) + Math.round(density * 4f);

        if (Build.VERSION.SDK_INT >= LiquidGlassPanel.LENS_MIN_SDK) {
            try {
                mLens = new RuntimeShader(LENS_SHADER);
                mInnerShader = new RuntimeShader(INNER_SHADOW_SHADER);
                ColorMatrix saturation = new ColorMatrix();
                saturation.setSaturation(BACKDROP_SATURATION);
                RenderEffect saturate = RenderEffect.createColorFilterEffect(
                        new ColorMatrixColorFilter(saturation));
                float blur = BACKDROP_BLUR_DP * density;
                mBackdropEffect = RenderEffect.createBlurEffect(
                        blur, blur, saturate, Shader.TileMode.CLAMP);
            } catch (Throwable t) {
                mLens = null;
                LiquidGlassModule.logErr("droplet shader rejected", t);
            }
        }
        setTheme(night);
        mPressTint.setColor(0x08000000);
        mHighlight.setStyle(Paint.Style.STROKE);
        mHighlight.setStrokeWidth(density);
        mHighlight.setColor(0x1FFFFFFF);
        mInnerShadow.setStyle(Paint.Style.FILL);
        setWillNotDraw(false);
    }

    void setTheme(boolean night) {
        mNight = night;

        mPillSurface.setColor(night ? 0x662C2C2E : 0x66F2F2F7);
        mWash.setColor(night ? 0x1AFFFFFF : 0x1A000000);
        invalidate();
    }

    void setTabRow(ViewGroup tabRow) {
        mTabRowRef = new WeakReference<>(tabRow);
        invalidate();
    }

    void setProgress(float p) {
        if (mProgress != p) {
            mProgress = p;
            invalidate();
        }
    }

    void refresh() {
        if (mProgress > 0.01f) {
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        mClip.reset();
        float r = h * 0.5f;
        mClip.addRoundRect(0, 0, w, h, r, r, Path.Direction.CW);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float radius = h * 0.5f;
        float p = mProgress;

        boolean drewLens = false;
        if (mLens != null && p > 0.01f && canvas.isHardwareAccelerated()) {
            try {
                drewLens = drawLens(canvas, w, h, radius, p);
            } catch (Throwable t) {
                mLens = null;
                LiquidGlassModule.logErr("droplet lens failed", t);
            }
        }

        if (!drewLens) {
            drawSurfaceTints(canvas, 0f, 0f, w, h, radius, p);
            drawRestingTab(canvas);
        }
        if (p > 0f) {
            mHighlight.setAlpha(Math.round(0x1F * p));
            float half = mHighlight.getStrokeWidth() * 0.5f;
            canvas.drawRoundRect(half, half, w - half, h - half,
                    radius - half, radius - half, mHighlight);

            float inner = 8f * mDensity * p;
            if (inner > 0.5f && mInnerShader != null
                    && canvas.isHardwareAccelerated()) {
                mInnerShader.setFloatUniform("size", w, h);
                mInnerShader.setFloatUniform("radius", radius);
                mInnerShader.setFloatUniform("blur", inner);
                mInnerShader.setFloatUniform("alpha", 0.15f * p);
                mInnerShadow.setShader(mInnerShader);
                mInnerShadow.setAlpha(255);
                canvas.drawRoundRect(0, 0, w, h, radius, radius, mInnerShadow);
            }
        }
    }

    private void drawSurfaceTints(Canvas canvas, float left, float top,
                                  float right, float bottom, float radius, float p) {

        int restingAlpha = mNight ? 0x1A : 0x0D;
        int washAlpha = Math.round(restingAlpha * (1f - p));
        if (washAlpha > 0) {
            mWash.setAlpha(washAlpha);
            canvas.drawRoundRect(left, top, right, bottom, radius, radius, mWash);
        }
        int pressAlpha = Math.round(0x08 * p);
        if (pressAlpha > 0) {
            mPressTint.setAlpha(pressAlpha);
            canvas.drawRoundRect(left, top, right, bottom,
                    radius, radius, mPressTint);
        }
    }

    private void drawRestingTab(Canvas canvas) {
        ViewGroup tabRow = mTabRowRef.get();
        int index = TabBarBridge.selectedIndex(tabRow);
        View tab = TabBarBridge.tabAt(tabRow, index);
        if (tab == null || tab.getVisibility() != VISIBLE
                || !ViewGeom.unscaledScreenPos(this, mSelf)
                || !ViewGeom.unscaledScreenPos(tab, mSrc)) {
            return;
        }
        int save = canvas.save();
        canvas.translate(mSrc[0] - mSelf[0], mSrc[1] - mSelf[1]);
        tab.draw(canvas);
        canvas.restoreToCount(save);
    }

    private void recordBlurredBackdrop(int nw, int nh, int[] self) {
        ViewGroup pager = mPagerRef.get();
        if (pager == null) {
            return;
        }
        mBackdropNode.setPosition(0, 0, nw, nh);
        RecordingCanvas c = mBackdropNode.beginRecording(nw, nh);
        try {
            Backdrop.draw(c, pager, mNight, self[0] - mPad, self[1] - mPad, nw, nh);
        } finally {
            mBackdropNode.endRecording();
        }
        mBackdropNode.setRenderEffect(mBackdropEffect);
    }

    private void paintBackdrop(Canvas c, int nw, int nh, int[] self,
                               float p, float viewScale) {
        ViewGroup tabRow = mTabRowRef.get();
        int[] src = mSrc;

        int pageSave = c.save();
        if (Math.abs(viewScale - 1f) > 0.001f) {
            c.scale(1f / viewScale, 1f / viewScale,
                    nw * 0.5f, nh * 0.5f);
        }
        c.drawRenderNode(mBackdropNode);
        c.restoreToCount(pageSave);

        float radius = (nh - mPad * 2) * 0.5f;
        c.drawRoundRect(mPad, mPad, nw - mPad, nh - mPad,
                radius, radius, mPillSurface);

        View pill = mPillRef.get();
        if (tabRow != null && ViewGeom.unscaledScreenPos(tabRow, src)) {
            int save = c.save();
            if (Math.abs(viewScale - 1f) > 0.001f) {
                c.scale(1f / viewScale, 1f / viewScale,
                        nw * 0.5f, nh * 0.5f);
            }
            c.translate(mPad - (self[0] - src[0]), mPad - (self[1] - src[1]));
            if (pill instanceof LiquidGlassPanel
                    && ViewGeom.unscaledScreenPos(pill, mTmp)) {
                int ps = c.save();
                c.translate(mTmp[0] - src[0], mTmp[1] - src[1]);
                ((LiquidGlassPanel) pill).drawEmbedded(c);
                c.restoreToCount(ps);
            }
            c.restoreToCount(save);
        }

        drawSurfaceTints(c, mPad, mPad, nw - mPad, nh - mPad, radius, p);

        if (tabRow != null && ViewGeom.unscaledScreenPos(tabRow, src)) {
            int save = c.save();

            if (Math.abs(viewScale - 1f) > 0.001f) {
                c.scale(1f / viewScale, 1f / viewScale,
                        nw * 0.5f, nh * 0.5f);
            }
            c.translate(mPad - (self[0] - src[0]), mPad - (self[1] - src[1]));

            float scale = 1f + TAB_ZOOM * p;
            int accent = accentColour(tabRow);
            for (int i = 0; i < tabRow.getChildCount(); i++) {
                View tab = tabRow.getChildAt(i);
                if (tab.getVisibility() != VISIBLE) {
                    continue;
                }
                int ts = c.save();
                c.scale(scale, scale,
                        tab.getLeft() + tab.getWidth() * 0.5f,
                        tab.getTop() + tab.getHeight() * 0.5f);
                c.translate(tab.getLeft(), tab.getTop());

                drawTab(c, tab, accent);
                c.restoreToCount(ts);
            }
            c.restoreToCount(save);
        }
    }

    private boolean drawLens(Canvas canvas, int w, int h, float radius, float p) {
        ViewGroup pager = mPagerRef.get();
        ViewGroup tabRow = mTabRowRef.get();
        if (pager == null) {
            return false;
        }

        int nw = w + mPad * 2;
        int nh = h + mPad * 2;
        mNode.setPosition(0, 0, nw, nh);

        int[] self = mSelf;
        if (!ViewGeom.unscaledScreenPos(this, self)) {
            return false;
        }

        float viewScale = ViewGeom.cumulativeScale(this);
        recordBlurredBackdrop(nw, nh, self);

        RecordingCanvas rc = mNode.beginRecording(nw, nh);
        try {
            paintBackdrop(rc, nw, nh, self, p, viewScale);
        } finally {
            mNode.endRecording();
        }

        mLens.setFloatUniform("size", w, h);
        mLens.setFloatUniform("offset", -mPad, -mPad);
        mLens.setFloatUniform("cornerRadii", radius, radius, radius, radius);

        float band = REFRACTION_DP * mDensity;
        float half = contentHalfHeight(tabRow);
        if (half > 0f) {
            float scale = ViewGeom.cumulativeScale(this);
            float contentSafe = Math.max(0f,
                    h * 0.5f - half * (1f + TAB_ZOOM * p) / scale);

            float preferred = Math.min(band, h * REFRACTION_FRACTION);
            band = Math.min(band, Math.max(contentSafe, preferred));
        } else if (LiquidGlassModule.app() == HostApp.QQ) {

            band = Math.min(band, h * REFRACTION_FRACTION);
        }
        mLens.setFloatUniform("refractionHeight", band * p);
        mLens.setFloatUniform("refractionAmount", -band * (AMOUNT_DP / REFRACTION_DP) * p);

        mLens.setFloatUniform("depthEffect", 0f);
        mLens.setFloatUniform("chromaticAberration", ABERRATION);
        mNode.setRenderEffect(
                RenderEffect.createRuntimeShaderEffect(mLens, "content"));

        canvas.save();
        canvas.clipPath(mClip);
        canvas.translate(-mPad, -mPad);
        canvas.drawRenderNode(mNode);
        canvas.restore();
        return true;
    }
}
