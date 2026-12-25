package ru.civilaviation.command;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import ru.civilaviation.CivilAviationPlugin;
import ru.civilaviation.entity.PlaneInstance;
import ru.civilaviation.model.PlaneModel;
import ru.civilaviation.model.PlaneSpec;
import ru.civilaviation.util.PlaneItems;

import java.util.*;

/** Команда /plane для просмотра моделей, спавна, выдачи, заправки и удаления самолётов. */
public final class PlaneCommand implements TabExecutor {
    private static final List<String> SUBS_USER = List.of("help", "list", "info");
    private static final List<String> SUBS_ADMIN = List.of("help", "list", "info", "spawn", "give",
            "active", "fuel", "repair", "remove", "reload");
    private final CivilAviationPlugin plugin;

    public PlaneCommand(CivilAviationPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list" -> list(s);
            case "info" -> info(s, args);
            case "spawn" -> spawn(s, args);
            case "give" -> give(s, args);
            case "active" -> active(s);
            case "fuel" -> fuel(s);
            case "repair" -> repair(s);
            case "remove" -> remove(s, args);
            case "reload" -> reload(s);
            default -> help(s);
        }
        return true;
    }

    private boolean needAdmin(CommandSender s) {
        if (!s.hasPermission("civilaviation.admin")) {
            s.sendMessage("§cТребуется право civilaviation.admin (op).");
            return true;
        }
        return false;
    }

    private void help(CommandSender s) {
        s.sendMessage("§b=== CivilAviation 1985 (СССР и США) ===");
        s.sendMessage("§e/plane list §7— все 7 самолётов (СССР, США + Air Force One)");
        s.sendMessage("§e/plane info <id> §7— подробные ТТХ самолёта");
        if (s.hasPermission("civilaviation.admin")) {
            s.sendMessage("§e/plane spawn <id> §7— поставить самолёт перед собой");
            s.sendMessage("§e/plane give <ник> <id> §7— выдать предмет спавна");
            s.sendMessage("§e/plane active §7— все самолёты в мире");
            s.sendMessage("§e/plane fuel | repair §7— заправить / починить ближайший");
            s.sendMessage("§e/plane remove [all] §7— удалить ближайший или все самолёты");
            s.sendMessage("§e/plane reload §7— перезагрузить конфиги и модели");
        }
    }

    private void list(CommandSender s) {
        s.sendMessage("§bГражданские самолёты 1985 года (" + plugin.specs().size() + "):");
        for (PlaneSpec sp : plugin.specs().values()) {
            PlaneModel m = plugin.model(sp.id());
            int pas = m == null ? 0 : m.passengerSeats().size();
            s.sendMessage("§a● §e" + sp.id() + " §7— §f" + sp.displayName()
                    + " §8[" + sp.faction() + "] §7(1+" + pas + " мест, " + (sp.isProp() ? "винтовой" : "реактивный") + ")");
        }
    }

    private void info(CommandSender s, String[] args) {
        if (args.length < 2) { s.sendMessage("§eИспользование: /plane info <id>"); return; }
        PlaneSpec sp = plugin.spec(args[1].toLowerCase(Locale.ROOT));
        PlaneModel m = plugin.model(args[1].toLowerCase(Locale.ROOT));
        if (sp == null) { s.sendMessage("§cМодель не найдена. Список: /plane list"); return; }
        s.sendMessage("§b" + sp.displayName() + " §7[" + sp.faction() + "]");
        s.sendMessage("§7" + sp.description());
        s.sendMessage("§7Двигатели: §f" + (sp.isProp() ? "Турбовинтовые" : "Турбореактивные")
                + " §7| Мест: §f1 пилот + " + (m == null ? 0 : m.passengerSeats().size()) + " пасс.");
        s.sendMessage("§7Прочность: §a" + (int) sp.maxHp() + " HP §7| Скорость отрыва: §f"
                + (int) Math.round(sp.takeoffSpeed() * 20 * 3.6 * 4.5) + " км/ч");
    }

    private void spawn(CommandSender s, String[] args) {
        if (needAdmin(s)) return;
        if (!(s instanceof Player p)) { s.sendMessage("§cТолько для игрока."); return; }
        if (args.length < 2) { p.sendMessage("§eИспользование: /plane spawn <id>"); return; }
        double rad = Math.toRadians(p.getLocation().getYaw());
        Location loc = p.getLocation().clone().add(-Math.sin(rad) * 8.0, 0.0, Math.cos(rad) * 8.0);
        PlaneInstance pl = plugin.manager().spawnPlane(args[1].toLowerCase(Locale.ROOT), loc, p.getLocation().getYaw(), p.getUniqueId(), p.getName());
        if (pl == null) { p.sendMessage("§cНе удалось заспавнить. Проверьте /plane list или лимит."); return; }
        p.sendMessage("§aЗаспавнен: §b" + pl.spec.displayName() + " §7(ПКМ по корпусу — сесть)");
    }

    private void give(CommandSender s, String[] args) {
        if (needAdmin(s)) return;
        if (args.length < 3) { s.sendMessage("§eИспользование: /plane give <ник> <id>"); return; }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) { s.sendMessage("§cИгрок не в сети."); return; }
        PlaneSpec sp = plugin.spec(args[2].toLowerCase(Locale.ROOT));
        if (sp == null) { s.sendMessage("§cНеизвестная модель. Список: /plane list"); return; }
        target.getInventory().addItem(PlaneItems.createSpawnItem(plugin, sp, plugin.model(sp.id())));
        s.sendMessage("§aВыдан самолёт §b" + sp.displayName() + " §aигроку §f" + target.getName());
    }

    private void active(CommandSender s) {
        if (needAdmin(s)) return;
        s.sendMessage("§bСамолётов на сервере: " + plugin.manager().allPlanes().size());
        for (PlaneInstance p : plugin.manager().allPlanes()) {
            s.sendMessage("§e" + p.spec.displayName() + " §7(" + p.worldName + " " + (int) p.x + " " + (int) p.y + " " + (int) p.z
                    + ") §aHP:" + (int) p.hp + " §7Топл:" + (int) Math.round(p.fuel) + "%");
        }
    }

    private void fuel(CommandSender s) {
        if (needAdmin(s) || !(s instanceof Player p)) return;
        PlaneInstance pl = targetPlane(p);
        if (pl == null) { p.sendMessage("§cРядом нет самолёта (до 18 блоков)."); return; }
        pl.fuel = pl.spec.maxFuel();
        p.sendMessage("§a" + pl.spec.displayName() + " заправлен на 100%!");
    }

    private void repair(CommandSender s) {
        if (needAdmin(s) || !(s instanceof Player p)) return;
        PlaneInstance pl = targetPlane(p);
        if (pl == null) { p.sendMessage("§cРядом нет самолёта (до 18 блоков)."); return; }
        pl.hp = pl.spec.maxHp();
        p.sendMessage("§a" + pl.spec.displayName() + " полностью отремонтирован!");
    }

    private void remove(CommandSender s, String[] args) {
        if (needAdmin(s)) return;
        if (args.length >= 2 && args[1].equalsIgnoreCase("all")) {
            s.sendMessage("§aУдалено самолётов: " + plugin.manager().clearAll());
            return;
        }
        if (!(s instanceof Player p)) { s.sendMessage("§cИз консоли: /plane remove all"); return; }
        PlaneInstance pl = targetPlane(p);
        if (pl == null) { p.sendMessage("§cРядом нет самолёта (до 18 блоков)."); return; }
        plugin.manager().removePlane(pl);
        p.sendMessage("§aУдалён: " + pl.spec.displayName());
    }

    private void reload(CommandSender s) {
        if (needAdmin(s)) return;
        plugin.reloadPluginData();
        s.sendMessage("§aКонфиги и 3D-модели самолётов перезагружены (" + plugin.specs().size() + ").");
    }

    private PlaneInstance targetPlane(Player p) {
        PlaneInstance cur = plugin.manager().findByPlayer(p);
        return cur != null ? cur : plugin.manager().findNearest(p.getLocation(), 18.0);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        List<String> out = new ArrayList<>();
        String last = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            for (String s : (sender.hasPermission("civilaviation.admin") ? SUBS_ADMIN : SUBS_USER))
                if (s.startsWith(last)) out.add(s);
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && (sub.equals("info") || sub.equals("spawn"))) {
            for (String id : plugin.specs().keySet()) if (id.startsWith(last)) out.add(id);
        } else if (args.length == 2 && sub.equals("give")) {
            for (Player p : Bukkit.getOnlinePlayers()) if (p.getName().toLowerCase(Locale.ROOT).startsWith(last)) out.add(p.getName());
        } else if (args.length == 3 && sub.equals("give")) {
            for (String id : plugin.specs().keySet()) if (id.startsWith(last)) out.add(id);
        } else if (args.length == 2 && sub.equals("remove") && "all".startsWith(last)) {
            out.add("all");
        }
        return out;
    }
}
