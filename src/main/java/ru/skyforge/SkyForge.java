package ru.skyforge;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public class SkyForge extends JavaPlugin implements Listener {
    Extras extras;
    private Events events;
    Features features;
    private Items items;
    private Ranks ranks;
    private final Map<UUID, org.bukkit.permissions.PermissionAttachment> admins = new HashMap<>();
    private File file;
    YamlConfiguration data;
    private NamespacedKey itemKey, npcKey;
    private final Map<UUID, UUID> tpa = new HashMap<>();
    private final Set<UUID> vanished = new HashSet<>();
    private final Map<String, Long> cooldown = new HashMap<>();
    static final String[] RANKS = {"player", "villager", "titan", "knight", "killer", "magister", "imperator", "dragon"};
    static final String[] COLORS = {"§7", "§a", "§e", "§b", "§c", "§6", "§4", "§d"};
    static final int[] PRICES = {0, 20, 40, 60, 80, 120, 180, 250};
    private static final String[] LABELS = {"Игрок", "Villager", "TITAN", "Knight", "Killer", "MAGISTER", "IMPERATOR", "DRAGON"};

    void prefix(Player p) {
        int r = data.getInt("rank." + p.getUniqueId());
        String n = r > 0 ? COLORS[r] + "[" + LABELS[r] + "] §f" + data.getString("nick." + p.getUniqueId(), p.getName()) : "§7[Игрок] §f" + p.getName();
        String clan = events.clanOf(p.getUniqueId());
        if (clan != null) n = "§b<" + clan + "> §r" + n;
        boolean adm = data.getBoolean("admin." + p.getUniqueId());
        var board = Bukkit.getScoreboardManager().getMainScoreboard();
        var team = board.getTeam("sf_admin");
        if (team == null) team = board.registerNewTeam("sf_admin");
        team.setPrefix("§4§l[ADMIN] §r");
        team.setColor(ChatColor.RED);
        if (adm) {
            n = "§4§l[ADMIN] §c" + data.getString("nick." + p.getUniqueId(), p.getName());
            team.addEntry(p.getName());
            p.setGlowing(true);
            if (!admins.containsKey(p.getUniqueId())) admins.put(p.getUniqueId(), p.addAttachment(this, "skyforge.admin", true));
        } else {
            if (team.hasEntry(p.getName())) { team.removeEntry(p.getName()); p.setGlowing(false); }
            var old = admins.remove(p.getUniqueId());
            if (old != null) p.removeAttachment(old);
        }
        p.updateCommands();
        p.setDisplayName(n);
        p.setPlayerListName(n);
    }

    static class Menu implements InventoryHolder {
        final String type;
        final Map<Integer, String> ids = new HashMap<>();
        Inventory inv;
        Menu(String type, String title) { this.type = type; inv = Bukkit.createInventory(this, 54, title); }
        public Inventory getInventory() { return inv; }
    }

    record Goods(Material m, int amount, long buy) {}
    private final List<Goods> shop = List.of(
        new Goods(Material.BREAD, 16, 80), new Goods(Material.COOKED_BEEF, 16, 150),
        new Goods(Material.OAK_LOG, 64, 200), new Goods(Material.STONE, 64, 100),
        new Goods(Material.IRON_INGOT, 16, 400), new Goods(Material.GOLD_INGOT, 16, 500),
        new Goods(Material.DIAMOND, 4, 1000), new Goods(Material.ENDER_PEARL, 8, 600),
        new Goods(Material.GOLDEN_APPLE, 4, 900), new Goods(Material.ARROW, 64, 150),
        new Goods(Material.TNT, 16, 1200), new Goods(Material.OBSIDIAN, 16, 500));

    public void onEnable() {
        getDataFolder().mkdirs();
        file = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(file);
        itemKey = new NamespacedKey(this, "item");
        items = new Items(this);
        getServer().getPluginManager().registerEvents(items, this);
        npcKey = new NamespacedKey(this, "npc");
        getServer().getPluginManager().registerEvents(this, this);
        extras = new Extras(this);
        getServer().getPluginManager().registerEvents(extras, this);
        events = new Events(this);
        getServer().getPluginManager().registerEvents(events, this);
        features = new Features(this);
        getServer().getPluginManager().registerEvents(features, this);
        getServer().getPluginManager().registerEvents(new Board(this, events), this);
        ranks = new Ranks(this);
        getServer().getPluginManager().registerEvents(ranks, this);
        Bukkit.getScheduler().runTaskTimer(this, this::spheres, 20, 40);
    }

    public void onDisable() { if (events != null) events.end(); }

    void save() {
        try { data.save(file); } catch (IOException e) { getLogger().severe(e.getMessage()); }
    }
    long bal(UUID u) { return data.getLong("money." + u, 1000); }
    void add(UUID u, long n) { data.set("money." + u, bal(u) + n); save(); }
    boolean take(Player p, long n) {
        if (bal(p.getUniqueId()) < n) { p.sendMessage("§cНе хватает монет"); return false; }
        add(p.getUniqueId(), -n);
        return true;
    }
    int rank(Player p) { return p.hasPermission("skyforge.admin") ? 7 : data.getInt("rank." + p.getUniqueId()); }
    static long num(String s) {
        try { long n = Long.parseLong(s); return n > 0 && n <= 1_000_000_000L ? n : -1; }
        catch (NumberFormatException e) { return -1; }
    }
    boolean ready(Player p, String what, int sec) {
        String k = p.getUniqueId() + what;
        long now = System.currentTimeMillis();
        if (cooldown.getOrDefault(k, 0L) > now) { p.sendMessage("§cПодожди: " + (cooldown.get(k) - now) / 1000 + " сек."); return false; }
        cooldown.put(k, now + sec * 1000L);
        return true;
    }
    void give(Player p, ItemStack i) {
        p.getInventory().addItem(i).values().forEach(x -> p.getWorld().dropItem(p.getLocation(), x));
    }

    ItemStack custom(String id) { return items.make(id); }
    String idOf(ItemStack i) {
        if (i == null || !i.hasItemMeta()) return "";
        return i.getItemMeta().getPersistentDataContainer().getOrDefault(itemKey, PersistentDataType.STRING, "");
    }
    private void spheres() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            PotionEffectType t = switch (idOf(p.getInventory().getItemInOffHand())) {
                case "speed" -> PotionEffectType.SPEED;
                case "power" -> PotionEffectType.STRENGTH;
                case "life" -> PotionEffectType.REGENERATION;
                case "guard" -> PotionEffectType.RESISTANCE;
                default -> null;
            };
            if (t != null) p.addPotionEffect(new PotionEffect(t, 100, 1));
        }
    }

    private ItemStack label(ItemStack src, String text) {
        ItemStack i = src.clone();
        ItemMeta m = i.getItemMeta();
        m.setLore(List.of(text));
        i.setItemMeta(m);
        return i;
    }
    private void openShop(Player p) { items.openShop(p); }
    void openResources(Player p) {
        Menu m = new Menu("shop", "Магазин");
        for (int i = 0; i < shop.size(); i++) {
            Goods g = shop.get(i);
            m.inv.setItem(i, label(new ItemStack(g.m(), g.amount()), "§eЛКМ купить: " + g.buy() + " | ПКМ продать: " + g.buy() / 4));
        }
        p.openInventory(m.inv);
    }
    private final Map<UUID, Long> tables = new HashMap<>();
    private void openJackpot(Player p, long max) {
        tables.put(p.getUniqueId(), max);
        Menu m = new Menu("jackpot", "Казино до " + max / 1_000_000 + " млн");
        List<String> bets = data.getStringList("jp." + max);
        long bank = 0;
        for (int i = 0; i < bets.size(); i++) {
            String[] x = bets.get(i).split(":");
            bank += Long.parseLong(x[1]);
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            var skull = (org.bukkit.inventory.meta.SkullMeta) head.getItemMeta();
            skull.setOwningPlayer(Bukkit.getOfflinePlayer(UUID.fromString(x[0])));
            skull.setLore(List.of("§eСтавка: " + x[1]));
            head.setItemMeta(skull);
            m.inv.setItem(19 + i + (i >= 7 ? 2 : 0), head);
        }
        ItemStack info = new ItemStack(Material.GOLD_BLOCK);
        ItemMeta meta = info.getItemMeta();
        meta.setDisplayName("§6Информация");
        meta.setLore(List.of("§fБанк: §e" + bank, "§fДо розыгрыша: §e" + (10 - bets.size()) + " ставок", "§f/bet от 1000 до " + max));
        info.setItemMeta(meta);
        m.inv.setItem(4, info);
        p.openInventory(m.inv);
    }

    private static final String[] INFO = {
        "§7[Игрок] §f/kit player. Лоты 3, регионы 2, дома 1",
        "§a[Villager] §f/kit villager. Лоты 5, приваты 4, дома 2",
        "§e[TITAN] §f/kit titan, /feed. Лоты 7, приваты 4, дома 4",
        "§b[Knight] §f/kit knight, /ignore, /clear. Лоты 9, приваты 8, дома 6",
        "§c[Killer] §f/kit killer, /repair, /near, /time. Лоты 14, приваты 16, дома 12",
        "§6[MAGISTER] §f/kit magister, /nick, /repair all, /heal, /tptoggle. Лоты 22, приваты 48, дома 32",
        "§4[IMPERATOR] §f/kit imperator, /lightning, /fly. Лоты 36, приваты 60, дома 48",
        "§d[DRAGON] §f/kit dragon, /grant. Лоты 80, приваты 120, дома 100"};
    private ItemStack donateItem(int r, boolean own) {
        Material[] icons = {Material.LEATHER_CHESTPLATE, Material.EMERALD, Material.GOLD_INGOT, Material.IRON_SWORD,
            Material.DIAMOND_SWORD, Material.ENCHANTED_BOOK, Material.NETHERITE_INGOT, Material.DRAGON_HEAD};
        ItemStack i = new ItemStack(icons[r]);
        ItemMeta m = i.getItemMeta();
        String[] parts = INFO[r].split(" §f", 2);
        m.setDisplayName(own ? "§fТвой донат: " + parts[0] : parts[0]);
        List<String> lore = new ArrayList<>();
        for (String x : parts[1].split("(?<=[.,]) ")) lore.add("§f" + x);
        if (r > 0) lore.add("§eЦена: " + PRICES[r] + " руб.");
        m.setLore(lore);
        i.setItemMeta(m);
        return i;
    }
    private void openDonate(Player p) {
        Menu m = new Menu("donate", "Донаты");
        int mine = data.getInt("rank." + p.getUniqueId());
        m.inv.setItem(13, donateItem(mine, true));
        for (int r = 1; r <= 7; r++) m.inv.setItem(27 + r, donateItem(r, false));
        p.openInventory(m.inv);
    }

    private void openAh(Player p) { openAh(p, 0); }
    private void openAh(Player p, int page) {
        Menu m = new Menu("ah", "Аукцион");
        var s = data.getConfigurationSection("ah");
        int slot = 0, skip = page * 54;
        if (s != null) for (String id : s.getKeys(false)) {
            if (skip-- > 0) continue;
            if (slot >= 54) break;
            m.ids.put(slot, id);
            m.inv.setItem(slot++, label(s.getItemStack(id + ".item"), "§eЦена: " + s.getLong(id + ".price") + " (свой лот: клик снимает)"));
        }
        p.openInventory(m.inv);
    }

    @EventHandler public void click(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != m.inv) return;
        if (m.type.equals("shop") && e.getSlot() < shop.size()) {
            Goods g = shop.get(e.getSlot());
            ItemStack plain = new ItemStack(g.m(), g.amount());
            if (e.getClick() == ClickType.LEFT) {
                if (take(p, g.buy())) give(p, plain);
            } else if (e.getClick() == ClickType.RIGHT) {
                if (p.getInventory().containsAtLeast(new ItemStack(g.m()), g.amount())) {
                    p.getInventory().removeItem(plain);
                    add(p.getUniqueId(), g.buy() / 4);
                } else p.sendMessage("§cНечего продавать");
            }
        } else if (m.type.equals("ah") && m.ids.containsKey(e.getSlot())) {
            String k = "ah." + m.ids.get(e.getSlot());
            if (!data.contains(k)) { openAh(p); return; }
            if (p.getInventory().firstEmpty() < 0) { p.sendMessage("§cИнвентарь полон"); return; }
            UUID seller = UUID.fromString(data.getString(k + ".seller"));
            ItemStack item = data.getItemStack(k + ".item");
            if (!seller.equals(p.getUniqueId())) {
                long price = data.getLong(k + ".price");
                if (!take(p, price)) return;
                add(seller, price);
            }
            data.set(k, null);
            save();
            give(p, item);
            openAh(p);
        }
    }
    @EventHandler public void drag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @EventHandler public void join(PlayerJoinEvent e) {
        prefix(e.getPlayer());
        for (UUID u : vanished) {
            Player v = Bukkit.getPlayer(u);
            if (v != null) e.getPlayer().hidePlayer(this, v);
        }
    }
    @EventHandler public void quit(PlayerQuitEvent e) {
        vanished.remove(e.getPlayer().getUniqueId());
        admins.remove(e.getPlayer().getUniqueId());
        for (Player o : Bukkit.getOnlinePlayers()) o.showPlayer(this, e.getPlayer());
    }
    @EventHandler public void npcClick(PlayerInteractEntityEvent e) {
        String t = e.getRightClicked().getPersistentDataContainer().get(npcKey, PersistentDataType.STRING);
        if (t == null) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (t.equals("shop")) openShop(e.getPlayer());
        else if (t.equals("ah")) openAh(e.getPlayer());
        else if (t.equals("casino1")) openJackpot(e.getPlayer(), 1_000_000);
        else if (t.equals("casino10")) openJackpot(e.getPlayer(), 10_000_000);
        else if (t.equals("buyer")) events.openBuyer(e.getPlayer());
        else if (t.equals("killer")) extras.openBounty(e.getPlayer());
        else if (t.equals("quest")) extras.show(e.getPlayer());
        else e.getPlayer().sendMessage("§6Казино: /casino <ставка>");
    }
    @EventHandler public void npcDamage(EntityDamageEvent e) {
        if (e.getEntity().getPersistentDataContainer().has(npcKey, PersistentDataType.STRING)) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH) public void drill(BlockBreakEvent e) {
        Player p = e.getPlayer();
        ItemStack tool = p.getInventory().getItemInMainHand();
        if (!idOf(tool).equals("drill")) return;
        boolean flat = Math.abs(p.getLocation().getPitch()) > 45;
        boolean alongX = Math.abs(p.getLocation().getDirection().getX()) > Math.abs(p.getLocation().getDirection().getZ());
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            Block x = e.getBlock().getRelative(flat || !alongX ? a : 0, flat ? 0 : b, flat ? b : alongX ? a : 0);
            if (!x.equals(e.getBlock()) && extras.canBuild(p, x) && !extras.isCase(x) && x.getType().getHardness() >= 0 && x.isPreferredTool(tool)) x.breakNaturally(tool);
        }
    }

    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] a) {
        if (!(sender instanceof Player p)) { sender.sendMessage("Только для игроков"); return true; }
        UUID u = p.getUniqueId();
        String c = cmd.getName();
        boolean admin = p.hasPermission("skyforge.admin");
        if (List.of("setnpc", "setcase", "delcase", "givecase", "kantik", "setspawn", "vanish", "rank", "items", "money", "npc").contains(c) && !admin) {
            p.sendMessage("§cТолько для админа"); return true;
        }
        if (c.equals("delnpc")) {
            if (!admin) { p.sendMessage("§cТолько для админа"); return true; }
            int count = 0;
            for (Entity x : p.getNearbyEntities(3, 3, 3))
                if (x.getPersistentDataContainer().has(npcKey, PersistentDataType.STRING)) { x.remove(); count++; }
            p.sendMessage("§aУдалено NPC: " + count);
            return true;
        }
        if (c.equals("setnpc")) c = "npc";
        if (c.equals("npc") && !admin) return true;
        if (ranks.command(p, c, a) || extras.command(p, c, a) || events.command(p, c, a) || features.command(p, c, a)) return true;
        switch (c) {
            case "help" -> p.sendMessage("§6/spawn /rtp /sethome /home /tpa /tpaccept /tpdeny /balance /pay /shop /ah [sell цена] /casino /bet /kit /donate /dshop /bounty /rgg /rg /quest /clan /sell /fly /heal /feed" + (admin ? "\n§cАдмин: /setspawn /vanish /rank /items /money /pvpzone /kantik /setcase /npc" : ""));
            case "spawn" -> p.teleport(data.getLocation("spawn", p.getWorld().getSpawnLocation()));
            case "setspawn" -> { data.set("spawn", p.getLocation()); save(); p.sendMessage("§aСпавн задан"); }
            case "rtp" -> {
                if (p.getWorld().getEnvironment() != World.Environment.NORMAL) { p.sendMessage("§cТолько в обычном мире"); break; }
                if (!ready(p, c, 60)) break;
                var r = ThreadLocalRandom.current();
                int x = r.nextInt(-3000, 3000), z = r.nextInt(-3000, 3000);
                p.teleport(new Location(p.getWorld(), x + .5, p.getWorld().getHighestBlockYAt(x, z) + 2, z + .5));
            }
            case "tpa" -> {
                Player t = a.length > 0 ? Bukkit.getPlayerExact(a[0]) : null;
                if (t == null || t == p) { p.sendMessage("§c/tpa <игрок>"); break; }
                tpa.put(t.getUniqueId(), u);
                t.sendMessage("§e" + p.getName() + " хочет к тебе: /tpaccept или /tpdeny");
                p.sendMessage("§aЗапрос отправлен");
            }
            case "tpaccept", "tpdeny" -> {
                UUID from = tpa.remove(u);
                Player t = from == null ? null : Bukkit.getPlayer(from);
                if (t == null) p.sendMessage("§cЗапросов нет");
                else if (c.equals("tpaccept")) t.teleport(p);
                else t.sendMessage("§cЗапрос отклонён");
            }
            case "pay" -> {
                Player t = a.length > 1 ? Bukkit.getPlayerExact(a[0]) : null;
                long n = a.length > 1 ? num(a[1]) : -1;
                if (t == null || t == p || n < 0) p.sendMessage("§c/pay <игрок> <сумма>");
                else if (take(p, n)) { add(t.getUniqueId(), n); t.sendMessage("§aПолучено: " + n); }
            }
            case "donate" -> openDonate(p);
            case "admin" -> {
                Player t = a.length > 0 ? Bukkit.getPlayerExact(a[0]) : null;
                if (!p.isOp() || t == null) { p.sendMessage("§cТолько для оператора: /admin <ник>"); break; }
                boolean on = !data.getBoolean("admin." + t.getUniqueId());
                data.set("admin." + t.getUniqueId(), on ? true : null);
                save();
                prefix(t);
                p.sendMessage("§aАдмин " + t.getName() + ": " + (on ? "выдан" : "снят"));
            }
            case "bet" -> {
                long max = tables.getOrDefault(u, 1_000_000L), n = a.length > 0 ? num(a[0]) : -1;
                if (n < 1000 || n > max) { p.sendMessage("§e/bet <от 1000 до " + max + ">"); break; }
                if (!take(p, n)) break;
                String k = "jp." + max;
                List<String> bets = data.getStringList(k);
                bets.add(u + ":" + n);
                if (bets.size() < 10) {
                    data.set(k, bets);
                    save();
                    p.sendMessage("§aСтавка принята. До розыгрыша ещё " + (10 - bets.size()));
                    break;
                }
                long bank = bets.stream().mapToLong(x -> Long.parseLong(x.split(":")[1])).sum();
                long roll = ThreadLocalRandom.current().nextLong(bank);
                for (String x : bets) {
                    roll -= Long.parseLong(x.split(":")[1]);
                    if (roll >= 0) continue;
                    UUID win = UUID.fromString(x.split(":")[0]);
                    data.set(k, null);
                    add(win, bank);
                    Bukkit.broadcastMessage("§6Казино: " + Bukkit.getOfflinePlayer(win).getName() + " выиграл " + bank);
                    break;
                }
            }
            case "shop" -> openShop(p);
            case "ah" -> {
                if (a.length < 2 || !a[0].equalsIgnoreCase("sell")) { openAh(p, a.length > 0 ? (int) Math.max(0, Math.min(num(a[0]), 1000) - 1) : 0); break; }
                long price = num(a[1]);
                ItemStack i = p.getInventory().getItemInMainHand();
                if (price < 0 || i.getType().isAir()) { p.sendMessage("§cВозьми предмет: /ah sell <цена>"); break; }
                var s = data.getConfigurationSection("ah");
                long mine = s == null ? 0 : s.getKeys(false).stream().filter(id -> u.toString().equals(s.getString(id + ".seller"))).count();
                if (mine >= Ranks.AUCTION[rank(p)]) { p.sendMessage("§cТвой лимит лотов: " + Ranks.AUCTION[rank(p)]); break; }
                String k = "ah." + UUID.randomUUID();
                data.set(k + ".seller", u.toString());
                data.set(k + ".price", price);
                data.set(k + ".item", i.clone());
                save();
                p.getInventory().setItemInMainHand(null);
                p.sendMessage("§aЛот выставлен");
            }
            case "casino" -> {
                long n = a.length > 0 ? num(a[0]) : -1;
                if (n < 1000 || n > 10_000_000) p.sendMessage("§c/casino <от 1000 до 10000000>");
                else if (take(p, n)) {
                    int chance = n < 10_000 ? 45 : n < 100_000 ? 35 : n < 1_000_000 ? 25 : 15;
                    p.sendMessage("§7Шанс: " + chance + "%");
                    boolean win = ThreadLocalRandom.current().nextInt(100) < chance;
                    if (win) add(u, n * 2);
                    p.sendMessage(win ? "§aВыигрыш: " + n * 2 : "§cПроигрыш");
                }
            }
            case "vanish" -> {
                boolean on = vanished.add(u);
                if (!on) vanished.remove(u);
                for (Player o : Bukkit.getOnlinePlayers()) if (o != p) { if (on) o.hidePlayer(this, p); else o.showPlayer(this, p); }
                p.sendMessage("§7Ваниш: " + (on ? "вкл" : "выкл"));
            }
            case "rank" -> {
                Player t = a.length > 1 ? Bukkit.getPlayerExact(a[0]) : null;
                int r = a.length > 1 ? Arrays.asList(RANKS).indexOf(a[1].toLowerCase()) : -1;
                if (t == null || r < 0) p.sendMessage("§c/rank <игрок> <player|villager|titan|knight|killer|magister|imperator|dragon>");
                else { data.set("rank." + t.getUniqueId(), r); save(); prefix(t); t.sendMessage("§6Твой донат: " + RANKS[r]); }
            }
            case "items" -> {
                ItemStack i = a.length > 0 ? custom(a[0]) : null;
                if (i == null) p.sendMessage("§e/items speed|power|life|guard|" + String.join("|", Items.SALE) + "");
                else give(p, i);
            }
            case "money" -> {
                Player t = a.length > 1 ? Bukkit.getPlayerExact(a[0]) : null;
                long n = a.length > 1 ? num(a[1]) : -1;
                if (t == null || n < 0) p.sendMessage("§c/money <игрок> <сумма>");
                else add(t.getUniqueId(), n);
            }
            case "npc" -> {
                String t = a.length > 0 ? a[0] : "";
                if (!List.of("shop", "ah", "casino", "killer", "quest", "buyer", "casino1", "casino10").contains(t)) { p.sendMessage("§c/npc shop|ah|casino|killer|quest|buyer|casino1|casino10"); break; }
                Villager v = p.getWorld().spawn(p.getLocation(), Villager.class);
                v.setAI(false);
                v.setRemoveWhenFarAway(false);
                v.setCustomName("§6" + t.toUpperCase());
                v.setCustomNameVisible(true);
                v.getPersistentDataContainer().set(npcKey, PersistentDataType.STRING, t);
            }
        }
        return true;
    }
}
