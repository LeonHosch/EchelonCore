package ekuzo.echeloncore.veil;

import ekuzo.crazyworldprogression.api.effects.VisualEffects;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * echelon-core:black_hole for CWP's visual effects (NPCs appearing and vanishing, play_effect in scripts): a dark core
 * opens at chest height, a ring of void particles spirals into it for {@link #DURATION} ticks, then it collapses with a
 * flash. An NPC appears or vanishes as it collapses. Only particles and sounds; nothing is pulled or hurt.
 * Settings: radius (ring size, default 2.5), count (ring particles per tick, default 14), sound (the opening sound).
 */
public final class BlackHoleEffect implements VisualEffects.Effect {
    public static final String ID = "echelon-core:black_hole";
    static final int DURATION = 30;
    private static final List<Hole> HOLES = new ArrayList<>();

    private record Hole(ServerLevel level, Vec3 center, double radius, int count, int[] age) { }

    public static void register() {
        VisualEffects.register(ID, new BlackHoleEffect());
        ServerTickEvents.END_SERVER_TICK.register(server -> HOLES.removeIf(BlackHoleEffect::tick));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> HOLES.clear());
    }

    @Override
    public void play(ServerLevel level, Vec3 at, VisualEffects.Params params) {
        Vec3 center = at.add(0, 1.1, 0);
        HOLES.add(new Hole(level, center, params.radius(2.5), params.count(14), new int[1]));
        VisualEffects.sound(level, at, params.sound(net.minecraft.core.Holder.direct(SoundEvents.WARDEN_SONIC_CHARGE)), 1.2F, 0.5F);
        VisualEffects.sound(level, at, net.minecraft.core.Holder.direct(SoundEvents.BEACON_DEACTIVATE), 1.0F, 0.6F);
    }

    @Override
    public int delay() { return DURATION; }

    /** One tick of a hole; true once it is gone. */
    private static boolean tick(Hole hole) {
        int age = ++hole.age()[0];
        ServerLevel level = hole.level();
        Vec3 c = hole.center();
        if (age > DURATION) {
            level.sendParticles(ColorParticleOption.create(ParticleTypes.FLASH, 0xFF2A0F3D), c.x, c.y, c.z, 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x, c.y, c.z, 80, 0.2, 0.2, 0.2, 0.6);
            level.sendParticles(ParticleTypes.SQUID_INK, c.x, c.y, c.z, 25, 0.1, 0.1, 0.1, 0.25);
            level.playSound(null, c.x, c.y, c.z, SoundEvents.ENDER_EYE_DEATH, SoundSource.NEUTRAL, 1.5F, 0.5F);
            level.playSound(null, c.x, c.y, c.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE, SoundSource.NEUTRAL, 1.0F, 0.7F);
            return true;
        }
        double grow = Math.min(1, age / 8.0);
        // The core: dark ink and smoke that thicken as it grows.
        level.sendParticles(ParticleTypes.SQUID_INK, c.x, c.y, c.z, 2 + (int) (4 * grow), 0.12 * grow, 0.12 * grow, 0.12 * grow, 0.0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 1, 0.15, 0.15, 0.15, 0.0);
        // The ring: particles on a turning, slightly tilted circle, each flying towards the core.
        double radius = hole.radius() * (0.6 + 0.4 * grow);
        for (int i = 0; i < hole.count(); i++) {
            double angle = (i / (double) hole.count()) * Math.PI * 2 + age * 0.35;
            double x = Math.cos(angle) * radius, z = Math.sin(angle) * radius, y = Math.sin(angle * 2 + age * 0.2) * 0.35 * radius;
            double sx = c.x + x, sy = c.y + y, sz = c.z + z;
            // count 0: the offset is the direction it flies, the last value its speed.
            level.sendParticles(i % 3 == 0 ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.PORTAL, sx, sy, sz, 0,
                    -x - z * 0.4, -y, -z + x * 0.4, 0.12);
            if (i % 4 == 0) level.sendParticles(ParticleTypes.SMOKE, sx, sy, sz, 0, -x, -y, -z, 0.08);
        }
        return false;
    }
}
