package ru.reallyworld.clone;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class ReallyWorldClone extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private final Map<UUID, Integer> immortalityUses = new HashMap<>();
    private final Set<UUID> pendingTotem = new HashSet<>();
    private File dataFile;
    private YamlConfiguration data;
    private NamespacedKey itemKey;

    private static final List<String> RANKS = List.of(
            "Игрок", "Гон", "Дракон", "Император", "Магистр", "Варнор", "Авенжер", "Титан"
    );

    @Override public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "players.yml");
        if (!dataFile.exists()) {
            getDataFolder().mkdirs();
            try { dataFile.createNewFile(); } catch (IOException e) { getLogger().severe(e.getMessage()); }
        }
        data = YamlConfiguration.loadConfiguration(dataFile);
        itemKey = new NamespacedKey(this, "rw_item");
        for (String cmd : List.of("кантики", "donshop", "rwadmin", "rank", "balance")) {
            Objects.requireNonNull(getCommand(cmd)).setExecutor(this);
            Objects.requireNonNull(getCommand(cmd)).setTabCompleter(this);
        }
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("ReallyWorldClone enabled.");
    }

    @Override public void onDisable() { saveData(); }

    private void saveData() {
        try { data.save(dataFile); } catch (IOException e) { getLogger().severe("Не удалось сохранить players.yml: " + e.getMessage()); }
    }

    private String path(Player p, String key) { return "players." + p.getUniqueId() + "." + key; }
    private int coins(Player p) { return data.getInt(path(p, "kantiki"), 0); }
    private void coins(Player p, int amount) { data.set(path(p, "kantiki"), Math.max(0, amount)); saveData(); }
    private String rank(Player p) { return data.getString(path(p, "rank"), "Игрок"); }
    private void rank(Player p, String value) { data.set(path(p, "rank"), value); saveData(); }
    private int money(Player p) { return data.getInt(path(p, "money"), 0); }
    private void money(Player p, int amount) { data.set(path(p, "money"), Math.max(0, amount)); saveData(); }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if (cmd.equals("donshop")) {
            if (!(sender instanceof Player p)) { sender.sendMessage("Команда доступна только игроку."); return true; }
            openShop(p); return true;
        }
        if (cmd.equals("кантики")) {
            if (args.length == 1 && sender.hasPermission("reallyworld.admin")) {
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) { sender.sendMessage("§cИгрок не найден."); return true; }
                sender.sendMessage("§6Кантики игрока §e" + target.getName() + "§6: §f" + coins(target)); return true;
            }
            if (!(sender instanceof Player p)) { sender.sendMessage("Использование: /кантики <игрок>"); return true; }
            p.sendMessage("§6Ваш баланс: §e" + coins(p) + " Кантиков"); return true;
        }
        if (cmd.equals("balance")) {
            if (!(sender instanceof Player p)) { sender.sendMessage("Команда только для игрока."); return true; }
            p.sendMessage("§aБаланс: §f" + money(p) + "$"); return true;
        }
        if (cmd.equals("rank")) {
            if (!(sender instanceof Player p)) { sender.sendMessage("Команда только для игрока."); return true; }
            p.sendMessage("§6Ваш ранг: §e" + rank(p)); return true;
        }
        if (cmd.equals("rwadmin")) {
            if (!sender.hasPermission("reallyworld.admin")) { sender.sendMessage("§cНет прав."); return true; }
            if (args.length < 3) { sender.sendMessage("§e/rwadmin give|take <игрок> <количество>"); sender.sendMessage("§e/rwadmin set <игрок> <количество>"); sender.sendMessage("§e/rwadmin rank <игрок> <ранг>"); return true; }
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) { sender.sendMessage("§cИгрок должен быть онлайн."); return true; }
            if (args[0].equalsIgnoreCase("rank")) {
                String wanted = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                if (!RANKS.contains(wanted)) { sender.sendMessage("§cТакого ранга нет. Доступно: " + String.join(", ", RANKS)); return true; }
                rank(target, wanted); sender.sendMessage("§aРанг игрока изменён."); target.sendMessage("§6Ваш новый ранг: §e" + wanted); return true;
            }
            int amount;
            try { amount = Integer.parseInt(args[2]); } catch (NumberFormatException ex) { sender.sendMessage("§cКоличество должно быть числом."); return true; }
            if (amount < 0) { sender.sendMessage("§cКоличество не может быть отрицательным."); return true; }
            int current = coins(target);
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "give" -> coins(target, current + amount);
                case "take" -> coins(target, Math.max(0, current - amount));
                case "set" -> coins(target, amount);
                default -> { sender.sendMessage("§cНеизвестное действие."); return true; }
            }
            sender.sendMessage("§aБаланс Кантиков обновлён. Новый баланс: " + coins(target));
            target.sendMessage("§6Ваш баланс Кантиков: §e" + coins(target));
            return true;
        }
        return true;
    }

    private void openShop(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, "§8Донат-магазин §6| §eКантики");
        inv.setItem(4, named(Material.GOLD_INGOT, "§6Ваши Кантики: §e" + coins(p), List.of("§7Валюта донат-магазина")));
        inv.setItem(10, customItem("heaven_wrath", Material.NETHERITE_SWORD, "§cМеч Гнев небес", List.of("§7Острота VII, Заговор огня II", "§7Прочность III, Добыча III, Починка", "§eЦена: 500 Кантиков")));
        inv.setItem(11, customItem("immortality_orb", Material.TOTEM_OF_UNDYING, "§6Шар бессмертия", List.of("§7+10 HP, +3 брони, +2 урона", "§7Автототем: до 3 срабатываний", "§eЦена: 700 Кантиков")));
        inv.setItem(12, customItem("vampire_orb", Material.ENDER_EYE, "§5Шар вампира", List.of("§7+5 брони, +5 урона", "§7+10 скорости атаки", "§7Способность: слепота 10 сек.", "§eЦена: 700 Кантиков")));
        inv.setItem(14, customItem("dragon_blood", Material.POTION, "§cКровь дракона", List.of("§7Сила III — 2 мин.", "§7Огнестойкость — 5 мин.", "§7Регенерация II — 2 мин.", "§eЦена: 150 Кантиков")));
        inv.setItem(15, customItem("immortality_potion", Material.POTION, "§dЗелье бессмертия", List.of("§7Прилив здоровья — 2:30", "§7Регенерация I — 2:30", "§7Поглощение — 2 мин.", "§eЦена: 150 Кантиков")));
        inv.setItem(19, customItem("crusher_pickaxe", Material.NETHERITE_PICKAXE, "§bКирка Крушителя", List.of("§7Эффективность X, Прочность V", "§7Бур 3×3, Починка", "§eЦена: 600 Кантиков")));
        inv.setItem(20, customItem("fortune_pickaxe", Material.NETHERITE_PICKAXE, "§eКирка Фортуны", List.of("§7Удача V, Прочность III", "§7Эффективность V", "§eЦена: 500 Кантиков")));
        inv.setItem(21, customItem("lumber_axe", Material.NETHERITE_AXE, "§6Топор Лесника", List.of("§7Эффективность V, Прочность V, Починка", "§eЦена: 450 Кантиков")));
        inv.setItem(22, customItem("digger_shovel", Material.NETHERITE_SHOVEL, "§aЛопата Землекопа", List.of("§7Эффективность X, Прочность V", "§7Удача V, Починка", "§eЦена: 500 Кантиков")));
        inv.setItem(23, customItem("fisher_rod", Material.FISHING_ROD, "§bУдача рыбака", List.of("§7Удача V, Приманка III", "§7Прочность III, Починка", "§eЦена: 400 Кантиков")));
        inv.setItem(31, customItem("resource_bundle", Material.IRON_INGOT, "§fНабор ресурсов", List.of("§764 железных слитков", "§eЦена: 100 Кантиков")));
        p.openInventory(inv);
    }

    private ItemStack customItem(String id, Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        return item;
    }
    private ItemStack named(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material); ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name); meta.setLore(lore); item.setItemMeta(meta); return item;
    }
    private void enchant(ItemStack item, Enchantment ench, int level) { item.addUnsafeEnchantment(ench, level); }
    private ItemStack purchased(String id) {
        ItemStack item;
        switch (id) {
            case "heaven_wrath" -> { item = new ItemStack(Material.NETHERITE_SWORD); enchant(item, Enchantment.SHARPNESS, 7); enchant(item, Enchantment.FIRE_ASPECT, 2); enchant(item, Enchantment.UNBREAKING, 3); enchant(item, Enchantment.LOOTING, 3); enchant(item, Enchantment.MENDING, 1); }
            case "immortality_orb" -> item = customItem(id, Material.TOTEM_OF_UNDYING, "§6Шар бессмертия", List.of("§7Автототем: осталось 3 срабатывания"));
            case "vampire_orb" -> item = customItem(id, Material.ENDER_EYE, "§5Шар вампира", List.of("§7ПКМ: слепота ближайшим игрокам"));
            case "dragon_blood", "immortality_potion" -> item = customItem(id, Material.POTION, id.equals("dragon_blood") ? "§cКровь дракона" : "§dЗелье бессмертия", List.of("§7Особое зелье ReallyWorldClone"));
            case "crusher_pickaxe" -> { item = new ItemStack(Material.NETHERITE_PICKAXE); enchant(item, Enchantment.EFFICIENCY, 10); enchant(item, Enchantment.UNBREAKING, 5); enchant(item, Enchantment.MENDING, 1); }
            case "fortune_pickaxe" -> { item = new ItemStack(Material.NETHERITE_PICKAXE); enchant(item, Enchantment.FORTUNE, 5); enchant(item, Enchantment.UNBREAKING, 3); enchant(item, Enchantment.EFFICIENCY, 5); }
            case "lumber_axe" -> { item = new ItemStack(Material.NETHERITE_AXE); enchant(item, Enchantment.EFFICIENCY, 5); enchant(item, Enchantment.UNBREAKING, 5); enchant(item, Enchantment.MENDING, 1); }
            case "digger_shovel" -> { item = new ItemStack(Material.NETHERITE_SHOVEL); enchant(item, Enchantment.EFFICIENCY, 10); enchant(item, Enchantment.UNBREAKING, 5); enchant(item, Enchantment.FORTUNE, 5); enchant(item, Enchantment.MENDING, 1); }
            case "fisher_rod" -> { item = new ItemStack(Material.FISHING_ROD); enchant(item, Enchantment.LUCK_OF_THE_SEA, 5); enchant(item, Enchantment.LURE, 3); enchant(item, Enchantment.UNBREAKING, 3); enchant(item, Enchantment.MENDING, 1); }
            default -> { item = new ItemStack(Material.IRON_INGOT, 64); }
        }
        if (item.getItemMeta() != null && !item.getItemMeta().getPersistentDataContainer().has(itemKey)) {
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(switch (id) {
                case "heaven_wrath" -> "§cМеч Гнев небес";
                case "crusher_pickaxe" -> "§bКирка Крушителя";
                case "fortune_pickaxe" -> "§eКирка Фортуны";
                case "lumber_axe" -> "§6Топор Лесника";
                case "digger_shovel" -> "§aЛопата Землекопа";
                case "fisher_rod" -> "§bУдача рыбака";
                default -> "§fДонатный предмет";
            });
            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, id);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler public void onInventoryClick(org.bukkit.event.inventory.InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (!e.getView().getTitle().equals("§8Донат-магазин §6| §eКантики")) return;
        e.setCancelled(true);
        ItemStack clicked = e.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        String id = clicked.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING);
        if (id == null || id.equals("resource_bundle") && false) return;
        int price = switch (id) {
            case "heaven_wrath" -> 500; case "immortality_orb", "vampire_orb" -> 700;
            case "dragon_blood", "immortality_potion" -> 150; case "crusher_pickaxe" -> 600;
            case "fortune_pickaxe", "digger_shovel" -> 500; case "lumber_axe" -> 450;
            case "fisher_rod" -> 400; case "resource_bundle" -> 100; default -> Integer.MAX_VALUE;
        };
        if (coins(p) < price) { p.sendMessage("§cНедостаточно Кантиков! Нужно: " + price); return; }
        coins(p, coins(p) - price);
        if (id.equals("resource_bundle")) {
            p.getInventory().addItem(new ItemStack(Material.IRON_INGOT, 64));
        } else p.getInventory().addItem(purchased(id));
        p.sendMessage("§aПокупка успешна! Списано §e" + price + " §aКантиков.");
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
        openShop(p);
    }

    @EventHandler public void onInteract(PlayerInteractEvent e) {
        if (e.getItem() == null || !e.getItem().hasItemMeta()) return;
        String id = e.getItem().getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING);
        if (id == null) return;
        Player p = e.getPlayer();
        if (id.equals("vampire_orb") && (e.getAction().isRightClick())) {
            e.setCancelled(true);
            for (Player target : p.getWorld().getPlayers()) {
                if (!target.equals(p) && target.getLocation().distance(p.getLocation()) <= 12)
                    target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 200, 0));
            }
            p.sendMessage("§5Шар вампира активирован!");
        } else if (id.equals("dragon_blood") && (e.getAction().isRightClick())) {
            e.setCancelled(true);
            p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 2400, 2));
            p.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 6000, 0));
            p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 2400, 1));
            consumeOne(e.getItem(), p);
        } else if (id.equals("immortality_potion") && (e.getAction().isRightClick())) {
            e.setCancelled(true);
            p.addPotionEffect(new PotionEffect(PotionEffectType.HEALTH_BOOST, 3000, 0));
            p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 3000, 0));
            p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 2400, 0));
            consumeOne(e.getItem(), p);
        }
    }
    private void consumeOne(ItemStack item, Player p) {
        if (item.getAmount() <= 1) p.getInventory().setItemInMainHand(null); else item.setAmount(item.getAmount() - 1);
    }

    @EventHandler public void onLethalDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getFinalDamage() < p.getHealth()) return;
        ItemStack off = p.getInventory().getItemInOffHand();
        ItemStack main = p.getInventory().getItemInMainHand();
        ItemStack orb = isId(off, "immortality_orb") ? off : isId(main, "immortality_orb") ? main : null;
        if (orb == null) return;
        int used = immortalityUses.getOrDefault(p.getUniqueId(), 0);
        if (used >= 3) return;
        e.setCancelled(true);
        p.setHealth(1.0);
        p.setNoDamageTicks(40);
        immortalityUses.put(p.getUniqueId(), used + 1);
        p.sendMessage("§6Шар бессмертия спас вас! §eОсталось срабатываний: " + (2 - used));
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_TOTEM_USE, 1f, 1f);
        if (orb.getType() == Material.TOTEM_OF_UNDYING) {
            if (orb == off) p.getInventory().setItemInOffHand(null); else p.getInventory().setItemInMainHand(null);
        }
    }
    private boolean isId(ItemStack item, String id) {
        return item != null && item.hasItemMeta() && id.equals(item.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING));
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("rwadmin") && args.length == 1) return List.of("give", "take", "set", "rank");
        if (command.getName().equalsIgnoreCase("rwadmin") && args.length == 2) return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        if (command.getName().equalsIgnoreCase("rwadmin") && args.length == 3 && args[0].equalsIgnoreCase("rank")) return RANKS;
        return Collections.emptyList();
    }
}
