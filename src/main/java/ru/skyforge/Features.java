package ru.skyforge;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;

class Features implements Listener {
    private final SkyForge pl;
    private final Map<UUID, Long> combat = new HashMap<>();
    private final Map<String, TextDisplay> tops = new HashMap<>();

    Features(SkyForge pl) {
        this.pl = pl;
        Bukkit.getScheduler().runTaskTimer(pl, this::holograms, 100, 600);
        Bukkit.getScheduler().runTaskTimer(pl, this::refill, 6000, 6000);
    }
    private void set(String k, Object v) { pl.data.set(k, v); pl.save(); }
    private Set<String> keys(String path) {
        var s = pl.data.getConfigurationSection(path);
        return s == null ? Set.of() : s.getKeys(false);
    }

    boolean command(Player p, String c, String[] a) {
        boolean admin = p.hasPermission("skyforge.admin");
        String arg = a.length > 0 ? a[0].toLowerCase() : "";
        switch (c) {
            case "setwarp", "delwarp", "warp", "warps" -> warp(p, c, arg, admin);
            case "holo" -> {
                String text = ChatColor.translateAlternateColorCodes('&', String.join(" ", a)).replace("|", "\n");
                if (!admin || text.isBlank()) { p.sendMessage("§cАдмин: /holo <текст>, новая строка через |"); return true; }
                p.getWorld().spawn(p.getLocation().add(0, 2, 0), TextDisplay.class, d -> {
                    d.setText(text);
                    d.setBillboard(Display.Billboard.CENTER);
                    d.addScoreboardTag("sf_holo");
                });
            }
            case "delholo" -> {
                if (!admin) { p.sendMessage("§cТолько для админа"); return true; }
                int n = 0;
                for (Entity x : p.getNearbyEntities(3, 4, 3))
                    if (x.getScoreboardTags().contains("sf_holo")) { x.remove(); n++; }
                p.sendMessage("§aУдалено голограмм: " + n);
            }
            case "settop", "deltop" -> {
                if (!admin || !List.of("money", "clans", "time").contains(arg)) { p.sendMessage("§cАдмин: /" + c + " money|clans|time"); return true; }
                set("top." + arg, c.equals("settop") ? p.getLocation().add(0, 2, 0) : null);
                holograms();
            }
            case "setmine", "setmani" -> {
                long size = a.length > 0 ? SkyForge.num(a[0]) : 10;
                if (!admin || size < 2 || size > 30) { p.sendMessage("§cАдмин: /setmani <размер от 2 до 30>"); return true; }
                var dir = p.getLocation().getDirection().setY(0).normalize().multiply(2);
                createMine(p, p.getLocation().add(dir).getBlock(), (int) size);
                p.sendMessage("§aШахта " + size + "x" + size + " создана");
            }
            case "delmine" -> {
                for (String id : keys("mines")) {
                    if (!inside(id, p.getLocation().getBlock(), 3)) continue;
                    if (!admin && !p.getUniqueId().toString().equals(pl.data.getString("mines." + id + ".owner"))) continue;
                    set("mines." + id, null);
                    p.sendMessage("§aШахта отключена, блоки остались");
                    return true;
                }
                p.sendMessage("§cВстань рядом со своей шахтой");
            }
            default -> { return false; }
        }
        return true;
    }

    private void warp(Player p, String c, String name, boolean admin) {
        if (c.equals("warps") || name.isEmpty()) { p.sendMessage("§eВарпы: " + keys("warps")); return; }
        if (!name.matches("[a-zа-я0-9_]{1,16}")) { p.sendMessage("§cИмя: буквы и цифры"); return; }
        String k = "warps." + name, me = p.getUniqueId().toString(), owner = pl.data.getString(k + ".owner");
        if (c.equals("warp")) {
            Location l = pl.data.getLocation(k + ".loc");
            if (l != null) p.teleport(l); else p.sendMessage("§cНет такого варпа");
            return;
        }
        if (owner != null && !owner.equals(me) && !admin) { p.sendMessage("§cЭто чужой варп"); return; }
        if (c.equals("delwarp")) { set(k, null); p.sendMessage("§aВарп удалён"); return; }
        int max = admin ? 1000 : pl.rank(p) >= 7 ? 6 : pl.rank(p) >= 6 ? 3 : 0;
        long mine = keys("warps").stream().filter(w -> me.equals(pl.data.getString("warps." + w + ".owner"))).count();
        if (owner == null && mine >= max) { p.sendMessage("§cТвой лимит варпов: " + max); return; }
        pl.data.set(k + ".owner", me);
        set(k + ".loc", p.getLocation());
        p.sendMessage("§aВарп " + name + " создан");
    }

    // Топы
    private boolean isAdmin(OfflinePlayer o) { return o.isOp() || pl.data.getBoolean("admin." + o.getUniqueId()); }
    private void holograms() {
        for (String type : List.of("money", "clans", "time")) {
            TextDisplay old = tops.remove(type);
            if (old != null) old.remove();
            Location l = pl.data.getLocation("top." + type);
            if (l == null || !l.getWorld().isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) continue;
            Map<String, Long> values = new HashMap<>();
            if (type.equals("clans")) for (String n : keys("clans")) values.put(n, pl.data.getLong("clans." + n + ".xp") / 100 + 1);
            else for (OfflinePlayer o : Bukkit.getOfflinePlayers()) {
                if (o.getName() == null || isAdmin(o)) continue;
                values.put(o.getName(), type.equals("money") ? pl.bal(o.getUniqueId()) : o.getStatistic(Statistic.PLAY_ONE_MINUTE) / 72000L);
            }
            StringBuilder text = new StringBuilder(type.equals("money") ? "§6§lТоп по балансу" : type.equals("clans") ? "§b§lТоп кланов (уровень)" : "§a§lТоп по времени (часы)");
            int[] place = {0};
            values.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(10)
                .forEach(e -> text.append("\n§e").append(++place[0]).append(". §f").append(e.getKey()).append(" §7- §a").append(e.getValue()));
            tops.put(type, l.getWorld().spawn(l, TextDisplay.class, d -> {
                d.setText(text.toString());
                d.setBillboard(Display.Billboard.CENTER);
                d.setPersistent(false);
            }));
        }
    }

