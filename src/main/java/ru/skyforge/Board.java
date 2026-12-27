package ru.skyforge;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.scoreboard.*;

class Board implements Listener {
    private final SkyForge pl;
    private final Events events;

    Board(SkyForge pl, Events events) {
        this.pl = pl;
        this.events = events;
        Bukkit.getScheduler().runTaskTimer(pl, () -> Bukkit.getOnlinePlayers().forEach(this::update), 20, 20);
    }

    private int stat(String key, Player p, int def) { return pl.data.getInt(key + "." + p.getUniqueId(), def); }

    private void update(Player p) {
        Scoreboard b = p.getScoreboard();
        if (b.getObjective("sf") == null) {
            b = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective o = b.registerNewObjective("sf", Criteria.DUMMY, "§6§lCRAFTMETA");
            o.setDisplaySlot(DisplaySlot.SIDEBAR);
            o.numberFormat(NumberFormat.blank());
            p.setScoreboard(b);
        }
        int r = stat("rank", p, 0);
        String clan = events.clanOf(p.getUniqueId());
        String rank = pl.data.getBoolean("admin." + p.getUniqueId()) ? "§4ADMIN" : r == 0 ? "§7Игрок" : SkyForge.COLORS[r] + SkyForge.RANKS[r].toUpperCase();
        String[] lines = {
            " ",
            "§fНик: §6" + p.getName(),
            "§fРанг: " + rank,
            "§fКлан: §7" + (clan == null ? "нет" : clan),
            "§fУ/С: §6" + stat("kills", p, 0) + "§7/§6" + stat("deaths", p, 0),
            "§fELO: §6" + stat("elo", p, 1000),
            "  ",
            "§fБаланс: §a" + String.format("%,d", pl.bal(p.getUniqueId())),
            "§fКантики: §b" + pl.data.getLong("kantik." + p.getUniqueId()),
            "   ",
            "§fПинг: §e" + p.getPing() + " мс"
        };
        Objective o = b.getObjective("sf");
        for (int i = 0; i < lines.length; i++) {
            String entry = ChatColor.values()[i].toString() + "§r";
            Team t = b.getTeam("l" + i);
            if (t == null) {
                t = b.registerNewTeam("l" + i);
                t.addEntry(entry);
                o.getScore(entry).setScore(lines.length - i);
            }
            t.setPrefix(lines[i]);
        }
        // порядок в табе по названию команды: админ, затем dragon ... игрок
        for (Player x : Bukkit.getOnlinePlayers()) {
            boolean adm = pl.data.getBoolean("admin." + x.getUniqueId());
            String name = "r" + (adm ? 0 : 8 - stat("rank", x, 0));
            Team t = b.getTeam(name);
            if (t == null) {
                t = b.registerNewTeam(name);
                if (adm) { t.setPrefix("§4§l[ADMIN] §r"); t.setColor(ChatColor.RED); }
            }
            if (!t.hasEntry(x.getName())) t.addEntry(x.getName());
        }
    }

    @EventHandler public void death(PlayerDeathEvent e) {
        Player v = e.getEntity(), k = v.getKiller();
        pl.data.set("deaths." + v.getUniqueId(), stat("deaths", v, 0) + 1);
        if (k != null && k != v) {
            pl.data.set("kills." + k.getUniqueId(), stat("kills", k, 0) + 1);
            pl.data.set("elo." + k.getUniqueId(), stat("elo", k, 1000) + 10);
            pl.data.set("elo." + v.getUniqueId(), Math.max(0, stat("elo", v, 1000) - 10));
        }
        pl.save();
    }
}
