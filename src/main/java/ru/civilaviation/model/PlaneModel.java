package ru.civilaviation.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Material;
import org.joml.Vector3f;

import java.io.Reader;
import java.util.*;
import java.util.logging.Logger;

/** 3D-геометрия самолёта, кресла экипажа/пассажиров, оси винтов и точки выхлопа турбин. */
public final class PlaneModel {
    private final String id;
    private final String displayName;
    private final String faction;
    private final Vector3f pilotSeat;
    private final List<Vector3f> passengerSeats;
    private final List<Vector3f> exhausts;
    private final Vector3f propPivotL;
    private final Vector3f propPivotR;
    private final float hitboxWidth;
    private final float hitboxHeight;
    private final List<PlanePart> parts;

    public PlaneModel(String id, String displayName, String faction,
                      Vector3f pilotSeat, List<Vector3f> passengerSeats, List<Vector3f> exhausts,
                      Vector3f propPivotL, Vector3f propPivotR,
                      float hitboxWidth, float hitboxHeight, List<PlanePart> parts) {
        this.id = id;
        this.displayName = displayName;
        this.faction = faction;
        this.pilotSeat = pilotSeat;
        this.passengerSeats = Collections.unmodifiableList(passengerSeats);
        this.exhausts = Collections.unmodifiableList(exhausts);
        this.propPivotL = propPivotL;
        this.propPivotR = propPivotR;
        this.hitboxWidth = hitboxWidth;
        this.hitboxHeight = hitboxHeight;
        this.parts = Collections.unmodifiableList(parts);
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public String faction() { return faction; }
    public Vector3f pilotSeat() { return new Vector3f(pilotSeat); }
    public List<Vector3f> passengerSeats() { return passengerSeats; }
    public List<Vector3f> exhausts() { return exhausts; }
    public Vector3f propPivotL() { return propPivotL == null ? null : new Vector3f(propPivotL); }
    public Vector3f propPivotR() { return propPivotR == null ? null : new Vector3f(propPivotR); }
    public float hitboxWidth() { return hitboxWidth; }
    public float hitboxHeight() { return hitboxHeight; }
    public List<PlanePart> parts() { return parts; }

    public static PlaneModel load(Reader reader, String fallbackId, Logger logger) {
        JsonObject obj = JsonParser.parseReader(reader).getAsJsonObject();
        String id = obj.has("id") ? obj.get("id").getAsString() : fallbackId;
        String displayName = obj.has("displayName") ? obj.get("displayName").getAsString() : id;
        String faction = obj.has("faction") ? obj.get("faction").getAsString() : "1985";
        Vector3f pilotSeat = vec3(obj.getAsJsonArray("pilotSeat"), 0f, 2.1f, 4.0f);
        List<Vector3f> seats = vec3List(obj.getAsJsonArray("passengerSeats"));
        List<Vector3f> exhausts = vec3List(obj.getAsJsonArray("exhausts"));
        Vector3f propL = obj.has("propPivotL") ? vec3(obj.getAsJsonArray("propPivotL"), 2f, 2f, 2f) : null;
        Vector3f propR = obj.has("propPivotR") ? vec3(obj.getAsJsonArray("propPivotR"), -2f, 2f, 2f) : null;
        float hw = obj.has("hitboxWidth") ? obj.get("hitboxWidth").getAsFloat() : 4.5f;
        float hh = obj.has("hitboxHeight") ? obj.get("hitboxHeight").getAsFloat() : 3.5f;

        List<PlanePart> parts = new ArrayList<>();
        JsonArray arr = obj.getAsJsonArray("parts");
        if (arr != null) {
            for (JsonElement el : arr) {
                JsonObject p = el.getAsJsonObject();
                String grp = p.has("group") ? p.get("group").getAsString().toUpperCase(Locale.ROOT) : "BODY";
                String matName = p.has("material") ? p.get("material").getAsString() : "WHITE_CONCRETE";
                Material mat = Material.matchMaterial(matName);
                if (mat == null || !mat.isBlock()) {
                    if (logger != null) logger.warning("Модель " + id + ": неизвестный блок " + matName);
                    mat = Material.WHITE_CONCRETE;
                }
                Vector3f off = vec3(p.getAsJsonArray("offset"), 0, 0, 0);
                Vector3f sz = vec3(p.getAsJsonArray("size"), 1, 1, 1);
                Vector3f rot = p.has("rot") ? vec3(p.getAsJsonArray("rot"), 0, 0, 0) : new Vector3f();
                String nm = p.has("name") ? p.get("name").getAsString() : "";
                parts.add(new PlanePart(grp, mat, off.x, off.y, off.z, sz.x, sz.y, sz.z, rot.x, rot.y, rot.z, nm));
            }
        }
        return new PlaneModel(id, displayName, faction, pilotSeat, seats, exhausts, propL, propR, hw, hh, parts);
    }

    private static Vector3f vec3(JsonArray a, float dx, float dy, float dz) {
        if (a == null || a.size() < 3) return new Vector3f(dx, dy, dz);
        return new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
    }

    private static List<Vector3f> vec3List(JsonArray arr) {
        List<Vector3f> out = new ArrayList<>();
        if (arr == null) return out;
        for (JsonElement el : arr) {
            if (el.isJsonArray()) out.add(vec3(el.getAsJsonArray(), 0, 0, 0));
        }
        return out;
    }
}
