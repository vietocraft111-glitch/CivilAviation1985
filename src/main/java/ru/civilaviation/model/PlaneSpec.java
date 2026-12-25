package ru.civilaviation.model;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.*;

/** Лётные характеристики самолёта из planes.yml. */
public record PlaneSpec(
        String id,
        String displayName,
        String faction,
        String description,
        String engineType,
        double cruiseSpeed,
        double takeoffSpeed,
        double accel,
        double turnRate,
        double pitchRate,
        double maxHp,
        double maxFuel,
        double fuelBurnPerTick
) {
    public boolean isProp() { return "prop".equalsIgnoreCase(engineType); }

    public static Map<String, PlaneSpec> loadAll(FileConfiguration cfg) {
        Map<String, PlaneSpec> map = new LinkedHashMap<>();
        ConfigurationSection root = cfg.getConfigurationSection("planes");
        if (root == null) return map;
        for (String key : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            String id = key.toLowerCase(Locale.ROOT);
            map.put(id, new PlaneSpec(
                    id,
                    s.getString("display-name", id),
                    s.getString("faction", "1985"),
                    s.getString("description", ""),
                    s.getString("engine-type", "jet"),
                    Math.max(0.4, s.getDouble("cruise-speed", 1.0)),
                    Math.max(0.2, s.getDouble("takeoff-speed", 0.4)),
                    Math.max(0.005, s.getDouble("accel", 0.015)),
                    Math.max(0.8, s.getDouble("turn-rate", 2.2)),
                    Math.max(0.8, s.getDouble("pitch-rate", 1.8)),
                    Math.max(50.0, s.getDouble("max-hp", 240.0)),
                    Math.max(10.0, s.getDouble("max-fuel", 100.0)),
                    Math.max(0.0, s.getDouble("fuel-burn-per-tick", 0.010))
            ));
        }
        return map;
    }
}
