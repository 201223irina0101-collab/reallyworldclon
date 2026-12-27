package ru.skyforge;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

class Ranks implements Listener {
    static final int[] HOMES = {1, 2, 4, 6, 12, 32, 48, 100};
    static final int[] REGIONS = {2, 4, 4, 8, 16, 48, 60, 120};
    static final int[] AUCTION = {3, 5, 7, 9, 14, 22, 36, 80};
    private final SkyForge pl;
    private final Map<UUID, Long> mutes = new ConcurrentHashMap<>();
    private final Map<UUID, Set<UUID>> ignores = new ConcurrentHashMap<>();
    private final Set<UUID> noTp = new HashSet<>();

    Ranks(SkyForge pl) {
        this.pl = pl;
        var s = pl.data.getConfigurationSection("mute");
        if (s != null) for (String k : s.getKeys(false)) mutes.put(UUID.fromString(k), s.getLong(k));
    }
    private void set(String k, Object v) { pl.data.set(k, v); pl.save(); }
    private boolean need(Player p, int r) {
        if (pl.rank(p) >= r) return true;
        p.sendMessage("§cНужен донат " + SkyForge.RANKS[r]);
        return false;
    }
    private static long duration(String s) {
        if (!s.matches("\\d{1,4}[mhd]")) return -1;
        long n = Long.parseLong(s.substring(0, s.length() - 1));
        return n * (s.endsWith("m") ? 60_000L : s.endsWith("h") ? 3_600_000L : 86_400_000L);
    }

    boolean command(Player p, String c, String[] a) {
        UUID u = p.getUniqueId();
        boolean admin = p.hasPermission("skyforge.admin");
        String arg = a.length > 0 ? a[0] : "";
        Player t = arg.isEmpty() ? null : Bukkit.getPlayerExact(arg);
        switch (c) {
            case "kit" -> kit(p, a, admin);
            case "feed" -> { if (need(p, 2) && pl.ready(p, c, 120)) p.setFoodLevel(20); }
            case "heal" -> {
                if (need(p, 5) && pl.ready(p, c, 120)) p.setHealth(p.getAttribute(org.bukkit.attribute.Attribute.GENERIC_MAX_HEALTH).getValue());
            }
            case "fly" -> { if (need(p, 6)) p.setAllowFlight(!p.getAllowFlight()); }
            case "clear" -> {
                if (!need(p, 3)) return true;
                if (arg.equals("confirm")) p.getInventory().clear(); else p.sendMessage("§eОчистить всё: /clear confirm");
            }
            case "ignore" -> {
                if (!need(p, 3) || t == null || t == p) return true;
                Set<UUID> s = ignores.computeIfAbsent(u, k -> ConcurrentHashMap.newKeySet());
                if (!s.remove(t.getUniqueId())) s.add(t.getUniqueId());
                p.sendMessage("§7Игнор " + t.getName() + ": " + s.contains(t.getUniqueId()));
            }
            case "repair" -> {
                boolean all = arg.equals("all");
                if (!need(p, all ? 5 : 4) || !pl.ready(p, c, 300)) return true;
                for (ItemStack i : all ? p.getInventory().getContents() : new ItemStack[]{p.getInventory().getItemInMainHand()}) {
                    if (i != null && i.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable d && d.hasDamage()) {
                        d.setDamage(0);
                        i.setItemMeta(d);
                    }
                }
                p.sendMessage("§aПочинено");
            }
            case "near" -> {
                if (need(p, 4)) for (Player o : p.getWorld().getPlayers()) {
                    double d = o.getLocation().distance(p.getLocation());
                    if (o != p && p.canSee(o) && d <= 200) p.sendMessage("§e" + o.getName() + ": " + (int) d + " м");
                }
            }
            case "time" -> {
                String v = a.length > 0 ? a[a.length - 1] : "";
                if (!need(p, 4)) return true;
                if (v.equals("day") || v.equals("night")) p.getWorld().setTime(v.equals("day") ? 1000 : 13000);
                else p.sendMessage("§e/time day|night");
            }
            case "nick" -> {
                if (!need(p, 5)) return true;
                if (arg.equals("off")) set("nick." + u, null);
                else if (arg.matches("[A-Za-zА-Яа-я0-9_]{3,16}") && Arrays.stream(Bukkit.getOfflinePlayers()).noneMatch(o -> arg.equalsIgnoreCase(o.getName()))) set("nick." + u, arg);
                else { p.sendMessage("§c/nick <имя|off>, чужой ник нельзя"); return true; }
                pl.prefix(p);
            }
            case "tptoggle" -> {
                if (!need(p, 5)) return true;
                if (!noTp.remove(u)) noTp.add(u);
                p.sendMessage("§7Запросы телепорта: " + (noTp.contains(u) ? "выкл" : "вкл"));
            }
            case "tpa" -> {
                if (t != null && (noTp.contains(t.getUniqueId()) || ignores.getOrDefault(t.getUniqueId(), Set.of()).contains(u))) {
                    p.sendMessage("§cИгрок не принимает запросы");
                    return true;
                }
                return false;
            }
            case "lightning" -> {
                var b = p.getTargetBlockExact(50);
                if (!need(p, 6) || b == null || !pl.ready(p, c, 60)) return true;
                p.getWorld().strikeLightningEffect(b.getLocation());
                for (Entity e : p.getWorld().getNearbyEntities(b.getLocation(), 3, 3, 3))
                    if (e instanceof LivingEntity l && l != p) l.damage(6, p);
            }
            case "grant" -> {
                int r = a.length > 1 ? Arrays.asList(SkyForge.RANKS).indexOf(a[1].toLowerCase()) : -1;
                if (!admin && !need(p, 7)) return true;
                if (t == null || r < 1 || (!admin && (r > 6 || t == p || r <= pl.rank(t)))) p.sendMessage("§c/grant <ник> <донат> (без админки: до imperator, только повышение)");
                else if (admin || pl.ready(p, c, 86400)) {
                    set("rank." + t.getUniqueId(), r);
                    pl.prefix(t);
                    Bukkit.broadcastMessage("§6" + p.getName() + " выдал " + SkyForge.RANKS[r] + " игроку " + t.getName());
                }
            }
            case "pravila" -> p.getInventory().addItem(book());
            case "mute", "ban", "unmute", "unban" -> punish(p, c, a, admin);
            default -> { return false; }
        }
        return true;
    }

