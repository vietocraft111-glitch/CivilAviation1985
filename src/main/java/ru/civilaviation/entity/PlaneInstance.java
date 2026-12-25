package ru.civilaviation.entity;

import io.papermc.paper.entity.TeleportFlag;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import ru.civilaviation.model.PlaneModel;
import ru.civilaviation.model.PlanePart;
import ru.civilaviation.model.PlaneSpec;
import ru.civilaviation.util.FlightMath;
import ru.civilaviation.util.PlaneItems;

import java.util.*;

/** Живой экземпляр самолёта в мире: 3D-части, кресло КВС, кресла пассажиров, убираемые шасси и винты. */
public final class PlaneInstance {
    public static final class DisplayRef {
        public final BlockDisplay entity;
        public final PlanePart part;
        public DisplayRef(BlockDisplay entity, PlanePart part) {
            this.entity = entity;
            this.part = part;
        }
    }

    public static final class SavedPlane {
        public String id;
        public String typeId;
        public String ownerUuid;
        public String ownerName;
        public String worldName;
        public double x, y, z;
        public float yaw;
        public double hp, fuel;
        public boolean gearDown;
    }

    public final UUID id;
    public PlaneSpec spec;
    public PlaneModel model;
    public UUID ownerUuid;
    public String ownerName;

    public String worldName;
    public World world;
    public double x, y, z;
    public double speed;
    public double throttle; // 0.0 .. 1.0
    public float yaw, pitch, roll;
    public float propAngle;
    public boolean airborne;
    public boolean gearDown = true;

    public double hp;
    public double fuel;
    public float baseViewRange = 3.0f;

    public UUID pilotUuid;
    public final List<UUID> passengerUuids = new ArrayList<>();

    public final List<DisplayRef> displayParts = new ArrayList<>();
    public ArmorStand pilotSeat;
    public final List<ArmorStand> passengerSeats = new ArrayList<>();
    public Interaction hitbox;
    public boolean spawned;

    public PlaneInstance(UUID id, PlaneSpec spec, PlaneModel model, World world,
                         double x, double y, double z, float yaw,
                         UUID ownerUuid, String ownerName) {
        this.id = id;
        this.spec = spec;
        this.model = model;
        this.world = world;
        this.worldName = world.getName();
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName;
        this.hp = spec.maxHp();
        this.fuel = spec.maxFuel();
        for (int i = 0; i < model.passengerSeats().size(); i++) {
            passengerUuids.add(null);
        }
    }

    public void spawnEntities(Plugin plugin, float viewRange) {
        removeEntities();
        if (world == null) return;
        this.baseViewRange = viewRange;
        Location base = new Location(world, x, y, z, 0f, 0f);
        String tag = id.toString();

        for (PlanePart part : model.parts()) {
            BlockDisplay bd = world.spawn(base, BlockDisplay.class);
            bd.setBlock(part.material().createBlockData());
            bd.setBillboard(Display.Billboard.FIXED);
            bd.setInterpolationDelay(0);
            bd.setInterpolationDuration(2);
            bd.setTeleportDuration(2);
            bd.setShadowRadius(0f);
            bd.setShadowStrength(0f);
            bd.setViewRange(viewRange);
            bd.setGravity(false);
            bd.setInvulnerable(true);
            bd.setPersistent(false);
            bd.getPersistentDataContainer().set(PlaneItems.key(plugin, "plane_entity"), PersistentDataType.STRING, tag);
            displayParts.add(new DisplayRef(bd, part));
        }

        hitbox = world.spawn(base, Interaction.class);
        hitbox.setInteractionWidth(model.hitboxWidth());
        hitbox.setInteractionHeight(model.hitboxHeight());
        hitbox.setResponsive(true);
        hitbox.setGravity(false);
        hitbox.setPersistent(false);
        hitbox.getPersistentDataContainer().set(PlaneItems.key(plugin, "plane_entity"), PersistentDataType.STRING, tag);

        pilotSeat = spawnSeat(plugin, computeWorldSeat(model.pilotSeat()), tag);
        for (Vector3f ps : model.passengerSeats()) {
            passengerSeats.add(spawnSeat(plugin, computeWorldSeat(ps), tag));
        }

        spawned = true;
        updateTransforms(false);
    }

    private ArmorStand spawnSeat(Plugin plugin, Location loc, String tag) {
        ArmorStand as = world.spawn(loc, ArmorStand.class);
        as.setVisible(false);
        as.setGravity(false);
        as.setInvulnerable(true);
        as.setSilent(true);
        as.setSmall(true);
        as.setMarker(true);
        as.setBasePlate(false);
        as.setPersistent(false);
        as.getPersistentDataContainer().set(PlaneItems.key(plugin, "plane_entity"), PersistentDataType.STRING, tag);
        return as;
    }

