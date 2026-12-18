package dev.xenon.reborn.module.modules;

import com.google.gson.JsonObject;
import dev.xenon.reborn.XenonClient;
import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.setting.BooleanSetting;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * Discord Rich Presence over Discord's local IPC pipe (no extra libraries). Shows "Love Macros",
 * where you're playing and how long for. Runs on its own thread so the game never waits on Discord.
 */
public class DiscordRPC extends Module {
    /**
     * Discord application id. Discord shows the application's own name as the game, so this one still reads as the
     * app it was registered as; put the id of an app named "Love Macros" in config/love-macros-discord-id.txt to change it.
     */
    public static final String DEFAULT_APP_ID = "1580954509801164942";

    public final BooleanSetting showServer = add(new BooleanSetting("Show Server", true));
    public final BooleanSetting showModules = add(new BooleanSetting("Show Modules", true));
    public final BooleanSetting showTime = add(new BooleanSetting("Show Time", true));

    private Thread worker;
    private volatile boolean running;
    private final long started = System.currentTimeMillis() / 1000;

    public DiscordRPC() { super("DiscordRPC", "Shows Love Macros as your Discord status.", Category.XENON_PLUS); }

    private static String appId() {
        try {
            Path p = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("love-macros-discord-id.txt");
            if (Files.exists(p)) { String s = Files.readString(p).trim(); if (s.matches("\\d{15,21}")) return s; }
        } catch (IOException ignored) {}
        return DEFAULT_APP_ID;
    }

    @Override public void onEnable() {
        running = true;
        worker = new Thread(this::loop, "Love Macros Discord RPC");
        worker.setDaemon(true);
        worker.start();
    }

    @Override public void onDisable() {
        running = false;
        if (worker != null) worker.interrupt();
    }

    // ------------------------------------------------------------------ IPC

    private interface Pipe extends AutoCloseable {
        void write(byte[] b) throws IOException;
        byte[] read(int n) throws IOException;
        void close() throws IOException;
    }

    private static Pipe open() {
        for (int i = 0; i < 10; i++) {
            try {
                if (System.getProperty("os.name").toLowerCase().contains("win")) {
                    RandomAccessFile f = new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + i, "rw");
                    return new Pipe() {
                        public void write(byte[] b) throws IOException { f.write(b); }
                        public byte[] read(int n) throws IOException { byte[] b = new byte[n]; f.readFully(b); return b; }
                        public void close() throws IOException { f.close(); }
                    };
                }
                for (String dir : new String[]{System.getenv("XDG_RUNTIME_DIR"), System.getenv("TMPDIR"), "/tmp"}) {
                    if (dir == null) continue;
                    for (String sub : new String[]{"", "app/com.discordapp.Discord/", "snap.discord/"}) {
                        Path p = Path.of(dir, sub + "discord-ipc-" + i);
                        if (!Files.exists(p)) continue;
                        SocketChannel ch = SocketChannel.open(UnixDomainSocketAddress.of(p));
                        return new Pipe() {
                            public void write(byte[] b) throws IOException { ch.write(ByteBuffer.wrap(b)); }
                            public byte[] read(int n) throws IOException {
                                ByteBuffer buf = ByteBuffer.allocate(n);
                                while (buf.hasRemaining()) if (ch.read(buf) < 0) throw new IOException("closed");
                                return buf.array();
                            }
                            public void close() throws IOException { ch.close(); }
                        };
                    }
                }
            } catch (IOException ignored) {}
        }
        return null;
    }

    private static void send(Pipe p, int op, JsonObject payload) throws IOException {
        byte[] json = payload.toString().getBytes(StandardCharsets.UTF_8);
        ByteBuffer b = ByteBuffer.allocate(8 + json.length).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(op).putInt(json.length).put(json);
        p.write(b.array());
    }

    /** Reads one message; returns its JSON, or null if it wasn't JSON we could read. */
    private static JsonObject readFrame(Pipe p) throws IOException {
        ByteBuffer h = ByteBuffer.wrap(p.read(8)).order(ByteOrder.LITTLE_ENDIAN);
        h.getInt();
        int len = h.getInt();
        if (len <= 0 || len >= 1 << 20) throw new IOException("bad frame length " + len);
        byte[] body = p.read(len);
        try {
            return com.google.gson.JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static JsonObject handshake(Pipe p, String id) throws IOException {
        JsonObject hs = new JsonObject();
        hs.addProperty("v", 1);
        hs.addProperty("client_id", id);
        send(p, 0, hs);
        return readFrame(p); // READY, with the signed-in user
    }

    /** Connects, says hello, reads READY and leaves again. Null if Discord isn't running. Used for the profile card. */
    public static JsonObject helloOnce() {
        String id = appId();
        try (Pipe p = open()) {
            if (p == null) return null;
            JsonObject ready = handshake(p, id);
            try { send(p, 2, new JsonObject()); } catch (IOException ignored) {} // CLOSE
            return ready;
        } catch (Exception e) {
            return null;
        }
    }

    private void loop() {
        String id = appId();
        if (id.isEmpty()) {
            XenonClient.LOGGER.warn("DiscordRPC: no Discord application id. Put it in config/love-macros-discord-id.txt");
            return;
        }
        while (running) {
            try (Pipe p = open()) {
                if (p == null) { Thread.sleep(15000); continue; }
                JsonObject ready = handshake(p, id);
                if (ready != null) dev.xenon.reborn.util.DiscordProfile.onReady(ready);
                while (running) {
                    send(p, 1, activity());
                    readFrame(p);
                    Thread.sleep(15000);
                }
                clear(p);
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                try { Thread.sleep(15000); } catch (InterruptedException ie) { return; }
            }
        }
    }

    private void clear(Pipe p) {
        try {
            JsonObject o = new JsonObject();
            o.addProperty("cmd", "SET_ACTIVITY");
            JsonObject args = new JsonObject();
            args.addProperty("pid", ProcessHandle.current().pid());
            o.add("args", args);
            o.addProperty("nonce", UUID.randomUUID().toString());
            send(p, 1, o);
        } catch (IOException ignored) {}
    }

    private JsonObject activity() {
        JsonObject act = new JsonObject();
        boolean streamer = ModuleManager.get(StreamerMode.class).isEnabled();
        String where;
        if (mc.world == null) where = "In the menus";
        else if (mc.getCurrentServerEntry() == null) where = "Singleplayer";
        else where = showServer.get() && !streamer ? "Playing on " + mc.getCurrentServerEntry().address : "Playing multiplayer";
        act.addProperty("details", where);
        if (showModules.get()) {
            int on = 0;
            for (Module m : ModuleManager.all()) if (m.isEnabled() && m.isVisible()) on++;
            act.addProperty("state", on + (on == 1 ? " module enabled" : " modules enabled"));
        }
        if (showTime.get()) {
            JsonObject ts = new JsonObject();
            ts.addProperty("start", started);
            act.add("timestamps", ts);
        }
        JsonObject assets = new JsonObject();
        assets.addProperty("large_image", "logo");
        assets.addProperty("large_text", "Love Macros v" + XenonClient.VERSION);
        act.add("assets", assets);

        JsonObject args = new JsonObject();
        args.addProperty("pid", ProcessHandle.current().pid());
        args.add("activity", act);
        JsonObject o = new JsonObject();
        o.addProperty("cmd", "SET_ACTIVITY");
        o.add("args", args);
        o.addProperty("nonce", UUID.randomUUID().toString());
        return o;
    }
}
