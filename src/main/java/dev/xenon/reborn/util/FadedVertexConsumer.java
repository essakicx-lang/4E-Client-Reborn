package dev.xenon.reborn.util;

import net.minecraft.client.render.VertexConsumer;

/** Passes vertices through, with every colour's alpha multiplied by {@code alpha}. For see-through block models. */
public final class FadedVertexConsumer implements VertexConsumer {
    private final VertexConsumer out;
    private final float alpha;

    public FadedVertexConsumer(VertexConsumer out, float alpha) { this.out = out; this.alpha = alpha; }

    private int fade(int a) { return Math.max(0, Math.min(255, Math.round(a * alpha))); }

    @Override public VertexConsumer vertex(float x, float y, float z) { out.vertex(x, y, z); return this; }
    @Override public VertexConsumer color(int r, int g, int b, int a) { out.color(r, g, b, fade(a)); return this; }
    @Override public VertexConsumer color(int argb) { out.color(fade(argb >>> 24) << 24 | argb & 0xFFFFFF); return this; }
    @Override public VertexConsumer texture(float u, float v) { out.texture(u, v); return this; }
    @Override public VertexConsumer overlay(int u, int v) { out.overlay(u, v); return this; }
    @Override public VertexConsumer light(int u, int v) { out.light(u, v); return this; }
    @Override public VertexConsumer normal(float x, float y, float z) { out.normal(x, y, z); return this; }
    @Override public VertexConsumer lineWidth(float w) { out.lineWidth(w); return this; }
}