    public void removeEntities() {
        for (DisplayRef ref : displayParts) {
            if (ref.entity != null && ref.entity.isValid()) ref.entity.remove();
        }
        displayParts.clear();
        clearSeat(pilotSeat);
        pilotSeat = null;
        for (ArmorStand as : passengerSeats) clearSeat(as);
        passengerSeats.clear();
        if (hitbox != null && hitbox.isValid()) hitbox.remove();
        hitbox = null;
        spawned = false;
    }

    private void clearSeat(ArmorStand as) {
        if (as != null && as.isValid()) {
            for (Entity e : List.copyOf(as.getPassengers())) as.removePassenger(e);
            as.remove();
        }
    }

    public Quaternionf bodyRotation() {
        return FlightMath.rotY(yaw)
                .mul(FlightMath.rotX(pitch))
                .mul(FlightMath.rotZ(roll));
    }

    public Vector3f forwardDirection() {
        return FlightMath.forwardDir(bodyRotation()).normalize();
    }

    public Location computeWorldSeat(Vector3f localOff) {
        Vector3f rot = bodyRotation().transform(new Vector3f(localOff));
        return new Location(world, x + rot.x, y + rot.y - 0.55, z + rot.z, yaw, 0f);
    }

    public void updateTransforms(boolean moveBase) {
        if (!spawned || world == null) return;
        Location base = new Location(world, x, y, z, 0f, 0f);
        Quaternionf bodyRot = bodyRotation();
        Vector3f zero = new Vector3f(0f, 0f, 0f);

        Vector3f propAnchorL = model.propPivotL() == null ? null : bodyRot.transform(model.propPivotL());
        Vector3f propAnchorR = model.propPivotR() == null ? null : bodyRot.transform(model.propPivotR());
        Quaternionf propRotL = propAnchorL == null ? null : new Quaternionf(bodyRot).mul(FlightMath.rotZ(propAngle));
        Quaternionf propRotR = propAnchorR == null ? null : new Quaternionf(bodyRot).mul(FlightMath.rotZ(-propAngle));

        for (DisplayRef ref : displayParts) {
            BlockDisplay bd = ref.entity;
            if (bd == null || !bd.isValid()) continue;
            if (moveBase) bd.teleport(base);
            bd.setInterpolationDelay(0);

            if (ref.part.isGear()) {
                if (gearDown) {
                    bd.setViewRange(baseViewRange);
                    bd.setTransformation(FlightMath.partTransform(zero, bodyRot, ref.part));
                } else {
                    bd.setViewRange(0f);
                    bd.setTransformation(FlightMath.hiddenTransform());
                }
            } else if (ref.part.isPropL() && propAnchorL != null) {
                bd.setTransformation(FlightMath.partTransform(propAnchorL, propRotL, ref.part));
            } else if (ref.part.isPropR() && propAnchorR != null) {
                bd.setTransformation(FlightMath.partTransform(propAnchorR, propRotR, ref.part));
            } else {
                bd.setTransformation(FlightMath.partTransform(zero, bodyRot, ref.part));
            }
        }

        if (moveBase && hitbox != null && hitbox.isValid()) hitbox.teleport(base);
        if (moveBase && pilotSeat != null && pilotSeat.isValid()) {
            pilotSeat.teleport(computeWorldSeat(model.pilotSeat()), TeleportFlag.EntityState.RETAIN_PASSENGERS);
        }
        if (moveBase) {
            for (int i = 0; i < passengerSeats.size() && i < model.passengerSeats().size(); i++) {
                ArmorStand ps = passengerSeats.get(i);
                if (ps != null && ps.isValid()) {
                    ps.teleport(computeWorldSeat(model.passengerSeats().get(i)), TeleportFlag.EntityState.RETAIN_PASSENGERS);
                }
            }
        }
    }

    public int occupiedPassengerCount() {
        int c = 0;
        for (UUID u : passengerUuids) if (u != null) c++;
        return c;
    }

    public SavedPlane toSaved() {
        SavedPlane sp = new SavedPlane();
        sp.id = id.toString();
        sp.typeId = spec.id();
        sp.ownerUuid = ownerUuid == null ? null : ownerUuid.toString();
        sp.ownerName = ownerName;
        sp.worldName = worldName;
        sp.x = x; sp.y = y; sp.z = z;
        sp.yaw = yaw;
        sp.hp = hp; sp.fuel = fuel;
        sp.gearDown = gearDown;
        return sp;
    }
}
