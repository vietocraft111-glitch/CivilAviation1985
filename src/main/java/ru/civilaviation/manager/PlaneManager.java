package ru.civilaviation.manager;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.joml.Vector3f;
import ru.civilaviation.CivilAviationPlugin;
import ru.civilaviation.entity.PlaneInstance;
import ru.civilaviation.model.PlaneModel;
import ru.civilaviation.model.PlaneSpec;
import ru.civilaviation.util.FlightMath;
import ru.civilaviation.util.PlaneItems;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Главный менеджер полётов: разгон по ВПП, подъёмная сила, крен, тангаж, шасси, звуки и пассажиры. */
public final class PlaneManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final CivilAviationPlugin plugin;

    private final Map<UUID, PlaneInstance> planes = new LinkedHashMap<>();
    private final Map<UUID, UUID> entityToPlane = new HashMap<>();
    private final Map<UUID, UUID> playerToPlane = new HashMap<>();
    private int tickCounter;

    public PlaneManager(CivilAviationPlugin plugin) {
        this.plugin = plugin;
    }

    public Collection<PlaneInstance> allPlanes() { return Collections.unmodifiableCollection(planes.values()); }

    public PlaneInstance findByEntity(Entity entity) {
        if (entity == null) return null;
        UUID pid = entityToPlane.get(entity.getUniqueId());
        if (pid != null) return planes.get(pid);
        String raw = entity.getPersistentDataContainer().get(PlaneItems.key(plugin, "plane_entity"), PersistentDataType.STRING);
        if (raw == null) return null;
        try { return planes.get(UUID.fromString(raw)); } catch (IllegalArgumentException ignored) { return null; }
    }

    public PlaneInstance findByPlayer(Player player) {
        if (player == null) return null;
        UUID pid = playerToPlane.get(player.getUniqueId());
        return pid == null ? null : planes.get(pid);
    }

    public PlaneInstance findNearest(Location loc, double maxDist) {
        PlaneInstance best = null;
        double bestSq = maxDist * maxDist;
        for (PlaneInstance p : planes.values()) {
            if (p.world == null || !p.world.equals(loc.getWorld())) continue;
            double dx = p.x - loc.getX(), dy = p.y - loc.getY(), dz = p.z - loc.getZ();
            double dSq = dx * dx + dy * dy + dz * dz;
            if (dSq < bestSq) { bestSq = dSq; best = p; }
        }
        return best;
    }

    public PlaneInstance spawnPlane(String typeId, Location loc, float yaw, UUID ownerUuid, String ownerName) {
        int maxTotal = plugin.getConfig().getInt("settings.max-planes-total", 20);
        if (planes.size() >= maxTotal) return null;
        PlaneSpec spec = plugin.spec(typeId);
        PlaneModel model = plugin.model(typeId);
        if (spec == null || model == null || loc.getWorld() == null) return null;

        PlaneInstance plane = new PlaneInstance(UUID.randomUUID(), spec, model, loc.getWorld(),
                loc.getX(), loc.getY(), loc.getZ(), yaw, ownerUuid, ownerName);
        registerAndSpawn(plane);
        return plane;
    }

    private void registerAndSpawn(PlaneInstance p) {
        planes.put(p.id, p);
        if (p.world != null && p.world.isChunkLoaded((int) Math.floor(p.x) >> 4, (int) Math.floor(p.z) >> 4)) {
            p.spawnEntities(plugin, (float) plugin.getConfig().getDouble("settings.view-range", 3.0));
            indexEntities(p);
        }
    }

    private void indexEntities(PlaneInstance p) {
        for (PlaneInstance.DisplayRef ref : p.displayParts) {
            if (ref.entity != null) entityToPlane.put(ref.entity.getUniqueId(), p.id);
        }
        if (p.pilotSeat != null) entityToPlane.put(p.pilotSeat.getUniqueId(), p.id);
        for (ArmorStand as : p.passengerSeats) {
            if (as != null) entityToPlane.put(as.getUniqueId(), p.id);
        }
        if (p.hitbox != null) entityToPlane.put(p.hitbox.getUniqueId(), p.id);
    }

    private void unindexEntities(PlaneInstance p) {
        for (PlaneInstance.DisplayRef ref : p.displayParts) {
            if (ref.entity != null) entityToPlane.remove(ref.entity.getUniqueId());
        }
        if (p.pilotSeat != null) entityToPlane.remove(p.pilotSeat.getUniqueId());
        for (ArmorStand as : p.passengerSeats) {
            if (as != null) entityToPlane.remove(as.getUniqueId());
        }
        if (p.hitbox != null) entityToPlane.remove(p.hitbox.getUniqueId());
    }

    /** Посадка в самолёт: первый игрок становится КВС (пилотом), остальные садятся в салон. */
    public boolean board(Player player, PlaneInstance p) {
        if (findByPlayer(player) != null) return false;
        if (!p.spawned || p.pilotSeat == null || !p.pilotSeat.isValid()) {
            p.spawnEntities(plugin, (float) plugin.getConfig().getDouble("settings.view-range", 3.0));
            indexEntities(p);
        }

        // Проверяем свободное кресло пилота
        if (p.pilotUuid == null || Bukkit.getPlayer(p.pilotUuid) == null) {
            p.pilotUuid = player.getUniqueId();
            playerToPlane.put(player.getUniqueId(), p.id);
            p.pilotSeat.addPassenger(player);
            player.sendMessage("§b[" + p.spec.displayName() + "] §fВы за штурвалом (КВС)!");
            player.sendMessage("§7Управление: §eW/S§7 тяга, §eA/D§7 курс/крен, §eSPACE/CTRL§7 набор/снижение, §eF§7 шасси, §eSHIFT§7 выход.");
            p.world.playSound(new Location(p.world, p.x, p.y + 1.5, p.z), Sound.BLOCK_IRON_DOOR_CLOSE, 0.9f, 0.8f);
            return true;
        }

        // Ищем свободное пассажирское кресло в салоне
        for (int i = 0; i < p.passengerSeats.size(); i++) {
            UUID cur = p.passengerUuids.get(i);
            if (cur == null || Bukkit.getPlayer(cur) == null) {
                ArmorStand seat = p.passengerSeats.get(i);
                if (seat == null || !seat.isValid()) continue;
                p.passengerUuids.set(i, player.getUniqueId());
                playerToPlane.put(player.getUniqueId(), p.id);
                seat.addPassenger(player);
                player.sendMessage("§b[" + p.spec.displayName() + "] §fВы заняли пассажирское место №" + (i + 1) + ". Приятного полёта!");
                p.world.playSound(new Location(p.world, p.x, p.y + 1.5, p.z), Sound.BLOCK_IRON_DOOR_CLOSE, 0.7f, 1.0f);
                return true;
            }
        }

        player.sendMessage("§cВсе места на борту " + p.spec.displayName() + " заняты!");
        return false;
    }

    public void disembark(Player player) {
        PlaneInstance p = findByPlayer(player);
        if (p == null) return;
        playerToPlane.remove(player.getUniqueId());

        if (player.getUniqueId().equals(p.pilotUuid)) {
            p.pilotUuid = null;
            if (p.pilotSeat != null && p.pilotSeat.isValid()) p.pilotSeat.removePassenger(player);
        } else {
            for (int i = 0; i < p.passengerUuids.size(); i++) {
                if (player.getUniqueId().equals(p.passengerUuids.get(i))) {
                    p.passengerUuids.set(i, null);
                    ArmorStand s = p.passengerSeats.get(i);
                    if (s != null && s.isValid()) s.removePassenger(player);
                }
            }
        }

        if (player.isOnline() && !player.isDead() && p.world != null) {
            if (p.airborne && plugin.getConfig().getBoolean("settings.parachute-on-midair-exit", true)) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 300, 0, false, true));
                player.sendMessage("§eВы покинули борт в воздухе — раскрыт парашют (плавное падение)!");
            } else {
                Vector3f side = FlightMath.rotY(p.yaw).transform(new Vector3f(p.model.hitboxWidth() * 0.55f + 0.8f, 0.3f, 0f));
                Location exit = new Location(p.world, p.x + side.x, p.y + side.y, p.z + side.z,
                        player.getLocation().getYaw(), player.getLocation().getPitch());
                if (exit.getBlock().isPassable()) player.teleport(exit);
            }
        }
    }

    public void toggleGear(PlaneInstance p, Player pilot) {
        if (!p.airborne && p.gearDown) {
            pilot.sendActionBar(Component.text("Нельзя убрать шасси на земле!", NamedTextColor.RED));
            return;
        }
        p.gearDown = !p.gearDown;
        p.updateTransforms(false);
        p.world.playSound(new Location(p.world, p.x, p.y + 1.0, p.z),
                p.gearDown ? Sound.BLOCK_PISTON_EXTEND : Sound.BLOCK_PISTON_CONTRACT, 1.0f, 0.7f);
        pilot.sendActionBar(Component.text("Шасси: " + (p.gearDown ? "ВЫПУЩЕНЫ" : "УБРАНЫ"),
                p.gearDown ? NamedTextColor.GREEN : NamedTextColor.AQUA));
    }

    public void removePlane(PlaneInstance p) {
        if (p.pilotUuid != null) {
            Player pl = Bukkit.getPlayer(p.pilotUuid);
            if (pl != null) disembark(pl); else playerToPlane.remove(p.pilotUuid);
        }
        for (UUID u : List.copyOf(p.passengerUuids)) {
            if (u == null) continue;
            Player pl = Bukkit.getPlayer(u);
            if (pl != null) disembark(pl); else playerToPlane.remove(u);
        }
        unindexEntities(p);
        p.removeEntities();
        planes.remove(p.id);
    }

    public int clearAll() {
        int n = planes.size();
        for (PlaneInstance p : List.copyOf(planes.values())) removePlane(p);
        return n;
    }

    public void handleChunkLoad(World world, int chunkX, int chunkZ) {
        float vr = (float) plugin.getConfig().getDouble("settings.view-range", 3.0);
        for (PlaneInstance p : planes.values()) {
            if (p.world == null) p.world = Bukkit.getWorld(p.worldName);
            if (p.world != null && p.world.equals(world)
                    && ((int) Math.floor(p.x) >> 4) == chunkX
                    && ((int) Math.floor(p.z) >> 4) == chunkZ && !p.spawned) {
                p.spawnEntities(plugin, vr);
                indexEntities(p);
            }
        }
    }

    public void handleChunkUnload(World world, int chunkX, int chunkZ) {
        for (PlaneInstance p : planes.values()) {
            if (p.world != null && p.world.equals(world)
                    && ((int) Math.floor(p.x) >> 4) == chunkX
                    && ((int) Math.floor(p.z) >> 4) == chunkZ) {
                if (p.pilotUuid != null) {
                    Player pl = Bukkit.getPlayer(p.pilotUuid);
                    if (pl != null) disembark(pl);
                }
                for (UUID u : List.copyOf(p.passengerUuids)) {
                    if (u != null) {
                        Player pl = Bukkit.getPlayer(u);
                        if (pl != null) disembark(pl);
                    }
                }
                unindexEntities(p);
                p.removeEntities();
            }
        }
    }

    /** Главный цикл аэродинамики, полёта, вращения винтов, звуков и инверсионного следа. */
    public void tick() {
        tickCounter++;
        boolean useFuel = plugin.getConfig().getBoolean("settings.use-fuel", true);
        boolean playSounds = plugin.getConfig().getBoolean("settings.engine-sounds", true);
        int contrailAlt = plugin.getConfig().getInt("settings.contrail-altitude", 115);
        int maxAlt = plugin.getConfig().getInt("settings.max-altitude", 290);

        for (PlaneInstance p : List.copyOf(planes.values())) {
            if (p.world == null) { p.world = Bukkit.getWorld(p.worldName); if (p.world == null) continue; }
            if (!p.spawned || !p.world.isChunkLoaded((int) Math.floor(p.x) >> 4, (int) Math.floor(p.z) >> 4)) continue;

            Player pilot = null;
            if (p.pilotUuid != null) {
                pilot = Bukkit.getPlayer(p.pilotUuid);
                boolean seated = pilot != null && pilot.isOnline() && !pilot.isDead()
                        && p.pilotSeat != null && p.pilotSeat.isValid() && p.pilotSeat.getPassengers().contains(pilot);
                if (!seated) {
                    playerToPlane.remove(p.pilotUuid);
                    p.pilotUuid = null;
                    pilot = null;
                }
            }

            // Очистка отключившихся пассажиров
            for (int i = 0; i < p.passengerUuids.size(); i++) {
                UUID u = p.passengerUuids.get(i);
                if (u == null) continue;
                Player pas = Bukkit.getPlayer(u);
                ArmorStand s = p.passengerSeats.get(i);
                if (pas == null || !pas.isOnline() || pas.isDead() || s == null || !s.getPassengers().contains(pas)) {
                    playerToPlane.remove(u);
                    p.passengerUuids.set(i, null);
                }
            }

            boolean hasFuel = !useFuel || p.fuel > 0.01;
            boolean changed = false;

            if (pilot != null) {
                Input in = pilot.getCurrentInput();

                // РУД: W — добавить газ, S — сбавить газ / тормоз на ВПП
                if (hasFuel && in.isForward()) {
                    p.throttle = Math.min(1.0, p.throttle + 0.025);
                } else if (in.isBackward()) {
                    p.throttle = Math.max(0.0, p.throttle - 0.035);
                    if (!p.airborne && p.throttle <= 0.05) {
                        p.speed = Math.max(0.0, p.speed - 0.022); // колёсный тормоз на ВПП
                    }
                }

                // Поворот и крен (A / D)
                float targetRoll = 0f;
                if (in.isLeft()) {
                    float turnMult = p.airborne ? 1.0f : (float) Math.min(1.0, p.speed * 3.0);
                    p.yaw -= (float) p.spec.turnRate() * turnMult;
                    if (p.airborne) targetRoll = -24f;
                    changed = true;
                } else if (in.isRight()) {
                    float turnMult = p.airborne ? 1.0f : (float) Math.min(1.0, p.speed * 3.0);
                    p.yaw += (float) p.spec.turnRate() * turnMult;
                    if (p.airborne) targetRoll = 24f;
                    changed = true;
                }
                if (Math.abs(targetRoll - p.roll) > 0.2f) {
                    p.roll += (targetRoll - p.roll) * 0.16f;
                    changed = true;
                }

                // Тангаж (SPACE = нос вверх / набор высоты, CTRL = нос вниз / снижение)
                float targetPitch = 0f;
                if (p.speed >= p.spec.takeoffSpeed() * 0.85) {
                    if (in.isJump()) {
                        targetPitch = -22f; // нос вверх! (отрицательный pitch = вверх)
                    } else if (in.isSprint()) {
                        targetPitch = p.airborne ? 18f : 0f; // нос вниз (снижение)
                    } else if (p.airborne) {
                        // Небольшое автовыравнивание горизонта в полёте
                        targetPitch = 0f;
                    }
                }
                if (Math.abs(targetPitch - p.pitch) > 0.2f) {
                    p.pitch += (targetPitch - p.pitch) * 0.14f;
                    changed = true;
                }
            } else {
                // Без пилота тяга плавно падает
                p.throttle = Math.max(0.0, p.throttle - 0.02);
                p.roll *= 0.88f;
                p.pitch *= 0.90f;
            }

            // Ускорение / аэродинамическое сопротивление
            double maxSpd = p.spec.cruiseSpeed() * (p.gearDown ? 0.82 : 1.0);
            double targetSpd = hasFuel ? (maxSpd * p.throttle) : 0.0;
            if (p.speed < targetSpd) {
                p.speed = Math.min(targetSpd, p.speed + p.spec.accel());
            } else {
                double drag = p.airborne ? 0.006 : 0.010;
                p.speed = Math.max(targetSpd, p.speed - drag);
            }

            if (useFuel && hasFuel && p.throttle > 0.02) {
                p.fuel = Math.max(0.0, p.fuel - p.spec.fuelBurnPerTick() * (0.2 + 0.8 * p.throttle));
            }

            // Вращение пропеллеров (Ан-24РВ)
            if (p.spec.isProp() && (p.throttle > 0.02 || p.speed > 0.02)) {
                p.propAngle = (p.propAngle + (float) (18.0 + p.throttle * 42.0)) % 360f;
                changed = true;
            }

            // Перемещение в 3D-пространстве
            double groundY = FlightMath.findGroundY(p.world, p.x, p.y, p.z, 1.1);
            boolean onGround = !Double.isNaN(groundY) && p.y <= groundY + 0.25;

            if (p.speed > 0.004 || !onGround) {
                Vector3f fwd = p.forwardDirection();
                double nx = p.x + fwd.x * p.speed;
                double nz = p.z + fwd.z * p.speed;
                double ny = p.y + fwd.y * p.speed;

                // Гравитация при недостаточной скорости (сваливание / плавное планирование)
                if (!onGround && p.speed < p.spec.takeoffSpeed() * 0.78) {
                    ny -= 0.14;
                }
                if (ny > maxAlt) ny = maxAlt;

                double nextGround = FlightMath.findGroundY(p.world, nx, ny, nz, 1.2);
                if (!Double.isNaN(nextGround) && ny <= nextGround + 0.08) {
                    // Касание ВПП / земли
                    if (p.airborne) {
                        p.airborne = false;
                        p.pitch = 0f;
                        p.roll = 0f;
                        Location touch = new Location(p.world, nx, nextGround + 0.2, nz);
                        p.world.spawnParticle(Particle.POOF, touch, 14, 1.2, 0.15, 1.2, 0.04);
                        p.world.playSound(touch, Sound.ENTITY_IRON_GOLEM_STEP, 1.2f, 0.55f);
                        if (!p.gearDown && plugin.getConfig().getBoolean("settings.crash-damage", true)) {
                            p.hp = Math.max(10, p.hp - 45);
                            if (pilot != null) pilot.sendMessage("§cЖёсткая посадка на брюхо без шасси! (-45 HP)");
                        }
                    }
                    p.x = nx; p.y = nextGround; p.z = nz;
                } else {
                    // Проверяем, нет ли впереди сплошной стены (только на земле/малой высоте)
                    if (!p.world.getBlockAt((int) Math.floor(nx), (int) Math.floor(ny + 1.5), (int) Math.floor(nz)).isPassable()) {
                        p.speed *= 0.2;
                        p.throttle = 0;
                        p.world.playSound(new Location(p.world, p.x, p.y + 1.5, p.z), Sound.BLOCK_ANVIL_PLACE, 0.9f, 0.6f);
                    } else {
                        p.x = nx; p.y = ny; p.z = nz;
                        p.airborne = Double.isNaN(nextGround) || (ny > nextGround + 0.45);
                    }
                }
                changed = true;
            }

            if (changed) p.updateTransforms(true);

            // Дым турбин и инверсионный след на высоте
            if (tickCounter % 3 == 0 && (p.throttle > 0.15 || p.speed > 0.25)) {
                Quaternionf rot = p.bodyRotation();
                boolean contrail = p.airborne && p.y >= contrailAlt;
                for (Vector3f ex : p.model.exhausts()) {
                    Vector3f w = rot.transform(new Vector3f(ex));
                    Location exLoc = new Location(p.world, p.x + w.x, p.y + w.y, p.z + w.z);
                    if (contrail) {
                        p.world.spawnParticle(Particle.CLOUD, exLoc, 2, 0.15, 0.15, 0.15, 0.01);
                    } else if (!p.spec.isProp()) {
                        p.world.spawnParticle(Particle.SMOKE, exLoc, 1, 0.1, 0.1, 0.1, 0.01);
                    }
                }
            }

            // Звуки турбин / винтов
            if (playSounds && hasFuel && (p.throttle > 0.08 || p.speed > 0.10)) {
                Location loc = new Location(p.world, p.x, p.y + 1.5, p.z);
                float thr = (float) p.throttle;
                if (p.spec.isProp()) {
                    if (tickCounter % 5 == 0) {
                        p.world.playSound(loc, Sound.BLOCK_NOTE_BLOCK_BASS, 0.35f + thr * 0.25f, 0.60f + thr * 0.55f);
                    }
                } else {
                    if (tickCounter % 5 == 0) {
                        p.world.playSound(loc, Sound.BLOCK_BLASTFURNACE_FIRE_CRACKLE, 0.32f + thr * 0.30f, 1.05f + thr * 0.75f);
                        p.world.playSound(loc, Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.18f + thr * 0.18f, 0.90f + thr * 0.60f);
                    }
                }
            }

            if (pilot != null && tickCounter % 3 == 0) {
                sendHud(pilot, p);
            }
        }
    }

    private void sendHud(Player pilot, PlaneInstance p) {
        int kmh = (int) Math.round(p.speed * 20.0 * 3.6 * 4.5);
        int alt = (int) Math.round(p.y);
        int thr = (int) Math.round(p.throttle * 100.0);
        boolean stall = p.airborne && p.speed < p.spec.takeoffSpeed() * 0.78;
        String gearStr = p.gearDown ? "Шасси:ВЫП" : "Шасси:УБР";
        String warn = stall ? " | СВАЛИВАНИЕ!" : (p.fuel <= 0.01 ? " | НЕТ ТОПЛ.!" : "");

        Component hud = Component.text(p.spec.displayName() + " ", NamedTextColor.AQUA)
                .append(Component.text("РУД:" + thr + "% ", NamedTextColor.YELLOW))
                .append(Component.text(kmh + " км/ч ", stall ? NamedTextColor.RED : NamedTextColor.GREEN))
                .append(Component.text("H:" + alt + "м ", NamedTextColor.WHITE))
                .append(Component.text("| " + gearStr + " | Пасс:" + p.occupiedPassengerCount() + "/" + p.model.passengerSeats().size()
                        + " | Топл:" + (int) Math.round(p.fuel) + "%" + warn,
                        warn.isEmpty() ? NamedTextColor.GRAY : NamedTextColor.RED));
        pilot.sendActionBar(hud);
    }

    public void refuel(PlaneInstance p, double amount, boolean isLava) {
        p.fuel = Math.min(p.spec.maxFuel(), p.fuel + amount);
        Location loc = new Location(p.world, p.x, p.y + 1.5, p.z);
        p.world.playSound(loc, isLava ? Sound.ITEM_BUCKET_EMPTY_LAVA : Sound.BLOCK_PISTON_EXTEND, 1.0f, 1.0f);
        p.world.spawnParticle(isLava ? Particle.FLAME : Particle.SMOKE, loc, 8, 0.4, 0.3, 0.4, 0.02);
    }

    public void refreshAll() {
        float vr = (float) plugin.getConfig().getDouble("settings.view-range", 3.0);
        for (PlaneInstance p : List.copyOf(planes.values())) {
            PlaneSpec ns = plugin.spec(p.spec.id());
            PlaneModel nm = plugin.model(p.spec.id());
            if (ns == null || nm == null) continue;
            p.spec = ns; p.model = nm;
            if (p.spawned) {
                unindexEntities(p);
                p.removeEntities();
                p.spawnEntities(plugin, vr);
                indexEntities(p);
            }
        }
    }

    private Path dataFile() { return plugin.getDataFolder().toPath().resolve("planes-data.json"); }

    public void saveAll() {
        try {
            Files.createDirectories(plugin.getDataFolder().toPath());
            List<PlaneInstance.SavedPlane> list = new ArrayList<>();
            for (PlaneInstance p : planes.values()) list.add(p.toSaved());
            try (Writer w = Files.newBufferedWriter(dataFile(), StandardCharsets.UTF_8)) { GSON.toJson(list, w); }
        } catch (IOException e) {
            plugin.getLogger().warning("Ошибка сохранения planes-data.json: " + e.getMessage());
        }
    }

    public void loadSaved() {
        Path f = dataFile();
        if (!Files.isRegularFile(f)) return;
        try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
            Type t = new TypeToken<List<PlaneInstance.SavedPlane>>() {}.getType();
            List<PlaneInstance.SavedPlane> list = GSON.fromJson(r, t);
            if (list == null) return;
            for (PlaneInstance.SavedPlane sp : list) {
                PlaneSpec spec = plugin.spec(sp.typeId);
                PlaneModel model = plugin.model(sp.typeId);
                World w = Bukkit.getWorld(sp.worldName);
                if (spec == null || model == null || w == null) continue;
                UUID owner = sp.ownerUuid == null ? null : UUID.fromString(sp.ownerUuid);
                PlaneInstance p = new PlaneInstance(UUID.fromString(sp.id), spec, model, w,
                        sp.x, sp.y, sp.z, sp.yaw, owner, sp.ownerName);
                p.hp = Math.max(10.0, Math.min(spec.maxHp(), sp.hp));
                p.fuel = Math.max(0.0, Math.min(spec.maxFuel(), sp.fuel));
                p.gearDown = sp.gearDown;
                registerAndSpawn(p);
            }
            plugin.getLogger().info("Загружено самолётов: " + planes.size());
        } catch (Exception e) {
            plugin.getLogger().warning("Ошибка чтения planes-data.json: " + e.getMessage());
        }
    }
}
