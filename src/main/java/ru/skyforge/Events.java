package ru.skyforge;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

class Events implements Listener {
    private final SkyForge pl;
    private final NamespacedKey bossKey;
    private final Map<UUID, String> invites = new HashMap<>();
    private Husk boss;
    private Block beacon, ticket;
    private BlockData old;
    private int age, opening = -1;

    private record Price(Material m, long price) {}
    private static final List<Price> PRICES = List.of(
        new Price(Material.COAL, 5), new Price(Material.COPPER_INGOT, 5), new Price(Material.IRON_INGOT, 15),
        new Price(Material.GOLD_INGOT, 20), new Price(Material.REDSTONE, 4), new Price(Material.LAPIS_LAZULI, 4),
        new Price(Material.DIAMOND, 150), new Price(Material.EMERALD, 100), new Price(Material.NETHERITE_INGOT, 1000),
        new Price(Material.COBBLESTONE, 1), new Price(Material.STONE, 1), new Price(Material.OAK_LOG, 2),
        new Price(Material.OBSIDIAN, 20), new Price(Material.WHEAT, 3), new Price(Material.QUARTZ, 5));

    Events(SkyForge pl) {
        this.pl = pl;
        bossKey = new NamespacedKey(pl, "boss");
        Bukkit.getScheduler().runTaskTimer(pl, this::auto, 144000, 144000);
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 20, 20);
    }

    boolean command(Player p, String c, String[] a) {
        switch (c) {
            case "setair", "setmaik", "setmayak" -> {
                if (!p.hasPermission("skyforge.admin")) p.sendMessage("§cТолько для админа");
                else start(p.getLocation().getBlock().getRelative(2, 0, 0).getLocation(), c.equals("setair"));
            }
            case "sell" -> openBuyer(p);
            case "clan" -> clan(p, a);
            default -> { return false; }
        }
        return true;
    }

    // Ивенты
    private void auto() {
        if (Bukkit.getOnlinePlayers().stream().allMatch(p -> p.hasPermission("skyforge.admin"))) return;
        World w = Bukkit.getWorlds().get(0);
        var r = ThreadLocalRandom.current();
        for (int i = 0; i < 20; i++) {
            double dist = r.nextInt(500, 4501), angle = r.nextDouble() * Math.PI * 2;
            int x = (int) (w.getSpawnLocation().getX() + dist * Math.cos(angle));
            int z = (int) (w.getSpawnLocation().getZ() + dist * Math.sin(angle));
            if (w.getPlayers().stream().anyMatch(p -> Math.hypot(p.getLocation().getX() - x, p.getLocation().getZ() - z) < 200)) continue;
            Location l = new Location(w, x, w.getHighestBlockYAt(x, z) + 1, z);
            if (pl.extras.regionAt(l) != null) continue;
            start(l, r.nextBoolean());
            return;
        }
    }
    private void start(Location l, boolean air) {
        end();
        ticket = l.getBlock();
        l.getChunk().addPluginChunkTicket(pl);
        age = 0;
        opening = -1;
        if (air) {
            boss = l.getWorld().spawn(l.clone().add(.5, 0, .5), Husk.class);
            boss.getAttribute(Attribute.GENERIC_MAX_HEALTH).setBaseValue(1000);
            boss.setHealth(1000);
            boss.setAdult();
            boss.setRemoveWhenFarAway(false);
            boss.setCustomName("§4Страж груза");
            boss.setCustomNameVisible(true);
            boss.getPersistentDataContainer().set(bossKey, PersistentDataType.BYTE, (byte) 1);
        } else {
            beacon = l.getBlock();
            old = beacon.getBlockData();
            beacon.setType(Material.BEACON);
        }
        Bukkit.broadcastMessage("§6Ивент " + (air ? "АирДроп" : "Маяк") + ": " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ());
    }
    void end() {
        if (boss != null) boss.remove();
        if (beacon != null) beacon.setBlockData(old);
        if (ticket != null) ticket.getChunk().removePluginChunkTicket(pl);
        boss = null;
        beacon = null;
        ticket = null;
    }
    private void tick() {
        if (ticket == null) return;
        if (++age > 3600 && opening < 0) { end(); return; }
        if (beacon == null) return;
        List<Player> near = beacon.getWorld().getPlayers().stream()
            .filter(p -> !p.hasPermission("skyforge.admin") && !p.isDead() && p.getGameMode() == GameMode.SURVIVAL
                && p.getLocation().distanceSquared(beacon.getLocation()) <= 100).toList();
        if (opening < 0 && !near.isEmpty()) { opening = 300; Bukkit.broadcastMessage("§eМаяк откроется через 300 секунд"); }
        if (age % 10 == 0) for (Player p : near) {
            long n = near.size() > 1 ? 500 : 1000;
            pl.add(p.getUniqueId(), n);
            p.sendMessage("§a+" + n + " монет");
        }
        if (opening > 0 && --opening == 0) {
            Block b = beacon;
            end();
            chest(b);
        }
    }
    private void chest(Block b) {
        b.setType(Material.CHEST);
        Chest c = (Chest) b.getState();
        var inv = c.getBlockInventory();
        inv.addItem(new ItemStack(Material.DIAMOND, 16), new ItemStack(Material.NETHERITE_INGOT, 2),
            new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, 2), new ItemStack(Material.EMERALD, 32),
            new ItemStack(Material.TOTEM_OF_UNDYING), pl.custom(ThreadLocalRandom.current().nextBoolean() ? "power" : "guard"));
        Bukkit.broadcastMessage("§6Сокровища открыты: " + b.getX() + " " + b.getY() + " " + b.getZ());
    }
    private boolean isBoss(Entity e) { return e.getPersistentDataContainer().has(bossKey, PersistentDataType.BYTE); }
    @EventHandler public void bossHit(EntityDamageByEntityEvent e) { if (isBoss(e.getDamager())) e.setDamage(20); }
    @EventHandler public void bossDeath(EntityDeathEvent e) {
        if (!isBoss(e.getEntity())) return;
        e.getDrops().clear();
        Block b = e.getEntity().getLocation().getBlock();
        Player k = e.getEntity().getKiller();
        String clan = k == null ? null : clanOf(k.getUniqueId());
        if (clan != null) {
            set("clans." + clan + ".xp", pl.data.getInt("clans." + clan + ".xp") + 35);
            Bukkit.broadcastMessage("§aКлан " + clan + " получил 35 опыта");
        }
        boss = null;
        end();
        if (b.getType().isAir()) chest(b);
        else chest(b.getRelative(0, 1, 0));
    }
    @EventHandler(priority = EventPriority.LOW) public void noBreak(BlockBreakEvent e) { if (e.getBlock().equals(beacon)) e.setCancelled(true); }
    @EventHandler public void noBoom(EntityExplodeEvent e) { e.blockList().remove(beacon); }

    // Скупщик
    void openBuyer(Player p) {
        var m = new SkyForge.Menu("buyer", "Скупщик: клик продаёт всё");
        for (int i = 0; i < PRICES.size(); i++) {
            var item = new ItemStack(PRICES.get(i).m());
            var meta = item.getItemMeta();
            meta.setLore(List.of("§e" + PRICES.get(i).price() + " монет за штуку"));
            item.setItemMeta(meta);
            m.inv.setItem(i, item);
        }
        p.openInventory(m.inv);
    }
    @EventHandler public void sell(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof SkyForge.Menu m) || !m.type.equals("buyer")) return;
        e.setCancelled(true);
        int i = e.getRawSlot();
        if (i < 0 || i >= PRICES.size()) return;
        Player p = (Player) e.getWhoClicked();
        var inv = p.getInventory();
        long total = 0;
        ItemStack[] items = inv.getStorageContents();
        for (int s = 0; s < items.length; s++) {
            if (items[s] == null || items[s].getType() != PRICES.get(i).m() || items[s].hasItemMeta()) continue;
            total += items[s].getAmount() * PRICES.get(i).price();
            inv.setItem(s, null);
        }
        if (total > 0) pl.add(p.getUniqueId(), total);
        p.sendMessage(total > 0 ? "§aПродано за " + total : "§cНечего продавать");
    }

    // Кланы
    private void set(String k, Object v) { pl.data.set(k, v); pl.save(); }
    String clanOf(UUID u) {
        String c = pl.data.getString("clanof." + u);
        return c != null && pl.data.contains("clans." + c) ? c : null;
    }
    private void clan(Player p, String[] a) {
        UUID u = p.getUniqueId();
        String sub = a.length > 0 ? a[0].toLowerCase() : "", mine = clanOf(u);
        String arg = a.length > 1 ? a[1] : "";
        boolean owner = mine != null && u.toString().equals(pl.data.getString("clans." + mine + ".owner"));
        if (sub.equals("create") && mine == null && arg.matches("[A-Za-zА-Яа-я0-9_]{1,12}") && !pl.data.contains("clans." + arg)) {
            set("clans." + arg + ".owner", u.toString());
            set("clanof." + u, arg);
        } else if (sub.equals("invite") && owner && Bukkit.getPlayerExact(arg) != null) {
            Player t = Bukkit.getPlayerExact(arg);
            invites.put(t.getUniqueId(), mine);
            t.sendMessage("§eПриглашение в клан " + mine + ": /clan accept");
        } else if (sub.equals("accept") && mine == null && invites.containsKey(u)) {
            String c = invites.remove(u);
            if (pl.data.contains("clans." + c)) set("clanof." + u, c);
        } else if (sub.equals("leave") && mine != null) {
            if (owner) set("clans." + mine, null);
            var s = pl.data.getConfigurationSection("clanof");
            if (owner && s != null) for (String id : s.getKeys(false)) if (mine.equals(s.getString(id))) set("clanof." + id, null);
            set("clanof." + u, null);
        } else if (sub.equals("top")) {
            var s = pl.data.getConfigurationSection("clans");
            if (s != null) s.getKeys(false).stream().sorted(Comparator.comparingInt((String c) -> -s.getInt(c + ".xp")))
                .limit(10).forEach(c -> p.sendMessage(c + ": " + s.getInt(c + ".xp") + " опыта"));
            return;
        } else {
            p.sendMessage("§e/clan create <имя> | invite <ник> | accept | leave | top" + (mine == null ? "" : "\nТвой клан: " + mine + ", опыт: " + pl.data.getInt("clans." + mine + ".xp")));
            return;
        }
        Bukkit.getOnlinePlayers().forEach(pl::prefix);
        p.sendMessage("§aГотово");
    }
}
