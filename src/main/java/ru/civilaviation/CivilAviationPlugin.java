package ru.civilaviation;

import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import ru.civilaviation.command.PlaneCommand;
import ru.civilaviation.listener.PlaneListener;
import ru.civilaviation.manager.PlaneManager;
import ru.civilaviation.model.PlaneModel;
import ru.civilaviation.model.PlaneSpec;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.logging.Level;

/** Главный класс плагина CivilAviation1985 (Paper 26.1.2, Java 25). */
public final class CivilAviationPlugin extends JavaPlugin {
    private static final List<String> DEFAULT_MODELS = List.of(
            "airforce_one", "tu154", "il62", "an24", "b737", "b747", "dc10"
    );

    private Map<String, PlaneSpec> specs = new LinkedHashMap<>();
    private Map<String, PlaneModel> models = new LinkedHashMap<>();
    private PlaneManager manager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        ensureDefaultResources();
        loadSpecsAndModels();

        manager = new PlaneManager(this);
        manager.loadSaved();

        PluginCommand cmd = getCommand("plane");
        if (cmd != null) {
            PlaneCommand exec = new PlaneCommand(this);
            cmd.setExecutor(exec);
            cmd.setTabCompleter(exec);
        }

        getServer().getPluginManager().registerEvents(new PlaneListener(this), this);
        getServer().getScheduler().runTaskTimer(this, manager::tick, 1L, 1L);

        long saveTicks = Math.max(200L, getConfig().getLong("settings.autosave-seconds", 60L) * 20L);
        getServer().getScheduler().runTaskTimer(this, manager::saveAll, saveTicks, saveTicks);

        getLogger().info("CivilAviation1985 v2.0 запущен! Моделей: " + models.size() + ", ТТХ: " + specs.size());
    }

    @Override
    public void onDisable() {
        if (manager != null) {
            manager.saveAll();
            manager.clearAll();
        }
    }

    public void reloadPluginData() {
        reloadConfig();
        ensureDefaultResources();
        loadSpecsAndModels();
        if (manager != null) manager.refreshAll();
    }

    private void ensureDefaultResources() {
        File pf = new File(getDataFolder(), "planes.yml");
        if (!pf.exists()) saveResource("planes.yml", false);
        File md = new File(getDataFolder(), "models");
        if (!md.exists()) md.mkdirs();
        for (String id : DEFAULT_MODELS) {
            File f = new File(md, id + ".json");
            if (!f.exists()) saveResource("models/" + id + ".json", false);
        }
    }

    private void loadSpecsAndModels() {
        FileConfiguration cfg = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "planes.yml"));
        this.specs = PlaneSpec.loadAll(cfg);

        Map<String, PlaneModel> loaded = new LinkedHashMap<>();
        Path md = getDataFolder().toPath().resolve("models");
        if (Files.isDirectory(md)) {
            try (var stream = Files.list(md)) {
                for (Path p : stream.filter(x -> x.toString().endsWith(".json")).sorted().toList()) {
                    String fn = p.getFileName().toString();
                    String fid = fn.substring(0, fn.length() - 5).toLowerCase(Locale.ROOT);
                    try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                        PlaneModel m = PlaneModel.load(r, fid, getLogger());
                        loaded.put(m.id().toLowerCase(Locale.ROOT), m);
                    } catch (Exception e) {
                        getLogger().log(Level.WARNING, "Ошибка загрузки модели " + fn, e);
                    }
                }
            } catch (IOException e) {
                getLogger().log(Level.WARNING, "Не удалось прочитать папку models/", e);
            }
        }
        this.models = loaded;
    }

    public Map<String, PlaneSpec> specs() { return Collections.unmodifiableMap(specs); }
    public PlaneSpec spec(String id) { return id == null ? null : specs.get(id.toLowerCase(Locale.ROOT)); }
    public PlaneModel model(String id) { return id == null ? null : models.get(id.toLowerCase(Locale.ROOT)); }
    public PlaneManager manager() { return manager; }
}
