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
import android.view.ViewTreeObserver;

import java.lang.ref.WeakReference;

final class LiquidGlassPanel extends View {

    static final int MIN_SDK = 31;

    static final int LENS_MIN_SDK = 33;

    private static final float REFRACTION_DP = 24f;

    private static final float BLUR_DP = 4f;

    private static final float SATURATION = 1.5f;

    static final String SDF_SOURCE = ""
            + "float radiusAt(float2 coord, float4 radii) {\n"
            + "    if (coord.x >= 0.0) {\n"
            + "        if (coord.y <= 0.0) return radii.y; else return radii.z;\n"
            + "    } else {\n"
            + "        if (coord.y <= 0.0) return radii.x; else return radii.w;\n"
            + "    }\n"
            + "}\n"
            + "float sdRoundedRect(float2 coord, float2 halfSize, float radius) {\n"
            + "    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));\n"
            + "    float outside = length(max(cornerCoord, 0.0)) - radius;\n"
            + "    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);\n"
            + "    return outside + inside;\n"
            + "}\n"
            + "float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {\n"
            + "    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));\n"
            + "    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {\n"
            + "        return sign(coord) * normalize(max(cornerCoord, 0.0));\n"
            + "    } else {\n"
            + "        float gradX = step(cornerCoord.y, cornerCoord.x);\n"
            + "        return sign(coord) * float2(gradX, 1.0 - gradX);\n"
            + "    }\n"
            + "}\n";

    private static final String LENS_SHADER = ""
            + "uniform shader content;\n"
            + "uniform float2 size;\n"
            + "uniform float2 offset;\n"
            + "uniform float4 cornerRadii;\n"
            + "uniform float refractionHeight;\n"
            + "uniform float refractionAmount;\n"
            + "uniform float depthEffect;\n"
            + SDF_SOURCE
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
            + "    return content.eval(refractedCoord);\n"
            + "}\n";

    private final WeakReference<ViewGroup> mBackdropRef;
    private final float mDensity;
    private final int mPad;

    private final RenderNode mNode = new RenderNode("wxLiquidGlass");

    private final RenderNode mEmbeddedNode = new RenderNode("wxLiquidGlassEmbedded");

    private final int[] mSelf = new int[2];
    private final int[] mProbe = new int[2];

    private final int[] mCapturedAt = new int[2];
    private float mCapturedScale;
    private boolean mCaptured;
    private boolean mRecapturedLastFrame;
    private RuntimeShader mLens;
    private RenderEffect mChain;
    private int mChainW;
    private int mChainH;
    private final RenderEffect mSaturate;

    private static final String HIGHLIGHT_SHADER = ""
            + "uniform float2 size;\n"
            + "uniform float alpha;\n"
            + "uniform float radius;\n"
            + "uniform float2 position;\n"
            + "half4 main(float2 coord) {\n"
            + "    float dist = distance(coord, position);\n"
            + "    float intensity = smoothstep(radius, radius * 0.5, dist);\n"
            + "    half a = half(alpha * intensity);\n"
            + "    return half4(a, a, a, a);\n"
            + "}\n";

    private RuntimeShader mHighlightShader;
    private final Paint mBloom = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mWashPlus = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float mInteraction;
    private float mInteractionX;

    void setInteraction(float progress, float centreX) {
        if (mInteraction != progress || mInteractionX != centreX) {
            mInteraction = progress;
            mInteractionX = centreX;
            invalidate();
        }
    }

    private boolean mNight;
    private final Paint mSurfacePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mClip = new Path();

    private boolean mSupported = true;

    private final ViewTreeObserver.OnDrawListener mStaleCheck = () -> {
        if (backdropStale()) {
            invalidate();
        }
    };

    LiquidGlassPanel(Context ctx, ViewGroup backdrop, float density, boolean night) {
        super(ctx);
        mBackdropRef = new WeakReference<>(backdrop);
        mDensity = density;

        mPad = Math.round(REFRACTION_DP * density);

        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(SATURATION);
        mSaturate = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(cm));