    // Авто-шахты: 5 блоков в высоту
    private void createMine(Player p, Block start, int size) {
        String k = "mines." + System.currentTimeMillis() + ".";
        pl.data.set(k + "owner", p.getUniqueId().toString());
        pl.data.set(k + "a", start.getLocation());
        set(k + "b", start.getRelative(size - 1, 4, size - 1).getLocation());
        refill();
    }
    private boolean inside(String id, Block x, int extra) {
        Location a = pl.data.getLocation("mines." + id + ".a"), b = pl.data.getLocation("mines." + id + ".b");
        return a != null && b != null && x.getWorld().equals(a.getWorld())
            && x.getX() >= a.getBlockX() - extra && x.getX() <= b.getBlockX() + extra
            && x.getY() >= a.getBlockY() - extra && x.getY() <= b.getBlockY() + extra
            && x.getZ() >= a.getBlockZ() - extra && x.getZ() <= b.getBlockZ() + extra;
    }
    boolean inMine(Block x) { return keys("mines").stream().anyMatch(id -> inside(id, x, 0)); }
    private void refill() {
        var r = ThreadLocalRandom.current();
        for (String id : keys("mines")) {
            Location a = pl.data.getLocation("mines." + id + ".a"), b = pl.data.getLocation("mines." + id + ".b");
            if (a == null || b == null) continue;
            World w = a.getWorld();
            for (Player p : w.getPlayers())
                if (inside(id, p.getLocation().getBlock(), 0))
                    p.teleport(new Location(w, p.getLocation().getX(), b.getBlockY() + 1, p.getLocation().getZ()));
            for (int x = a.getBlockX(); x <= b.getBlockX(); x++)
                for (int y = a.getBlockY(); y <= b.getBlockY(); y++)
                    for (int z = a.getBlockZ(); z <= b.getBlockZ(); z++) {
                        int n = r.nextInt(100);
                        Material m = n < 60 ? Material.STONE : n < 75 ? Material.COAL_ORE : n < 87 ? Material.IRON_ORE
                            : n < 94 ? Material.GOLD_ORE : n < 98 ? Material.DIAMOND_ORE : Material.EMERALD_ORE;
                        w.getBlockAt(x, y, z).setType(m, false);
                    }
        }
    }
    @EventHandler public void motd(org.bukkit.event.server.ServerListPingEvent e) { e.setMotd("§6§lCraftMeta"); }

    // Бой и перезарядки
    private boolean fighting(Player p) { return combat.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis(); }
    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR) public void hit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v)) return;
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Player s) d = s;
        if (!(d instanceof Player a) || a == v) return;
        for (Player p : List.of(a, v)) {
            if (!fighting(p)) p.sendMessage("§cБой! 30 секунд нельзя телепортироваться и выходить");
            combat.put(p.getUniqueId(), System.currentTimeMillis() + 30_000);
            if (p.getGameMode() == GameMode.SURVIVAL) { p.setFlying(false); p.setAllowFlight(false); }
        }
    }
    @EventHandler(ignoreCancelled = true) public void teleport(PlayerTeleportEvent e) {
        var cause = e.getCause();
        if (fighting(e.getPlayer()) && (cause == PlayerTeleportEvent.TeleportCause.PLUGIN || cause == PlayerTeleportEvent.TeleportCause.COMMAND)) {
            e.setCancelled(true);
            e.getPlayer().sendMessage("§cНельзя телепортироваться в бою");
        }
    }
    @EventHandler(ignoreCancelled = true) public void fly(PlayerCommandPreprocessEvent e) {
        if (fighting(e.getPlayer()) && e.getMessage().toLowerCase().matches("/(skyforge:)?fly\\b.*")) e.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.LOW) public void quit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        var reason = e.getReason();
        if (fighting(p) && (reason == PlayerQuitEvent.QuitReason.DISCONNECTED || reason == PlayerQuitEvent.QuitReason.TIMED_OUT)) {
            p.setHealth(0);
            Bukkit.broadcastMessage("§c" + p.getName() + " вышел во время боя и погиб");
        }
        combat.remove(p.getUniqueId());
    }
    @EventHandler public void death(PlayerDeathEvent e) { combat.remove(e.getEntity().getUniqueId()); }

    private void cooldown(Player p, Material m, int seconds) {
        Bukkit.getScheduler().runTask(pl, () -> p.setCooldown(m, seconds * 20));
    }
    @EventHandler(ignoreCancelled = true) public void launch(ProjectileLaunchEvent e) {
        if (!(e.getEntity().getShooter() instanceof Player p)) return;
        if (e.getEntity() instanceof EnderPearl) cooldown(p, Material.ENDER_PEARL, 15);
        else if (e.getEntity() instanceof ThrownPotion t) cooldown(p, t.getItem().getType(), 5);
    }
    @EventHandler(ignoreCancelled = true) public void eat(PlayerItemConsumeEvent e) {
        Material m = e.getItem().getType();
        cooldown(e.getPlayer(), m, m == Material.ENCHANTED_GOLDEN_APPLE ? 10 : m == Material.POTION ? 5 : 3);
    }
}
