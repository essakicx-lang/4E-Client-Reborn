package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.XenonClient;
import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.setting.BooleanSetting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.scoreboard.Team;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.GameMode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Staff list for the HUD. Staff are the names on your list (config/love-macros-admins.txt, or .admin add in chat),
 * DonutSMP's own staff if Donut Staff List is on, plus, if Detect Ranks is on, anyone whose tab-list name carries a staff rank tag like [Admin] or [Mod].
 * Online status comes from the tab list.
 */
public class AdminList extends Module {
    public final BooleanSetting showOffline = add(new BooleanSetting("Show Offline", true));
    public final BooleanSetting detectRanks = add(new BooleanSetting("Detect Ranks", true));
    public final BooleanSetting donutStaff = add(new BooleanSetting("Donut Staff List", true));
    public final BooleanSetting alerts = add(new BooleanSetting("Join Alerts", true));
    public final BooleanSetting warnOnScreen = add(new BooleanSetting("Warn On Screen", true));
    public final BooleanSetting warnSound = add(new BooleanSetting("Warning Sound", true));

    public AdminList() { super("AdminList", "Shows which staff are online. Add names in chat with .admin add <name>.", Category.DONUT); }

    public static final Path FILE = dev.xenon.reborn.config.Config.dataFile("love-macros-admins.txt", "4e-admins.txt");

    /**
     * DonutSMP's staff (from the Petey+ addon's list, taken from donutsmpwiki.com), with the rank group each is in.
     * Minecraft names are unique, so these count on any server, but they only show on the card while online.
     */
    private static final Map<String, String> DONUT_STAFF = new HashMap<>();
    static {
        donut("Manager", "drdonutt", "archivepedro", "evify", "noahvdaa", "zababi", "0g9", "owen1212055");
        donut("Admin", "w1zox_", "itszdeath", "fluffymaster07", "gsmusie", "frwost");
        donut("Mod", "pastagamer", "bloodspulse", "showered", "munkerlich", "_chaon", "0gsummer");
        donut("Helper", "fallerfly", "bobisfound", "napooo_", "u_vv", "auzzitech", "zeef69", "frenk_btw", "ryuui_", "lzouzmp5",
                "dough4", "captainmoose35", "cryptodaveyt", "8d50", "auwill", "shyaly", "2dey", "m1xel79", "applynow");
    }
    private static void donut(String rank, String... names) { for (String n : names) DONUT_STAFF.put(n, rank); }

    /** One row of the list. {@code entry} is null when they are offline. */
    public record Staff(String name, String rank, int order, boolean listed, PlayerListEntry entry) {
        public boolean online() { return entry != null; }
        public boolean spectator() { return entry != null && entry.getGameMode() == GameMode.SPECTATOR; }
    }

    /** The latest thing a staff member did: joined, left, went into or out of spectator. */
    public record Change(String name, String rank, String what, boolean danger, long time) {}

    private final Map<String, String> names = new LinkedHashMap<>(); // lower case -> as typed
    private final Map<String, Long> changedAt = new HashMap<>();
    private Set<String> wasSpectating = new HashSet<>();
    private Change latest;
    private long fileTime = -1, nextFileCheck;
    private List<Staff> rows = List.of();
    private Set<String> wasOnline;
    private Object lastHandler;

    public List<Staff> rows() { return rows; }
    public Change latest() { return latest; }
    /** When this staff member last changed (for the pulse on their row), or 0. */
    public long changedAt(String name) { return changedAt.getOrDefault(name, 0L); }
    public Set<String> listed() { return Collections.unmodifiableSet(new LinkedHashSet<>(names.values())); }

    @Override public void onEnable() { wasOnline = null; latest = null; refresh(); }

    @Override public void onTick() { if (mc.player != null && mc.player.age % 10 == 0) refresh(); }