        if (Build.VERSION.SDK_INT >= LENS_MIN_SDK) {
            try {
                mLens = new RuntimeShader(LENS_SHADER);
                mHighlightShader = new RuntimeShader(HIGHLIGHT_SHADER);
            } catch (Throwable t) {

                mLens = null;
                LiquidGlassModule.logErr("lens shader rejected", t);
            }
        }
        setTheme(night);
        setWillNotDraw(false);
    }

    void setTheme(boolean night) {
        mNight = night;
        mSurfacePaint.setColor(night ? 0x662C2C2E : 0x66F2F2F7);

        mHighlightPaint.setStyle(Paint.Style.STROKE);
        mHighlightPaint.setStrokeWidth(mDensity);
        mHighlightPaint.setColor(night ? 0x1FFFFFFF : 0x2EFFFFFF);
        invalidate();
    }

    boolean hasLens() {
        return mLens != null;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(
                MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY
                        ? MeasureSpec.getSize(widthSpec) : 0,
                MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY
                        ? MeasureSpec.getSize(heightSpec) : 0);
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

        mCaptured = true;
        ViewGeom.unscaledScreenPos(this, mCapturedAt);
        mCapturedScale = ViewGeom.cumulativeScale(this);
        drawPanel(canvas, w, h, h * 0.5f, mNode, mCapturedAt, mCapturedScale);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnDrawListener(mStaleCheck);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnDrawListener(mStaleCheck);
        super.onDetachedFromWindow();
    }

    private boolean backdropStale() {
        ViewGroup pager = mBackdropRef.get();
        if (!mSupported || pager == null || getWidth() <= 0 || getHeight() <= 0
                || !isShown() || getAlpha() == 0f || !pager.isShown()) {

            mCaptured = false;
            mRecapturedLastFrame = false;
            return false;
        }
        boolean stale = !mCaptured || !mRecapturedLastFrame || pager.isDirty();
        if (!stale) {
            ViewGeom.unscaledScreenPos(this, mProbe);
            stale = mProbe[0] != mCapturedAt[0] || mProbe[1] != mCapturedAt[1]
                    || ViewGeom.cumulativeScale(this) != mCapturedScale;
        }
        mRecapturedLastFrame = stale;
        return stale;
    }

    void drawEmbedded(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        ViewGeom.unscaledScreenPos(this, mSelf);
        drawPanel(canvas, w, h, h * 0.5f, mEmbeddedNode, mSelf, 1f);
    }

    private void drawPanel(Canvas canvas, int w, int h, float radius,
                           RenderNode node, int[] self, float captureScale) {
        if (mSupported && canvas.isHardwareAccelerated()) {
            try {
                drawGlass(canvas, w, h, radius, node, self, captureScale);
            } catch (Throwable t) {
                mSupported = false;
                LiquidGlassModule.logErr("glass draw failed, flat fallback", t);
            }
        }

        canvas.drawRoundRect(0, 0, w, h, radius, radius, mSurfacePaint);
        drawInteractiveHighlight(canvas, w, h, radius);
        float half = mHighlightPaint.getStrokeWidth() * 0.5f;
        canvas.drawRoundRect(half, half, w - half, h - half,
                radius - half, radius - half, mHighlightPaint);
    }

    private void drawInteractiveHighlight(Canvas canvas, int w, int h, float radius) {
        float p = mInteraction;
        if (p <= 0.01f) {
            return;
        }
        int save = canvas.save();
        canvas.clipPath(mClip);

        mWashPlus.setColor(0xFFFFFFFF);
        mWashPlus.setAlpha(Math.round(0x0F * p));
        mWashPlus.setBlendMode(android.graphics.BlendMode.PLUS);
        canvas.drawRect(0, 0, w, h, mWashPlus);

        if (mHighlightShader != null) {
            mHighlightShader.setFloatUniform("size", w, h);
            mHighlightShader.setFloatUniform("alpha", 0.12f * p);
            mHighlightShader.setFloatUniform("radius", Math.min(w, h) * 1.2f);
            mHighlightShader.setFloatUniform("position",
                    Math.max(0f, Math.min(mInteractionX, w)), h * 0.5f);
            mBloom.setShader(mHighlightShader);
            mBloom.setBlendMode(android.graphics.BlendMode.PLUS);
            canvas.drawRect(0, 0, w, h, mBloom);
        }
        canvas.restoreToCount(save);
    }

    private void drawGlass(Canvas canvas, int w, int h, float radius,
                           RenderNode node, int[] self, float captureScale) {
        ViewGroup pager = mBackdropRef.get();
        if (pager == null || pager.getWidth() <= 0) {
            return;
        }

        int nw = w + mPad * 2;
        int nh = h + mPad * 2;
        node.setPosition(0, 0, nw, nh);

        RecordingCanvas rc = node.beginRecording(nw, nh);
        try {

            if (Math.abs(captureScale - 1f) > 0.001f) {
                rc.scale(1f / captureScale, 1f / captureScale,
                        nw * 0.5f, nh * 0.5f);
            }
            Backdrop.draw(rc, pager, mNight, self[0] - mPad, self[1] - mPad, nw, nh);
        } finally {
            node.endRecording();
        }

        if (mChain == null || mChainW != w || mChainH != h) {
            float blur = BLUR_DP * mDensity;
            RenderEffect frost = RenderEffect.createBlurEffect(blur, blur, mSaturate,
                    Shader.TileMode.CLAMP);
            if (mLens != null) {
                mLens.setFloatUniform("size", w, h);
                mLens.setFloatUniform("offset", -mPad, -mPad);
                mLens.setFloatUniform("cornerRadii", radius, radius, radius, radius);
                mLens.setFloatUniform("refractionHeight", REFRACTION_DP * mDensity);

                mLens.setFloatUniform("refractionAmount", -REFRACTION_DP * mDensity);
                mLens.setFloatUniform("depthEffect", 0f);
                mChain = RenderEffect.createChainEffect(
                        RenderEffect.createRuntimeShaderEffect(mLens, "content"), frost);
            } else {
                mChain = frost;
            }
            mChainW = w;
            mChainH = h;
        }
        node.setRenderEffect(mChain);

        canvas.save();
        canvas.clipPath(mClip);
        canvas.translate(-mPad, -mPad);
        canvas.drawRenderNode(node);
        canvas.restore();
    }
}
