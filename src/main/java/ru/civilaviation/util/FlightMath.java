package ru.civilaviation.util;

import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import ru.civilaviation.model.PlanePart;

/** Математика 3D-поворотов JOML (yaw/pitch/roll) и определения высоты ВПП. */
public final class FlightMath {
    private FlightMath() {}

    public static Quaternionf rotY(float mcYawDeg) {
        return new Quaternionf().rotateY((float) -Math.toRadians(mcYawDeg));
    }

    public static Quaternionf rotX(float pitchDeg) {
        return new Quaternionf().rotateX((float) Math.toRadians(pitchDeg));
    }

    public static Quaternionf rotZ(float rollDeg) {
        return new Quaternionf().rotateZ((float) Math.toRadians(rollDeg));
    }

    public static Quaternionf localEuler(float rxDeg, float ryDeg, float rzDeg) {
        if (rxDeg == 0f && ryDeg == 0f && rzDeg == 0f) return new Quaternionf();
        return new Quaternionf()
                .rotateY((float) Math.toRadians(ryDeg))
                .rotateX((float) Math.toRadians(rxDeg))
                .rotateZ((float) Math.toRadians(rzDeg));
    }

    public static Transformation partTransform(Vector3f anchorOffset, Quaternionf groupRot, PlanePart part) {
        Vector3f localOff = new Vector3f(part.ox(), part.oy(), part.oz());
        Quaternionf localRot = localEuler(part.rx(), part.ry(), part.rz());
        Quaternionf fullRot = new Quaternionf(groupRot).mul(localRot);

        Vector3f half = new Vector3f(part.sx() * 0.5f, part.sy() * 0.5f, part.sz() * 0.5f);
        fullRot.transform(half);

        Vector3f translation = new Vector3f(localOff);
        groupRot.transform(translation);
        translation.add(anchorOffset).sub(half);

        return new Transformation(translation, fullRot, new Vector3f(part.sx(), part.sy(), part.sz()), new Quaternionf());
    }

    public static Transformation hiddenTransform() {
        return new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0f, 0f, 0f), new Quaternionf());
    }

    public static Vector3f forwardDir(Quaternionf rot) {
        return rot.transform(new Vector3f(0f, 0f, 1f));
    }

    public static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    public static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Ищет поверхность земли/ВПП под самолётом. */
    public static double findGroundY(World world, double x, double currentY, double z, double maxStepUp) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int startY = (int) Math.floor(currentY + maxStepUp + 0.1);
        int minY = Math.max(world.getMinHeight(), (int) Math.floor(currentY - 4.0));
        for (int y = startY; y >= minY; y--) {
            Block b = world.getBlockAt(bx, y, bz);
            if (b.isPassable() || b.isLiquid()) continue;
            BoundingBox box = b.getBoundingBox();
            double top = box.getHeight() > 0.0 ? box.getMaxY() : (y + 1.0);
            if (top > currentY + maxStepUp + 0.1) return Double.NaN;
            return top;
        }
        return Double.NaN;
    }
}