    private void refresh() {
        loadIfChanged();
        var nh = mc.getNetworkHandler();
        if (nh == null) { rows = List.of(); return; }
        if (nh != lastHandler) { lastHandler = nh; wasOnline = null; latest = null; changedAt.clear(); } // new server: don't alert for everyone already on
        Map<String, PlayerListEntry> tab = new HashMap<>();
        for (PlayerListEntry e : nh.getPlayerList()) tab.put(e.getProfile().name().toLowerCase(Locale.ROOT), e);

        Map<String, Staff> out = new LinkedHashMap<>();
        for (var n : names.entrySet()) {
            PlayerListEntry e = tab.get(n.getKey());
            String rank = e == null ? null : rankOf(e);
            out.put(n.getKey(), new Staff(e == null ? n.getValue() : e.getProfile().name(), rank == null ? "Staff" : rank, order(rank), true, e));
        }
        if (donutStaff.get()) for (var t : tab.entrySet()) {
            String group = DONUT_STAFF.get(t.getKey());
            if (group == null || out.containsKey(t.getKey()) || (mc.player != null && t.getValue().getProfile().id().equals(mc.player.getUuid()))) continue;
            String rank = rankOf(t.getValue());
            if (rank == null) rank = group;
            out.put(t.getKey(), new Staff(t.getValue().getProfile().name(), rank, order(rank), false, t.getValue()));
        }
        if (detectRanks.get()) for (var t : tab.entrySet()) {
            if (out.containsKey(t.getKey()) || (mc.player != null && t.getValue().getProfile().id().equals(mc.player.getUuid()))) continue;
            String rank = rankOf(t.getValue());
            if (rank != null) out.put(t.getKey(), new Staff(t.getValue().getProfile().name(), rank, order(rank), false, t.getValue()));
        }
        List<Staff> list = new ArrayList<>(out.values());
        list.sort(Comparator.comparing((Staff s) -> !s.online()).thenComparingInt(Staff::order).thenComparing(s -> s.name().toLowerCase(Locale.ROOT)));
        rows = list;

        Set<String> now = new HashSet<>(), spec = new HashSet<>();
        Map<String, Staff> byName = new HashMap<>();
        for (Staff s : list) {
            byName.put(s.name(), s);
            if (s.online()) now.add(s.name());
            if (s.spectator()) spec.add(s.name());
        }
        if (wasOnline != null) {
            for (String s : now) if (!wasOnline.contains(s)) changed(byName.get(s), "joined", true);
            for (String s : wasOnline) if (!now.contains(s)) changed(byName.get(s), "left", false);
            for (String s : spec) if (!wasSpectating.contains(s) && wasOnline.contains(s)) changed(byName.get(s), "went into spectator", true);
            for (String s : wasSpectating) if (!spec.contains(s) && now.contains(s)) changed(byName.get(s), "left spectator", false);
        }
        wasOnline = now;
        wasSpectating = spec;
    }

