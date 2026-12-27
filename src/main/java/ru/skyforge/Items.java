package ru.skyforge;

import java.util.*;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

class Items implements Listener {
    static final String[] SALE = {"blade", "immortal", "vampire", "dragonblood", "immpotion", "drill", "fortune", "axe", "shovel", "rod", "elytra", "destroyer", "bow"};
    private static final long[] COST = {150, 250, 250, 30, 30, 150, 100, 60, 80, 60, 200, 200, 200};
    private final SkyForge pl;
    private final NamespacedKey usesKey;

    Items(SkyForge pl) {
        this.pl = pl;
        usesKey = new NamespacedKey(pl, "uses");
    }

    ItemStack make(String id) {
        ItemStack i;
        switch (id) {
            case "speed" -> i = base(id, Material.HEART_OF_THE_SEA, "§bСфера ветра");
            case "power" -> i = base(id, Material.MAGMA_CREAM, "§cСфера ярости");
            case "life" -> i = base(id, Material.SLIME_BALL, "§aСфера жизни");
            case "guard" -> i = base(id, Material.ENDER_EYE, "§9Сфера стража");
            case "wand" -> i = base(id, Material.GOLDEN_SHOVEL, "§eЛопата региона");
            case "pvpwand" -> i = base(id, Material.GOLDEN_HOE, "§cМотыга PvP-зон");
            case "blade" -> {
                i = base(id, Material.NETHERITE_SWORD, "§bМеч «Гнев небес»");
                ench(i, Enchantment.SHARPNESS, 7, Enchantment.FIRE_ASPECT, 2, Enchantment.UNBREAKING, 3, Enchantment.LOOTING, 3, Enchantment.MENDING, 1);
            }
            case "drill" -> {
                i = base(id, Material.NETHERITE_PICKAXE, "§6Кирка Крушителя", "§7Копает 3x3");
                ench(i, Enchantment.EFFICIENCY, 10, Enchantment.UNBREAKING, 5, Enchantment.MENDING, 1);
            }
            case "fortune" -> {
                i = base(id, Material.NETHERITE_PICKAXE, "§aКирка фортуны");
                ench(i, Enchantment.FORTUNE, 5, Enchantment.UNBREAKING, 3, Enchantment.EFFICIENCY, 5);
            }
            case "axe" -> {
                i = base(id, Material.NETHERITE_AXE, "§2Топор лесника");
                ench(i, Enchantment.EFFICIENCY, 5, Enchantment.UNBREAKING, 5, Enchantment.MENDING, 1);
            }
            case "shovel" -> {
                i = base(id, Material.NETHERITE_SHOVEL, "§eЛопата землекопа");
                ench(i, Enchantment.EFFICIENCY, 10, Enchantment.UNBREAKING, 5, Enchantment.FORTUNE, 5, Enchantment.MENDING, 1);
            }
            case "rod" -> {
                i = base(id, Material.FISHING_ROD, "§3Удача рыбака");
                ench(i, Enchantment.LUCK_OF_THE_SEA, 5, Enchantment.LURE, 3, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1);
            }
            case "elytra" -> {
                i = base(id, Material.ELYTRA, "§bЭлитры CraftMeta");
                ench(i, Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1);
            }
            case "destroyer" -> {
                i = base(id, Material.NETHERITE_SWORD, "§4Меч «Разрушитель»");
                ench(i, Enchantment.SHARPNESS, 10, Enchantment.FIRE_ASPECT, 2, Enchantment.LOOTING, 5,
                    Enchantment.SWEEPING_EDGE, 3, Enchantment.UNBREAKING, 5, Enchantment.MENDING, 1);
            }
            case "bow" -> {
                i = base(id, Material.BOW, "§e§lЛук Бога");
                ench(i, Enchantment.POWER, 10, Enchantment.FLAME, 1, Enchantment.PUNCH, 2, Enchantment.INFINITY, 1,
                    Enchantment.UNBREAKING, 5, Enchantment.MENDING, 1);
            }
            case "immortal" -> {
                i = base(id, Material.NETHER_STAR, "§dШар бессмертия", "§7В левой руке: +10 HP, +3 брони, +2 урона", "§7Авто-тотем: 3 раза");
                ItemMeta m = i.getItemMeta();
                stat(m, Attribute.GENERIC_MAX_HEALTH, 10, "imm_hp");
                stat(m, Attribute.GENERIC_ARMOR, 3, "imm_armor");
                stat(m, Attribute.GENERIC_ATTACK_DAMAGE, 2, "imm_dmg");
                m.getPersistentDataContainer().set(usesKey, PersistentDataType.INTEGER, 3);
                i.setItemMeta(m);
            }
            case "vampire" -> {
                i = base(id, Material.FERMENTED_SPIDER_EYE, "§4Шар вампира", "§7В левой руке: +5 брони, +5 урона", "§7+10 скорости атаки", "§7Удар ослепляет игрока на 10 сек");
                ItemMeta m = i.getItemMeta();
                stat(m, Attribute.GENERIC_ARMOR, 5, "vam_armor");
                stat(m, Attribute.GENERIC_ATTACK_DAMAGE, 5, "vam_dmg");
                stat(m, Attribute.GENERIC_ATTACK_SPEED, 10, "vam_speed");
                i.setItemMeta(m);
            }
            case "dragonblood" -> i = potion(id, "§cКровь дракона", Color.RED,
                new PotionEffect(PotionEffectType.STRENGTH, 2400, 2), new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 6000, 0),
                new PotionEffect(PotionEffectType.REGENERATION, 2400, 1));
            case "immpotion" -> i = potion(id, "§eЗелье бессмертия", Color.YELLOW,
                new PotionEffect(PotionEffectType.HEALTH_BOOST, 3000, 0), new PotionEffect(PotionEffectType.REGENERATION, 3000, 0),
                new PotionEffect(PotionEffectType.ABSORPTION, 2400, 0));
            default -> { return null; }
        }
        return i;
    }
    private ItemStack base(String id, Material mat, String name, String... lore) {
        ItemStack i = new ItemStack(mat);
        ItemMeta m = i.getItemMeta();
        m.setDisplayName(name);
        if (lore.length > 0) m.setLore(List.of(lore));
        m.getPersistentDataContainer().set(new NamespacedKey(pl, "item"), PersistentDataType.STRING, id);
        i.setItemMeta(m);
        return i;
    }
    private void ench(ItemStack i, Object... pairs) {
        for (int n = 0; n < pairs.length; n += 2) i.addUnsafeEnchantment((Enchantment) pairs[n], (Integer) pairs[n + 1]);
    }
    private void stat(ItemMeta m, Attribute a, double v, String key) {
        m.addAttributeModifier(a, new AttributeModifier(new NamespacedKey(pl, key), v, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.OFFHAND));
    }
    private ItemStack potion(String id, String name, Color color, PotionEffect... effects) {
        ItemStack i = base(id, Material.POTION, name);
        PotionMeta m = (PotionMeta) i.getItemMeta();
        m.setColor(color);
        for (PotionEffect e : effects) m.addCustomEffect(e, true);
        i.setItemMeta(m);
        return i;
    }

    void openShop(Player p) {
        var m = new SkyForge.Menu("shopmain", "Магазин");
        m.inv.setItem(20, base("menu", Material.BREAD, "§aРесурсы и еда", "§7За монеты"));
        m.inv.setItem(24, base("menu", Material.NETHER_STAR, "§dДонат-предметы", "§7За кантики"));
        p.openInventory(m.inv);
    }
    private void openSale(Player p) {
        var m = new SkyForge.Menu("sale", "Донат-предметы");
        for (int n = 0; n < SALE.length; n++) {
            ItemStack i = make(SALE[n]);
            ItemMeta meta = i.getItemMeta();
            List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
            lore.add("§bЦена: " + COST[n] + " кантиков");
            meta.setLore(lore);
            i.setItemMeta(meta);
            m.inv.setItem(n, i);
        }
        p.openInventory(m.inv);
    }
    @EventHandler public void click(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof SkyForge.Menu m)) return;
        int s = e.getRawSlot();
        Player p = (Player) e.getWhoClicked();
        if (m.type.equals("shopmain")) {
            e.setCancelled(true);
            if (s == 20) Bukkit.getScheduler().runTask(pl, () -> pl.openResources(p));
            if (s == 24) Bukkit.getScheduler().runTask(pl, () -> openSale(p));
        } else if (m.type.equals("sale")) {
            e.setCancelled(true);
            if (s < 0 || s >= SALE.length) return;
            String k = "kantik." + p.getUniqueId();
            if (pl.data.getLong(k) < COST[s]) { p.sendMessage("§cНе хватает кантиков"); return; }
            if (p.getInventory().firstEmpty() < 0) { p.sendMessage("§cИнвентарь полон"); return; }
            pl.data.set(k, pl.data.getLong(k) - COST[s]);
            pl.save();
            pl.give(p, make(SALE[s]));
        }
    }

    @EventHandler public void totem(EntityResurrectEvent e) {
        if (!e.isCancelled() || !(e.getEntity() instanceof Player p)) return;
        ItemStack orb = p.getInventory().getItemInOffHand();
        if (!pl.idOf(orb).equals("immortal")) return;
        ItemMeta m = orb.getItemMeta();
        int uses = m.getPersistentDataContainer().getOrDefault(usesKey, PersistentDataType.INTEGER, 0);
        if (uses < 1) return;
        m.getPersistentDataContainer().set(usesKey, PersistentDataType.INTEGER, uses - 1);
        m.setLore(List.of("§7В левой руке: +10 HP, +3 брони, +2 урона", "§7Авто-тотем, осталось: " + (uses - 1)));
        orb.setItemMeta(m);
        p.getInventory().setItemInOffHand(orb);
        e.setCancelled(false);
        p.sendMessage("§dШар спас тебя! Осталось: " + (uses - 1));
    }
    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH) public void vampire(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player a && e.getEntity() instanceof Player v && pl.idOf(a.getInventory().getItemInOffHand()).equals("vampire"))
            v.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 200, 0));
    }
}
