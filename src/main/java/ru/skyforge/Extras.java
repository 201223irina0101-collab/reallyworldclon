package ru.skyforge;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.SkullMeta;

class Extras implements Listener {
    private static final int[] WEIGHTS = {0, 40, 70, 30, 20, 10, 5, 1};
    private static final int CASE_PRICE = 50;
    private final SkyForge pl;
    final Map<UUID, Location> pos1 = new HashMap<>(), pos2 = new HashMap<>();

    Extras(SkyForge pl) { this.pl = pl; }

    long kantik(UUID u) { return pl.data.getLong("kantik." + u); }
    private void set(String k, Object v) { pl.data.set(k, v); pl.save(); }
    private int blockLimit(Player p) { return 1000 << pl.rank(p); }
    private Set<String> keys(String path) {
        ConfigurationSection s = pl.data.getConfigurationSection(path);
        return s == null ? Set.of() : s.getKeys(false);
    }
    private boolean spendKantik(Player p, long n) {
        if (kantik(p.getUniqueId()) < n) { p.sendMessage("§cНе хватает кантиков"); return false; }
        set("kantik." + p.getUniqueId(), kantik(p.getUniqueId()) - n);
        return true;
    }
    private void setRank(Player p, int r) {
        set("rank." + p.getUniqueId(), r);
        pl.prefix(p);
        p.sendMessage("§6Твой донат: " + SkyForge.RANKS[r]);
    }

    boolean command(Player p, String c, String[] a) {
        UUID u = p.getUniqueId();
        boolean admin = p.hasPermission("skyforge.admin");
        String sub = a.length > 0 ? a[0].toLowerCase() : "";
        switch (c) {
            case "sethome", "home" -> {
                String name = a.length > 0 ? sub : "home";
                if (!name.matches("[a-zа-я0-9_]{1,16}")) { p.sendMessage("§cИмя: буквы и цифры"); return true; }
                String k = "homes." + u + "." + name;
                if (c.equals("sethome")) {
                    if (!pl.data.contains(k) && keys("homes." + u).size() >= Ranks.HOMES[pl.rank(p)]) p.sendMessage("§cЛимит домов: " + Ranks.HOMES[pl.rank(p)]);
                    else { set(k, p.getLocation()); p.sendMessage("§aДом " + name + " сохранён"); }
                } else {
                    Location h = pl.data.getLocation(k);
                    if (h != null) p.teleport(h); else p.sendMessage("§cТвои дома: " + keys("homes." + u));
                }
            }
            case "balance" -> p.sendMessage("§eМонеты: " + pl.bal(u) + " §bКантики: " + kantik(u));
            case "kantik" -> {
                Player t = a.length > 1 ? Bukkit.getPlayerExact(a[0]) : null;
                long n = a.length > 1 ? SkyForge.num(a[1]) : -1;
                if (!admin || t == null || n < 0) p.sendMessage("§cАдмин: /kantik <игрок> <сумма>");
                else set("kantik." + t.getUniqueId(), kantik(t.getUniqueId()) + n);
            }
            case "dshop" -> {
                if (sub.equals("case")) {
                    if (spendKantik(p, CASE_PRICE)) set("keys." + u, pl.data.getInt("keys." + u) + 1);
                    return true;
                }
                int r = Arrays.asList(SkyForge.RANKS).indexOf(sub);
                if (r > pl.rank(p)) { if (spendKantik(p, SkyForge.PRICES[r])) setRank(p, r); }
                else {
                    p.sendMessage("§b/dshop case (" + CASE_PRICE + " кантиков) или /dshop <донат>");
                    for (int i = 1; i < 8; i++) p.sendMessage(SkyForge.RANKS[i] + ": " + SkyForge.PRICES[i]);
                }
            }
            case "bounty" -> openBounty(p);
            case "rgg" -> {
                p.getInventory().addItem(pl.custom("wand"));
                p.sendMessage("§eЛКМ точка 1, ПКМ точка 2, потом /rg claim <имя>");
            }
            case "rg" -> region(p, sub, a);
            case "pvpzone" -> pvpZone(p, sub, a, admin);
            case "setcase" -> {
                if (!admin) { p.sendMessage("§cТолько для админа"); return true; }
                var dir = p.getLocation().getDirection().setY(0).normalize().multiply(2);
                Block b = p.getLocation().add(dir).getBlock();
                if (!b.getType().isAir()) b = b.getRelative(0, 1, 0);
                if (!b.getType().isAir()) { p.sendMessage("§cВстань там, где перед тобой есть свободное место"); return true; }
                b.setType(Material.PURPLE_SHULKER_BOX);
                ArmorStand name = p.getWorld().spawn(b.getLocation().add(.5, 1.1, .5), ArmorStand.class, s -> {
                    s.setInvisible(true);
                    s.setMarker(true);
                    s.setGravity(false);
                    s.setCustomName("§d§lКЕЙС §7(ПКМ)");
                    s.setCustomNameVisible(true);
                });
                set("cases." + caseId(b), name.getUniqueId().toString());
                p.sendMessage("§aКейс установлен");
            }
            case "delcase" -> {
                Block b = p.getTargetBlockExact(5);
                if (!admin || b == null || !isCase(b)) { p.sendMessage("§cАдмин: смотри на кейс"); return true; }
                Entity name = Bukkit.getEntity(UUID.fromString(pl.data.getString("cases." + caseId(b))));
                if (name != null) name.remove();
                set("cases." + caseId(b), null);
                b.setType(Material.AIR);
                p.sendMessage("§aКейс удалён");
            }
            case "givecase" -> {
                Player t = a.length > 1 ? Bukkit.getPlayerExact(a[0]) : null;
                long n = a.length > 1 ? SkyForge.num(a[1]) : -1;
                if (!admin || t == null || n < 0) p.sendMessage("§cАдмин: /givecase <ник> <число>");
                else set("keys." + t.getUniqueId(), pl.data.getInt("keys." + t.getUniqueId()) + n);
            }
            case "case" -> p.sendMessage("§dТвоих кейсов: " + pl.data.getInt("keys." + u) + ". Открыть: ПКМ по кейсу на спавне");
            case "quest" -> quest(p, sub, a, admin);
            default -> { return false; }
        }
        return true;
    }