    private void kit(Player p, String[] a, boolean admin) {
        String name = a.length > 0 ? a[0].toLowerCase() : "";
        if (name.equals("set") && a.length > 1) {
            String k = a[1].toLowerCase();
            if (!admin || !Arrays.asList(SkyForge.RANKS).contains(k)) { p.sendMessage("§cАдмин: /kit set <донат>"); return; }
            set("kits." + k, Arrays.stream(p.getInventory().getContents()).filter(Objects::nonNull).map(ItemStack::clone).toList());
            p.sendMessage("§aКит " + k + " сохранён из инвентаря");
            return;
        }
        int r = Arrays.asList(SkyForge.RANKS).indexOf(name);
        if (r < 0) { p.sendMessage("§e/kit " + String.join("|", SkyForge.RANKS)); return; }
        if (!need(p, r)) return;
        String cd = "kitcd." + p.getUniqueId() + "." + name;
        if (System.currentTimeMillis() - pl.data.getLong(cd) < 86_400_000L) { p.sendMessage("§cЭтот кит раз в сутки"); return; }
        set(cd, System.currentTimeMillis());
        List<?> items = pl.data.getList("kits." + name);
        if (items != null) for (Object o : items) { if (o instanceof ItemStack i) pl.give(p, i.clone()); }
        else {
            pl.give(p, new ItemStack(Material.COOKED_BEEF, 16 + r * 6));
            if (r > 0) pl.give(p, new ItemStack(Material.DIAMOND, r * 3));
        }
    }

    private void punish(Player p, String c, String[] a, boolean admin) {
        if (!admin) { p.sendMessage("§cТолько для админа"); return; }
        if (a.length < 1) { p.sendMessage("§c/" + c + " <ник> [30m|2h|7d причина]"); return; }
        OfflinePlayer t = Bukkit.getOfflinePlayer(a[0]);
        if (c.equals("unmute")) { mutes.remove(t.getUniqueId()); set("mute." + t.getUniqueId(), null); }
        else if (c.equals("unban")) Bukkit.getBanList(BanList.Type.NAME).pardon(a[0]);
        else {
            long d = a.length > 2 ? duration(a[1]) : -1;
            if (d < 0) { p.sendMessage("§c/" + c + " <ник> <30m|2h|7d> <причина>"); return; }
            String reason = String.join(" ", Arrays.copyOfRange(a, 2, a.length));
            long until = System.currentTimeMillis() + d;
            if (c.equals("mute")) {
                mutes.put(t.getUniqueId(), until);
                set("mute." + t.getUniqueId(), until);
            } else {
                Bukkit.getBanList(BanList.Type.NAME).addBan(a[0], reason, new Date(until), p.getName());
                Player online = Bukkit.getPlayerExact(a[0]);
                if (online != null) online.kickPlayer("Бан на " + a[1] + ": " + reason);
            }
            Bukkit.broadcastMessage("§c" + a[0] + ": " + c + " на " + a[1] + ". Причина: " + reason);
            return;
        }
        p.sendMessage("§aСнято");
    }

    private ItemStack book() {
        ItemStack i = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta m = (BookMeta) i.getItemMeta();
        m.setTitle("Правила");
        m.setAuthor("CraftMeta");
        m.addPage("§lПравила CraftMeta§r\n\n1. Без читов и макросов.\n2. Не использовать баги и дюпы.\n3. Без оскорблений и угроз.",
            "4. Без спама и рекламы.\n5. Не выпрашивать донат и админку.\n6. Не выдавать себя за админа.",
            "7. PvP и рейды разрешены вне защищённых зон.\n8. Не передавать свои данные и пароли.\n\nНарушение: мут или бан.");
        i.setItemMeta(m);
        return i;
    }
    @EventHandler public void join(PlayerJoinEvent e) {
        if (!e.getPlayer().getInventory().contains(Material.WRITTEN_BOOK)) e.getPlayer().getInventory().addItem(book());
    }
    @EventHandler(ignoreCancelled = true) public void chat(AsyncPlayerChatEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        if (mutes.getOrDefault(u, 0L) > System.currentTimeMillis()) {
            e.setCancelled(true);
            e.getPlayer().sendMessage("§cУ тебя мут");
            return;
        }
        e.getRecipients().removeIf(o -> ignores.getOrDefault(o.getUniqueId(), Set.of()).contains(u));
    }
    @EventHandler public void mutedCommand(PlayerCommandPreprocessEvent e) {
        if (mutes.getOrDefault(e.getPlayer().getUniqueId(), 0L) > System.currentTimeMillis()
            && e.getMessage().toLowerCase().matches("/(minecraft:)?(msg|tell|w|me|teammsg|tm)\\b.*")) e.setCancelled(true);
    }
}
