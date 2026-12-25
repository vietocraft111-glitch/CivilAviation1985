package ru.civilaviation.model;

import org.bukkit.Material;

/** Одна деталь 3D-модели самолёта (BODY / GEAR / PROP_L / PROP_R). */
public record PlanePart(
        String group,
        Material material,
        float ox, float oy, float oz,
        float sx, float sy, float sz,
        float rx, float ry, float rz,
        String name
) {
    public boolean isGear() { return "GEAR".equalsIgnoreCase(group); }
    public boolean isPropL() { return "PROP_L".equalsIgnoreCase(group); }
    public boolean isPropR() { return "PROP_R".equalsIgnoreCase(group); }
}