    // PvP-зоны (на всю высоту)
    private void pvpZone(Player p, String sub, String[] a, boolean admin) {
        if (!admin) { p.sendMessage("§cТолько для админа"); return; }
        if (sub.equals("info")) {
            String rg = a.length > 1 ? a[1].toLowerCase() : regionAt(p.getLocation());
            var s = rg == null ? null : pl.data.getConfigurationSection("rg." + rg);
            if (s == null) { p.sendMessage("§cВстань в регион или напиши /rg info <имя>"); return; }
            int dx = s.getInt("x2") - s.getInt("x1") + 1, dy = s.getInt("y2") - s.getInt("y1") + 1, dz = s.getInt("z2") - s.getInt("z1") + 1;
            World w = Bukkit.getWorld(s.getString("world"));
            int blocks = 0;
            if (w != null) for (int x = s.getInt("x1"); x <= s.getInt("x2"); x++)
                for (int y = s.getInt("y1"); y <= s.getInt("y2"); y++)
                    for (int z = s.getInt("z1"); z <= s.getInt("z2"); z++)
                        if (!w.getBlockAt(x, y, z).getType().isAir()) blocks++;
            p.sendMessage("§6Регион " + rg + "\n§fВладелец: §e" + Bukkit.getOfflinePlayer(UUID.fromString(s.getString("owner"))).getName()
                + "\n§fРазмер: §e" + dx + " x " + dy + " x " + dz + " (ширина, высота, длина)"
                + "\n§fБлоков без воздуха: §e" + blocks
                + "\n§fОт: §7" + s.getInt("x1") + " " + s.getInt("y1") + " " + s.getInt("z1")
                + " §fдо: §7" + s.getInt("x2") + " " + s.getInt("y2") + " " + s.getInt("z2")
                + "\n§fУчастников: §e" + s.getStringList("members").size());
            return;
        }
        String id = a.length > 1 ? a[1].toLowerCase() : "";
        boolean named = id.matches("[a-zа-я0-9_]{1,16}");
        if (sub.isEmpty()) {
            p.getInventory().addItem(pl.custom("pvpwand"));
            p.sendMessage("§eЛКМ и ПКМ: два угла. Потом /pvpzone on|off <имя>. Зоны: " + keys("pvp"));
        } else if (sub.equals("delete") && named) {
            set("pvp." + id, null);
            p.sendMessage("§aЗона удалена");
        } else if ((sub.equals("on") || sub.equals("off")) && named) {
            Location l1 = pos1.get(p.getUniqueId()), l2 = pos2.get(p.getUniqueId());
            if (l1 == null || l2 == null || l1.getWorld() != l2.getWorld()) { p.sendMessage("§cСначала выдели две точки"); return; }
            String k = "pvp." + id + ".";
            pl.data.set(k + "pvp", sub.equals("on"));
            pl.data.set(k + "world", l1.getWorld().getName());
            pl.data.set(k + "x1", Math.min(l1.getBlockX(), l2.getBlockX()));
            pl.data.set(k + "x2", Math.max(l1.getBlockX(), l2.getBlockX()));
            pl.data.set(k + "z1", Math.min(l1.getBlockZ(), l2.getBlockZ()));
            pl.data.set(k + "z2", Math.max(l1.getBlockZ(), l2.getBlockZ()));
            pl.save();
            p.sendMessage("§aЗона " + id + ": PvP " + (sub.equals("on") ? "включено" : "выключено"));
        } else p.sendMessage("§c/pvpzone, /pvpzone on|off|delete <имя>");
    }
    // true, если точка в зоне без PvP; внутри такой зоны зона "on" делает арену
    private boolean safe(Location l) {
        boolean off = false;
        for (String id : keys("pvp")) {
            var s = pl.data.getConfigurationSection("pvp." + id);
            if (!s.getString("world").equals(l.getWorld().getName())
                || l.getBlockX() < s.getInt("x1") || l.getBlockX() > s.getInt("x2")
                || l.getBlockZ() < s.getInt("z1") || l.getBlockZ() > s.getInt("z2")) continue;
            if (s.getBoolean("pvp")) return false;
            off = true;
        }
        return off;
    }
    @EventHandler public void pvp(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Player shooter) d = shooter;
        if (d instanceof Player attacker && attacker != victim
            && (safe(victim.getLocation()) || safe(attacker.getLocation()))) e.setCancelled(true);
    }

    private String caseId(Block b) { return b.getWorld().getName() + "_" + b.getX() + "_" + b.getY() + "_" + b.getZ(); }
    boolean isCase(Block b) { return pl.data.contains("cases." + caseId(b)); }

    // Регионы
    String regionAt(Location l) {
        for (String id : keys("rg")) {
            var s = pl.data.getConfigurationSection("rg." + id);
            if (s.getString("world").equals(l.getWorld().getName())
                && l.getBlockX() >= s.getInt("x1") && l.getBlockX() <= s.getInt("x2")
                && l.getBlockY() >= s.getInt("y1") && l.getBlockY() <= s.getInt("y2")
                && l.getBlockZ() >= s.getInt("z1") && l.getBlockZ() <= s.getInt("z2")) return id;
        }
        return null;
    }
    boolean canBuild(Player p, Block b) {
        if (pl.features.inMine(b)) return true;
        String id = regionAt(b.getLocation());
        return id == null || p.hasPermission("skyforge.admin")
            || p.getUniqueId().toString().equals(pl.data.getString("rg." + id + ".owner"))
            || pl.data.getStringList("rg." + id + ".members").contains(p.getUniqueId().toString());
    }
    private void region(Player p, String sub, String[] a) {
        String me = p.getUniqueId().toString();
        List<String> mine = keys("rg").stream().filter(i -> me.equals(pl.data.getString("rg." + i + ".owner"))).toList();
        if (sub.equals("list")) { p.sendMessage("§eТвои регионы: " + mine); return; }
        String id = a.length > 1 ? a[1].toLowerCase() : "";
        if (!id.matches("[a-zа-я0-9_]{1,16}")) { p.sendMessage("§c/rg claim|delete <имя>, /rg add <имя> <ник>, /rg list"); return; }
        if (sub.equals("delete") && mine.contains(id)) { set("rg." + id, null); p.sendMessage("§aУдалён"); }
        else if (sub.equals("add") && mine.contains(id) && a.length > 2 && Bukkit.getPlayerExact(a[2]) != null) {
            List<String> m = pl.data.getStringList("rg." + id + ".members");
            m.add(Bukkit.getPlayerExact(a[2]).getUniqueId().toString());
            set("rg." + id + ".members", m);
            p.sendMessage("§aДобавлен");
        } else if (sub.equals("claim")) {
            Location l1 = pos1.get(p.getUniqueId()), l2 = pos2.get(p.getUniqueId());
            if (l1 == null || l2 == null || l1.getWorld() != l2.getWorld()) { p.sendMessage("§cВыдели две точки: /rgg"); return; }
            if (pl.data.contains("rg." + id)) { p.sendMessage("§cИмя занято"); return; }
            if (mine.size() >= Ranks.REGIONS[pl.rank(p)]) { p.sendMessage("§cЛимит регионов: " + Ranks.REGIONS[pl.rank(p)]); return; }
            int x1 = Math.min(l1.getBlockX(), l2.getBlockX()), x2 = Math.max(l1.getBlockX(), l2.getBlockX());
            int y1 = Math.min(l1.getBlockY(), l2.getBlockY()), y2 = Math.max(l1.getBlockY(), l2.getBlockY());
            int z1 = Math.min(l1.getBlockZ(), l2.getBlockZ()), z2 = Math.max(l1.getBlockZ(), l2.getBlockZ());
            long dx = x2 - x1 + 1L, dz = z2 - z1 + 1L;
            if (dx > 300 || dz > 300 || dx * dz * (y2 - y1 + 1) > 500_000) { p.sendMessage("§cСлишком большое выделение"); return; }
            for (String other : keys("rg")) {
                var s = pl.data.getConfigurationSection("rg." + other);
                if (s.getString("world").equals(l1.getWorld().getName()) && x1 <= s.getInt("x2") && x2 >= s.getInt("x1")
                    && y1 <= s.getInt("y2") && y2 >= s.getInt("y1") && z1 <= s.getInt("z2") && z2 >= s.getInt("z1")) {
                    p.sendMessage("§cПересекается с чужим или твоим регионом"); return;
                }
            }
            int blocks = 0, max = blockLimit(p);
            for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++)
                if (!l1.getWorld().getBlockAt(x, y, z).getType().isAir()) blocks++;
            if (blocks > max) { p.sendMessage("§cБлоков " + blocks + ", твой лимит " + max); return; }
            String k = "rg." + id + ".";
            pl.data.set(k + "owner", me);
            pl.data.set(k + "world", l1.getWorld().getName());
            pl.data.set(k + "x1", x1); pl.data.set(k + "x2", x2);
            pl.data.set(k + "y1", y1); pl.data.set(k + "y2", y2);
            pl.data.set(k + "z1", z1); pl.data.set(k + "z2", z2);
            pl.save();
            p.sendMessage("§aРегион создан: " + blocks + "/" + max);
        } else p.sendMessage("§cНет такого твоего региона или игрока");
    }
    @EventHandler(priority = EventPriority.LOW) public void onBreak(BlockBreakEvent e) {
        if (isCase(e.getBlock()) || !canBuild(e.getPlayer(), e.getBlock())) e.setCancelled(true);
    }
    @EventHandler public void onPlace(BlockPlaceEvent e) { if (!canBuild(e.getPlayer(), e.getBlock())) e.setCancelled(true); }
    @EventHandler public void onEmpty(PlayerBucketEmptyEvent e) { if (!canBuild(e.getPlayer(), e.getBlock())) e.setCancelled(true); }
    @EventHandler public void onFill(PlayerBucketFillEvent e) { if (!canBuild(e.getPlayer(), e.getBlock())) e.setCancelled(true); }
    @EventHandler public void onBoom(EntityExplodeEvent e) { e.blockList().removeIf(b -> isCase(b) || regionAt(b.getLocation()) != null); }
    @EventHandler public void onBoom2(BlockExplodeEvent e) { e.blockList().removeIf(b -> isCase(b) || regionAt(b.getLocation()) != null); }

    @EventHandler public void interact(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        Block b = e.getClickedBlock();
        if (b == null) return;
        String held = pl.idOf(e.getItem());
        if (held.equals("wand") || (held.equals("pvpwand") && p.hasPermission("skyforge.admin"))) {
            e.setCancelled(true);
            boolean first = e.getAction() == Action.LEFT_CLICK_BLOCK;
            (first ? pos1 : pos2).put(p.getUniqueId(), b.getLocation());
            p.sendMessage("§eТочка " + (first ? 1 : 2) + " выбрана");
        } else if (e.getAction() == Action.RIGHT_CLICK_BLOCK && isCase(b)) {
            e.setCancelled(true);
            if (e.getHand() == EquipmentSlot.HAND) caseMenu(p);
        } else if (e.getAction() == Action.RIGHT_CLICK_BLOCK && b.getType().isInteractable() && !canBuild(p, b)) e.setCancelled(true);
    }
    private void caseMenu(Player p) {
        var m = new SkyForge.Menu("case", "Кейс");
        ItemStack i = new ItemStack(Material.PURPLE_SHULKER_BOX);
        var meta = i.getItemMeta();
        meta.setDisplayName("§dТвоих кейсов: " + pl.data.getInt("keys." + p.getUniqueId()));
        meta.setLore(List.of("§eНажми, чтобы открыть один"));
        i.setItemMeta(meta);
        m.inv.setItem(22, i);
        p.openInventory(m.inv);
    }
    @EventHandler public void caseClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof SkyForge.Menu m) || !m.type.equals("case")) return;
        e.setCancelled(true);
        if (e.getRawSlot() != 22 || e.getClick() != ClickType.LEFT) return;
        Player p = (Player) e.getWhoClicked();
        openCase(p);
        Bukkit.getScheduler().runTask(pl, () -> caseMenu(p));
    }
    private void openCase(Player p) {
        int n = pl.data.getInt("keys." + p.getUniqueId());
        if (n < 1) { p.sendMessage("§cНет кейсов: /dshop case или пройди квесты"); return; }
        set("keys." + p.getUniqueId(), n - 1);
        int roll = ThreadLocalRandom.current().nextInt(Arrays.stream(WEIGHTS).sum()), r = 0;
        while (roll >= 0) roll -= WEIGHTS[++r];
        p.sendMessage("§dВыпал " + SkyForge.RANKS[r]);
        if (r > pl.data.getInt("rank." + p.getUniqueId())) setRank(p, r);
        else {
            set("kantik." + p.getUniqueId(), kantik(p.getUniqueId()) + 10);
            p.sendMessage("§7Такой или лучше уже есть: +10 кантиков");
        }
    }

    // Киллер: награды за голову
    void openBounty(Player p) {
        var m = new SkyForge.Menu("bounty", "Киллер: ЛКМ +100, ПКМ +1000");
        int slot = 0;
        for (Player t : Bukkit.getOnlinePlayers()) {
            if (slot >= 54 || !p.canSee(t)) continue;
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(t);
            meta.setDisplayName("§c" + t.getName());
            meta.setLore(List.of("§eНаграда: " + pl.data.getLong("bounty." + t.getUniqueId())));
            head.setItemMeta(meta);
            m.ids.put(slot, t.getUniqueId().toString());
            m.inv.setItem(slot++, head);
        }
        p.openInventory(m.inv);
    }
    @EventHandler public void bountyClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof SkyForge.Menu m) || !m.type.equals("bounty")) return;
        e.setCancelled(true);
        String id = m.ids.get(e.getRawSlot());
        long n = e.getClick() == ClickType.LEFT ? 100 : e.getClick() == ClickType.RIGHT ? 1000 : 0;
        Player p = (Player) e.getWhoClicked();
        if (id == null || n == 0 || !pl.take(p, n)) return;
        set("bounty." + id, pl.data.getLong("bounty." + id) + n);
        openBounty(p);
    }
    @EventHandler public void death(PlayerDeathEvent e) {
        Player victim = e.getEntity(), killer = victim.getKiller();
        long n = pl.data.getLong("bounty." + victim.getUniqueId());
        if (killer == null || killer == victim || n <= 0) return;
        set("bounty." + victim.getUniqueId(), null);
        pl.add(killer.getUniqueId(), n);
        Bukkit.broadcastMessage("§c" + killer.getName() + " получил " + n + " монет за " + victim.getName());
    }

    // Квесты
    private List<Integer> quests() { return keys("quests").stream().map(Integer::parseInt).sorted().toList(); }
    private int current(Player p) {
        int done = pl.data.getInt("done." + p.getUniqueId());
        return quests().stream().filter(i -> i > done).findFirst().orElse(0);
    }
    private void quest(Player p, String sub, String[] a, boolean admin) {
        if (admin && sub.equals("add") && a.length == 4) {
            String type = a[1].toLowerCase(), target = a[2].toUpperCase();
            long n = SkyForge.num(a[3]);
            boolean ok = type.equals("kill") ? Arrays.stream(EntityType.values()).anyMatch(t -> t.name().equals(target))
                : (type.equals("craft") || type.equals("break")) && Material.matchMaterial(target) != null;
            if (!ok || n < 0) { p.sendMessage("§c/quest add craft|kill|break <ID> <число>"); return; }
            List<Integer> all = quests();
            int id = all.isEmpty() ? 1 : all.get(all.size() - 1) + 1;
            pl.data.set("quests." + id + ".type", type);
            pl.data.set("quests." + id + ".target", target);
            set("quests." + id + ".count", n);
            p.sendMessage("§aКвест " + id + " создан. Награда: /quest set " + id + " inv");
        } else if (admin && sub.equals("set") && a.length > 1 && keys("quests").contains(a[1])) {
            List<ItemStack> items = Arrays.stream(p.getInventory().getContents()).filter(Objects::nonNull).map(ItemStack::clone).toList();
            set("quests." + a[1] + ".reward", items);
            p.sendMessage("§aНаграда сохранена из инвентаря: " + items.size() + " стаков");
        } else if (admin && sub.equals("remove") && a.length > 1 && keys("quests").contains(a[1])) {
            set("quests." + a[1], null);
            p.sendMessage("§aУдалён");
        } else if (sub.equals("skip")) {
            int id = current(p), used = pl.data.getInt("skips." + p.getUniqueId());
            if (!admin && pl.rank(p) < 6) p.sendMessage("§cСкип доступен от IMPERATOR");
            else if (!admin && used >= 3) p.sendMessage("§cВсе 3 скипа использованы");
            else if (id == 0) p.sendMessage("§eВсе квесты пройдены");
            else {
                set("done." + p.getUniqueId(), id);
                if (!admin) set("skips." + p.getUniqueId(), used + 1);
                p.sendMessage("§aКвест " + id + " пропущен" + (admin ? "" : ", осталось скипов: " + (2 - used)));
            }
        } else show(p);
    }
    void show(Player p) {
        var m = new SkyForge.Menu("quest", "Квесты");
        int now = current(p), slot = 0;
        for (int id : quests()) {
            if (slot >= 54) break;
            String k = "quests." + id + ".", type = pl.data.getString(k + "type"), target = pl.data.getString(k + "target");
            boolean done = now == 0 || id < now, locked = now != 0 && id > now;
            Material icon = Material.matchMaterial(type.equals("kill") ? target + "_SPAWN_EGG" : target);
            if (icon == null || !icon.isItem()) icon = Material.IRON_SWORD;
            ItemStack item = new ItemStack(locked ? Material.BARRIER : done ? Material.LIME_DYE : icon);
            var meta = item.getItemMeta();
            meta.setDisplayName("§eКвест " + id + (done ? " §a(выполнен)" : locked ? " §c(закрыт)" : ""));
            List<String> lore = new ArrayList<>();
            lore.add("§f" + (type.equals("kill") ? "Убить " : type.equals("craft") ? "Скрафтить " : "Сломать ") + target);
            lore.add("§7Прогресс: " + (done ? pl.data.getInt(k + "count") : pl.data.getInt("prog." + p.getUniqueId() + "." + id)) + "/" + pl.data.getInt(k + "count"));
            for (Object o : pl.data.getList(k + "reward", List.of()))
                if (o instanceof ItemStack r && lore.size() < 12) lore.add("§aНаграда: " + r.getType() + " x" + r.getAmount());
            meta.setLore(lore);
            item.setItemMeta(meta);
            m.inv.setItem(slot++, item);
        }
        p.openInventory(m.inv);
    }
    private void progress(Player p, String type, String target, int amount) {
        int id = current(p);
        String k = "quests." + id + ".";
        if (id == 0 || amount < 1 || !type.equals(pl.data.getString(k + "type")) || !target.equals(pl.data.getString(k + "target"))) return;
        String pk = "prog." + p.getUniqueId() + "." + id;
        int now = pl.data.getInt(pk) + amount;
        set(pk, now);
        if (now < pl.data.getInt(k + "count")) return;
        boolean last = id == quests().get(quests().size() - 1);
        set("done." + p.getUniqueId(), id);
        for (Object o : pl.data.getList(k + "reward", List.of())) if (o instanceof ItemStack i) pl.give(p, i.clone());
        if (last) set("keys." + p.getUniqueId(), pl.data.getInt("keys." + p.getUniqueId()) + 1);
        p.sendMessage("§aКвест выполнен!" + (last ? " Ты получил 1 кейс" : ""));
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void questBreak(BlockBreakEvent e) {
        progress(e.getPlayer(), "break", e.getBlock().getType().name(), 1);
    }
    @EventHandler public void questKill(EntityDeathEvent e) {
        Player k = e.getEntity().getKiller();
        if (k != null) progress(k, "kill", e.getEntityType().name(), 1);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void questCraft(CraftItemEvent e) {
        Player p = (Player) e.getWhoClicked();
        ItemStack result = e.getRecipe().getResult();
        Material m = result.getType();
        if (e.isShiftClick()) {
            int before = count(p, m);
            Bukkit.getScheduler().runTask(pl, () -> progress(p, "craft", m.name(), count(p, m) - before));
        } else if (e.getClick() == ClickType.LEFT || e.getClick() == ClickType.RIGHT) {
            ItemStack cur = e.getCursor();
            if (cur.getType().isAir() || (cur.isSimilar(result) && cur.getAmount() + result.getAmount() <= cur.getMaxStackSize()))
                progress(p, "craft", m.name(), result.getAmount());
        }
    }
    private int count(Player p, Material m) {
        return Arrays.stream(p.getInventory().getStorageContents()).filter(i -> i != null && i.getType() == m).mapToInt(ItemStack::getAmount).sum();
    }
}
