package com.stay.liquidglass.hook.glasmio

internal object ExternalGlassScene {
    @Volatile var external = false
    private fun highlight(source: String, mask: String) = source.replace(
        "nativeVibrantColorMatrix(float4(0.0, 0.0, 0.0, $mask), actual)",
        "float4(clamp($mask * nativeVibrantBias.r, 0.0, 1.0))"
    )

    @JvmStatic fun program(regular: String, overlay: String): String {
        if (!external) return regular
        return highlight(overlay, "highlightMask").replace(
            "nativeGlassBackgroundCompletion(covered, original, originalFace, key, 1.0, -.3)",
            "nativeGlassBackgroundCompletion(covered, original, originalFace, key * (1.0 - coverage), 1.0, -.3)"
        )
    }

    private const val IDLE =
        "body = float4(dot(lensIdleRow0, straight), dot(lensIdleRow1, straight), dot(lensIdleRow2, straight), 1.0);"
    private const val PORTAL_SCENE = """
float4 nativeControlArtwork(float2 p, float3 field) {
    float4 map = nativeControlMap(field, lensPortal.x);
    if (map.b <= 0.0) return float4(0.0);
    float2 q = p + map.rg * lensPortal.y;
    float3 portalField = all(equal(q, p)) ? field : glassField(q, 0.0);
    return nativeControlPortal(q, portalField) * map.b;
}
float4 nativeControlBeforeForeground(float2 p) {
    return nativeControlArtwork(p, glassField(p, 0.0));
}
"""
    private const val RING = """
    if (f.x > max(lensScale, 17.0 * lensDensity)) return half4(0.0);
    float ring = 0.0;
    if (f.x > -21.0 * lensDensity && lensRingOpacity > 0.0) {
        float d = glassDistance(p - float2(0.0, 8.0 * lensDensity));
        float falloff = .7071067811865476 / (3.0 * lensDensity);
        ring = clamp(nativeGaussianTail(d * falloff)
            - nativeGaussianTail((d + 4.0 * lensDensity) * falloff), 0.0, 1.0) * lensRingOpacity;
    }
    if (f.x > lensScale) return half4(0.0, 0.0, 0.0, ring);
    """

    private const val FINISH = """
float galleryDepth(float distance, float height) {
    float u = clamp(-distance / max(height, .000001), 0.0, 1.0);
    return 1.0 - sqrt(u * (2.0 - u));
}
float4 galleryFinish(float2 p, float3 f, float coverage) {
    float lift = lensMaterialOpacity;
    float weight = lift * lift * (3.0 - 2.0 * lift);
    if (coverage <= 0.0 || weight <= 0.0) return float4(0.0);
    float2 q = p + f.yz * (lensInner.y * galleryDepth(f.x, lensInner.x));
    float3 below = all(equal(q,p)) ? f : glassField(q, 0.0);
    q += below.yz * (lensBelowAmount * lift * galleryDepth(below.x, 36.0 * lensDensity));
    return nativeAtlasBilinear(lensOrigin + mix(p,q,weight), 0) * (weight * coverage);
}
"""
    private const val COMPOSITE = """
    float coverage = nativeControlCoverage(f);
    float spectral = coverage * clamp(1.0 + 5.0 * f.x / max(size.y, .000001), 0.0, 1.0);
    float4 result = foreground + actual * (1.0 - spectral);
    float shift = lensDensity * lensMaterialProgress;
    float inner = 0.0;
    if (shift > 0.0 && f.x > -13.0 * shift) {
        float innerD = glassDistance(p - float2(0.0, 7.0 * shift));
        inner = (1.0 - nativeGaussianTail(innerD / (3.0 * shift))) * .06 * lensMaterialOpacity * coverage;
    }
    float shade = ring + (1.0 - ring) * inner;
    result = nativeControlOver(result, float4(0.0, 0.0, 0.0, shade));
    result = nativeControlOver(result, galleryFinish(p, f, coverage));
    """

    private fun String.section(start: String, end: String, replacement: String): String? {
        val first = indexOf(start)
        if (first < 0) return null
        val last = indexOf(end, first + start.length)
        if (last < 0) return null
        return replaceRange(first, last, replacement)
    }

    @JvmStatic fun control(source: String): String {
        if (!external || "uniform float4 lensIdleRow2;" !in source) return source
        val row = "float4 straight = float4(sampled.rgb / max(sampled.a, .000001), 1.0);\n        "
        var shader = source.replace(row + IDLE, row + IDLE.removeSuffix("1.0);") + "sampled.a);")
        if ("float4 nativeControlIdentityCapture(" !in shader) return shader
        if ("float4 nativeControlSmallForeground(" in shader) return source
        val output = "return half4(nativeAtlasEncodeRelative(result, source));"
        val consumer = "half4 main(float2 coordinate)" in shader
        if (consumer && output !in shader) return source
        val sampled = "float nativeControlBackgroundAlpha(" in shader
        if (sampled) {
            shader = shader.section("float nativeControlBackgroundAlpha(", "float4 nativeControlForegroundSource(", "")
                ?.section("float4 source = nativeAtlasBilinear(lensOrigin + p, 0);",
                    "float4 actual = nativeControlForegroundSource(p);", RING) ?: return source
        } else {
            val artwork = "return nativeAtlasBilinear(lensOrigin + q, 1) * map.b;"
            if (artwork !in shader) return source
            shader = shader.section("float4 nativeControlBelow(", "float4 nativeControlResting(", PORTAL_SCENE)
                ?.replace(artwork, "return nativeAtlasBilinear(lensOrigin + q, 1);") ?: return source
            if (!consumer) return shader
            shader = shader.section("float3 f;\n    float4 source, original;", "float4 foreground = ",
                "float3 f = glassField(p, 0.0);${RING}float4 actual = nativeControlArtwork(p, f);\n    ")
                ?: return source
        }
        shader = shader.section("actual = nativeControlOver(nativeControlIdentityCapture(foreground, actual), actual);",
            "float3 fieldFull =", COMPOSITE) ?: return source
        val thumbShadow = shader.lastIndexOf("if (lensSliderShadow > 0.0) {")
        val end = shader.indexOf(output)
        if (thumbShadow < shader.indexOf(COMPOSITE) || thumbShadow >= end) return source
        return highlight(shader.replaceRange(thumbShadow, end + output.length,
            "return half4(nativeAtlasEncode(result));"), "mask")
            .replace("half4 main(float2 coordinate)", FINISH + "half4 main(float2 coordinate)")
    }
}
