package dev.xenon.reborn.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.xenon.reborn.XenonClient;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.DiscordRPC;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.joml.Matrix3x2fStack;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Your Discord display name and profile picture, read from the Discord app running on this computer
 * (the same local connection Rich Presence uses; nothing is logged in to and no token is touched).
 * The picture is fetched from Discord's public CDN and drawn as a smooth circle at the exact pixel size it shows at.
 */
public final class DiscordProfile {
    private DiscordProfile() {}

    public record User(String id, String username, String globalName, String avatar, String discriminator) {
        public String displayName() { return globalName != null && !globalName.isBlank() ? globalName : username; }
    }

    private static volatile User user;
    private static volatile int[] src; // ARGB, premultiplied, srcSize x srcSize
    private static volatile int srcSize, srcVersion;
    private static volatile boolean busy;
    private static volatile long nextTry;

    private static Identifier tex;
    private static int texSize, texVersion = -1;

    public static User user() { return user; }

    /** Takes the user out of Discord's READY message (sent by DiscordRPC or by {@link #request()}). */
    public static void onReady(JsonObject ready) {
        try {
            JsonObject d = ready.getAsJsonObject("data");
            JsonObject u = d == null ? null : d.getAsJsonObject("user");
            if (u == null) return;
            User nu = new User(str(u, "id"), str(u, "username"), str(u, "global_name"), str(u, "avatar"), str(u, "discriminator"));
            if (nu.id() == null || !nu.id().matches("\\d{5,25}") || nu.username() == null) return;
            User old = user;
            user = nu;
            if (old == null || !java.util.Objects.equals(old.avatar(), nu.avatar()) || !old.id().equals(nu.id()) || src == null) download(nu);
        } catch (Exception e) {
            XenonClient.failed("reading the Discord profile", e);
        }
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }

    /**
     * Called while the menu is open. With Rich Presence on, its connection already delivers the profile;
     * otherwise ask Discord once in the background (a hello and goodbye, nothing is shown in your status).
     */
    public static void request() {
        if (user != null || busy || System.currentTimeMillis() < nextTry) return;
        if (ModuleManager.get(DiscordRPC.class).isEnabled()) return;
        busy = true;
        nextTry = System.currentTimeMillis() + 60_000; // Discord not running: try again in a minute
        Thread t = new Thread(() -> {
            try {
                JsonObject ready = DiscordRPC.helloOnce();
                if (ready != null) onReady(ready);
            } finally {
                busy = false;
            }
        }, "Love Macros Discord profile");
        t.setDaemon(true);
        t.start();
    }

    private static void download(User u) {
        Thread t = new Thread(() -> {
            String url;
            if (u.avatar() != null && u.avatar().matches("(a_)?[0-9a-f]{16,64}"))
                url = "https://cdn.discordapp.com/avatars/" + u.id() + "/" + u.avatar() + ".png?size=128";
            else { // no picture set: Discord's default one for this account
                long idx = u.discriminator() == null || u.discriminator().equals("0")
                        ? (Long.parseUnsignedLong(u.id()) >>> 22) % 6
                        : Integer.parseInt(u.discriminator().replaceAll("\\D", "0")) % 5;
                url = "https://cdn.discordapp.com/embed/avatars/" + idx + ".png";
            }
            try {
                HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();
                HttpResponse<InputStream> r = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(12))
                        .header("User-Agent", "Love-Macros").GET().build(), HttpResponse.BodyHandlers.ofInputStream());
                if (r.statusCode() != 200) { r.body().close(); return; }
                try (InputStream in = r.body(); NativeImage img = NativeImage.read(in)) {
                    int w = img.getWidth(), h = img.getHeight(), s = Math.min(w, h), ox = (w - s) / 2, oy = (h - s) / 2;
                    int[] px = new int[s * s];
                    for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) {
                        int c = img.getColorArgb(ox + x, oy + y);
                        int a = c >>> 24;
                        px[y * s + x] = (a << 24) | ((((c >> 16) & 255) * a / 255) << 16) | ((((c >> 8) & 255) * a / 255) << 8) | ((c & 255) * a / 255);
                    }
                    srcSize = s;
                    src = px;
                    srcVersion++;
                }
            } catch (Exception e) {
                XenonClient.LOGGER.info("Love Macros: couldn't load the Discord profile picture ({})", e.toString());
            }
        }, "Love Macros Discord avatar");
        t.setDaemon(true);
        t.start();
    }

    /** Draws the picture as a circle at design-space (x, y, size). Returns false if there is no picture yet. */
    public static boolean drawAvatar(DrawContext ctx, float x, float y, float size) {
        float ps = UI.pixelScale();
        int p = Math.max(4, Math.round(size * ps));
        Identifier id = texture(p);
        if (id == null) return false;
        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        m.scale(1f / ps, 1f / ps);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, id, Math.round(x * ps), Math.round(y * ps), 0, 0, p, p, p, p, p, p, UI.a(0xFFFFFFFF));
        m.popMatrix();
        return true;
    }

    /** The picture area-averaged to exactly p x p pixels with an anti-aliased round mask. Render thread only. */
    private static Identifier texture(int p) {
        int[] s = src;
        if (s == null) return null;
        if (tex != null && texSize == p && texVersion == srcVersion) return tex;
        int n = srcSize;
        NativeImage out = new NativeImage(p, p, true);
        float sc = n / (float) p, r = p / 2f;
        for (int oy = 0; oy < p; oy++) for (int ox = 0; ox < p; ox++) {
            float x0 = ox * sc, x1 = x0 + sc, y0 = oy * sc, y1 = y0 + sc;
            float ar = 0, ag = 0, ab = 0, aa = 0, wsum = 0;
            for (int yy = (int) y0; yy < Math.min(n, (int) Math.ceil(y1)); yy++) {
                float wy = Math.min(yy + 1, y1) - Math.max(yy, y0);
                for (int xx = (int) x0; xx < Math.min(n, (int) Math.ceil(x1)); xx++) {
                    float wgt = wy * (Math.min(xx + 1, x1) - Math.max(xx, x0));
                    int c = s[yy * n + xx];
                    ar += ((c >> 16) & 255) * wgt; ag += ((c >> 8) & 255) * wgt; ab += (c & 255) * wgt; aa += (c >>> 24) * wgt; wsum += wgt;
                }
            }
            float dx = ox + 0.5f - r, dy = oy + 0.5f - r;
            float mask = Math.max(0, Math.min(1, r - (float) Math.sqrt(dx * dx + dy * dy) + 0.5f));
            if (wsum <= 0 || aa <= 0 || mask <= 0) { out.setColorArgb(ox, oy, 0); continue; }
            float al = aa / wsum / 255f;
            // un-premultiply for the texture
            int R = Math.min(255, Math.round(ar / aa * 255)), G = Math.min(255, Math.round(ag / aa * 255)), B = Math.min(255, Math.round(ab / aa * 255));
            out.setColorArgb(ox, oy, (Math.round(al * mask * 255) << 24) | (R << 16) | (G << 8) | B);
        }
        var tm = MinecraftClient.getInstance().getTextureManager();
        if (tex != null) tm.destroyTexture(tex);
        tex = Identifier.of(dev.xenon.reborn.XenonClient.MOD_ID, "dynamic/discord_avatar_" + p + "_" + srcVersion);
        tm.registerTexture(tex, new NativeImageBackedTexture(tex::toString, out));
        texSize = p;
        texVersion = srcVersion;
        return tex;
    }
}