    private void changed(Staff s, String what, boolean danger) {
        if (s == null) return;
        long t = System.currentTimeMillis();
        latest = new Change(s.name(), s.rank(), what, danger, t);
        changedAt.put(s.name(), t);
        if (alerts.get()) ModuleManager.get(Notifications.class).alert(this, s.name() + " " + what);
        if (danger && warnSound.get())
            mc.getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.ui(net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 0.8f, 0.6f));
    }

    // ------------------------------------------------------------------ rank tags

    private static final Pattern RANK = Pattern.compile(
            "(?i)(?<![a-z])(co-?owner|owner|founder|manager|admin(?:istrator)?|developer|dev|head ?mod(?:erator)?|"
                    + "sr\\.? ?mod(?:erator)?|senior ?mod(?:erator)?|jr\\.? ?mod(?:erator)?|trial ?mod(?:erator)?|t-?mod|"
                    + "moderator|mod|trial ?helper|helper|support|staff)(?![a-z])");

    /** The staff rank in a tab-list name ("[ADMIN] Steve" -> "Admin"), or null. Their own name never counts. */
    public static String rankOf(PlayerListEntry e) {
        StringBuilder sb = new StringBuilder();
        Team team = e.getScoreboardTeam();
        if (team != null) sb.append(team.getPrefix().getString()).append(' ').append(team.getSuffix().getString()).append(' ');
        Text dn = e.getDisplayName();
        if (dn != null) sb.append(dn.getString());
        String s = Formatting.strip(sb.toString());
        if (s == null) return null;
        s = plain(s);
        s = s.replaceAll("(?i)" + Pattern.quote(e.getProfile().name()), " ");
        Matcher m = RANK.matcher(s);
        return m.find() ? pretty(m.group(1)) : null;
    }

    // many servers write ranks in small caps ("ᴀᴅᴍɪɴ"): read those as plain letters
    private static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ", PLAIN = "abcdefghijklmnopqrstuvwxyz";

    private static String plain(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int k = SMALL.indexOf(c);
            b.append(k >= 0 ? PLAIN.charAt(k) : c);
        }
        return b.toString();
    }

    private static String pretty(String raw) {
        String r = raw.toLowerCase(Locale.ROOT).replace(".", "").replace("-", "").replace(" ", "");
        return switch (r) {
            case "coowner" -> "Co-Owner";
            case "owner" -> "Owner";
            case "founder" -> "Founder";
            case "manager" -> "Manager";
            case "admin", "administrator" -> "Admin";
            case "developer", "dev" -> "Dev";
            case "headmod", "headmoderator" -> "Head Mod";
            case "srmod", "srmoderator", "seniormod", "seniormoderator" -> "Sr. Mod";
            case "jrmod", "jrmoderator" -> "Jr. Mod";
            case "trialmod", "trialmoderator", "tmod" -> "Trial Mod";
            case "trialhelper" -> "Trial Helper";
            case "helper" -> "Helper";
            case "support" -> "Support";
            case "staff" -> "Staff";
            default -> "Mod";
        };
    }

    private static int order(String rank) {
        if (rank == null) return 20;
        return switch (rank) {
            case "Owner" -> 0; case "Co-Owner", "Founder" -> 1; case "Manager" -> 2; case "Admin" -> 3; case "Dev" -> 4;
            case "Head Mod", "Sr. Mod" -> 5; case "Mod" -> 6; case "Jr. Mod", "Trial Mod" -> 7;
            case "Helper", "Trial Helper" -> 8; case "Support" -> 9; default -> 10;
        };
    }

    /** Tag colour for a rank: the higher the rank, the hotter the colour. */
    public static int rankColor(String rank) {
        return switch (order(rank)) {
            case 0, 1 -> 0xFFFF4D57;
            case 2, 3 -> 0xFFFF7A45;
            case 4 -> 0xFF4DD2FF;
            case 5, 6, 7 -> 0xFF5C8DFF;
            case 8, 9 -> 0xFF3BE07A;
            default -> dev.xenon.reborn.util.Theme.MID;
        };
    }

    // ------------------------------------------------------------------ the list file

    private void loadIfChanged() {
        long now = System.currentTimeMillis();
        if (now < nextFileCheck) return;
        nextFileCheck = now + 2000;
        try {
            long t = Files.exists(FILE) ? Files.getLastModifiedTime(FILE).toMillis() : 0;
            if (t == fileTime) return;
            fileTime = t;
            names.clear();
            if (t == 0) return;
            for (String line : Files.readAllLines(FILE)) {
                String n = line.replaceAll("#.*", "").trim();
                if (valid(n)) names.put(n.toLowerCase(Locale.ROOT), n);
            }
        } catch (Exception e) {
            XenonClient.failed("reading " + FILE.getFileName(), e);
        }
    }

    private void save() {
        try {
            StringBuilder sb = new StringBuilder("# Love Macros staff list: one Minecraft name per line.\n# Edit this file or use .admin add <name> / .admin del <name> in chat.\n");
            for (String n : names.values()) sb.append(n).append('\n');
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, sb.toString());
            fileTime = Files.getLastModifiedTime(FILE).toMillis();
        } catch (Exception e) {
            XenonClient.failed("saving " + FILE.getFileName(), e);
        }
    }

    private static boolean valid(String n) { return n.matches("[.*]?[A-Za-z0-9_]{1,16}"); }

    // ------------------------------------------------------------------ chat commands

    /** Handles ".admin ..." typed in chat. Returns true if it was ours (so it is not sent to the server). */
    public static boolean command(String msg) {
        String m = msg.trim();
        String low = m.toLowerCase(Locale.ROOT);
        if (!(low.equals(".admin") || low.startsWith(".admin ") || low.equals(".staff") || low.startsWith(".staff "))) return false;
        AdminList al = ModuleManager.get(AdminList.class);
        al.nextFileCheck = 0;
        al.loadIfChanged();
        String[] a = m.split("\\s+");
        String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "help";
        List<String> args = Arrays.asList(a).subList(Math.min(a.length, 2), a.length);
        switch (sub) {
            case "add" -> {
                List<String> added = new ArrayList<>(), bad = new ArrayList<>();
                for (String n : args) {
                    if (!valid(n)) bad.add(n);
                    else if (al.names.putIfAbsent(n.toLowerCase(Locale.ROOT), n) == null) added.add(n);
                }
                if (!added.isEmpty()) al.save();
                say(added.isEmpty() ? (bad.isEmpty() ? "Already on the list." : "Not a valid name: " + String.join(", ", bad))
                        : "Added " + String.join(", ", added) + " (" + al.names.size() + " on the list)");
            }
            case "del", "remove", "rem", "rm" -> {
                List<String> gone = new ArrayList<>();
                for (String n : args) { String v = al.names.remove(n.toLowerCase(Locale.ROOT)); if (v != null) gone.add(v); }
                if (!gone.isEmpty()) al.save();
                say(gone.isEmpty() ? "None of those are on the list." : "Removed " + String.join(", ", gone));
            }
            case "list" -> say(al.names.isEmpty() ? "The list is empty. Add names with .admin add <name>"
                    : al.names.size() + " on the list: " + String.join(", ", al.names.values()));
            case "clear" -> { int n = al.names.size(); al.names.clear(); al.save(); say("Cleared " + n + (n == 1 ? " name." : " names.")); }
            default -> say(".admin add <names>  |  .admin del <names>  |  .admin list  |  .admin clear");
        }
        al.refresh();
        return true;
    }

    private static void say(String s) {
        if (mc.inGameHud == null) return;
        mc.inGameHud.getChatHud().addMessage(dev.xenon.reborn.XenonClient.prefix().append(Text.literal(s).formatted(Formatting.WHITE)));
    }
}
