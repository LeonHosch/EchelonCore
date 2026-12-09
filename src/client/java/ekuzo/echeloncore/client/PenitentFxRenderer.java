package ekuzo.echeloncore.client;

import com.mojang.blaze3d.vertex.PoseStack;
import ekuzo.echeloncore.entity.HollowedPenitent;
import ekuzo.echeloncore.entity.ability.PenitentFx;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static ekuzo.echeloncore.client.FxDraw.argb;

/**
 * Draws the Hollowed Penitent's attacks as geometry instead of particles: dark tar (normal blending) under crimson
 * and pale void light (additive).
 * <ul>
 *     <li>Grief Rend: three claw marks tearing through the air in front of him, the backhand bigger and the other way;</li>
 *     <li>Mouthless Wail and Last Sorrow: tar spreading over the danger zone until it goes off, then a shockwave;</li>
 *     <li>Void Lunge: a closing ring where he will land and a ribbon of tar behind him in the air;</li>
 *     <li>Grasp of the Lost: a crimson reach in front of him, then a tar tendril and rings holding the victim;</li>
 *     <li>Weeping Void pools, bursts of tar (maw tearing, the mourning's snap, grasp hits), a slow crimson pulse while
 *     he mourns, dim stars while he reels, and an anguish glow that grows with his stacks.</li>
 * </ul>
 */
final class PenitentFxRenderer {
    private static final List<Effect> EFFECTS = new CopyOnWriteArrayList<>();
    private static final int TAR = 0x14070F, CRIMSON = 0x8C1532, BLOOD = 0xD43A5C, VOID = 0xEBD3FF;

    private static final class Effect {
        final PenitentFx fx;
        final long start;
        /** For trails: where the caster was, and when. */
        final List<Vec3> points = new ArrayList<>();
        final List<Long> times = new ArrayList<>();
        Effect(PenitentFx fx, long start) { this.fx = fx; this.start = start; }
        long ms() { return fx.ticks() * 50L; }
    }

    private PenitentFxRenderer() { }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(PenitentFx.TYPE, (fx, context) -> {
            if (fx.kind() == PenitentFx.END) {
                EFFECTS.removeIf(effect -> effect.fx.entityId() == fx.entityId() && effect.fx.kind() == fx.other());
                return;
            }
            EFFECTS.add(new Effect(fx, System.currentTimeMillis()));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> EFFECTS.clear());
        LevelRenderEvents.COLLECT_SUBMITS.register(PenitentFxRenderer::submit);
    }

    private static long lifetime(Effect effect) {
        return switch (effect.fx.kind()) {
            case PenitentFx.REND -> 420;
            case PenitentFx.SHOCKWAVE -> effect.ms() + 300;
            case PenitentFx.REACH -> effect.ms() + 200;
            case PenitentFx.BURST -> Math.max(400, effect.ms());
            case PenitentFx.TRAIL -> effect.ms() + 500;
            default -> effect.ms();
        };
    }

    private static void submit(LevelRenderContext context) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        long now = System.currentTimeMillis();
        Vec3 camera = context.levelState().cameraRenderState.pos;
        float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        PoseStack stack = context.poseStack();
        List<HollowedPenitent> anguished = new ArrayList<>();
        for (Entity entity : minecraft.level.entitiesForRendering())
            if (entity instanceof HollowedPenitent penitent && penitent.isAlive() && penitent.anguish() > 0
                    && entity.distanceToSqr(camera) < 96 * 96) anguished.add(penitent);
        if (EFFECTS.isEmpty() && anguished.isEmpty()) return;
        for (Effect effect : EFFECTS) {
            if (now - effect.start > lifetime(effect)) EFFECTS.remove(effect);
            else if (effect.fx.kind() == PenitentFx.TRAIL) {
                Entity caster = minecraft.level.getEntity(effect.fx.entityId());
                if (caster != null && now - effect.start < effect.ms()) {
                    effect.points.add(caster.getPosition(partial).add(0, caster.getBbHeight() * 0.5, 0));
                    effect.times.add(now);
                }
            }
        }
        stack.pushPose();
        context.submitNodeCollector().submitCustomGeometry(stack, RenderTypes.debugQuads(),
                (pose, vertices) -> drawAll(new FxDraw(pose, vertices, camera), true, now, partial, anguished));
        context.submitNodeCollector().submitCustomGeometry(stack, RenderTypes.lightning(),
                (pose, vertices) -> drawAll(new FxDraw(pose, vertices, camera), false, now, partial, anguished));
        stack.popPose();
    }

    private static void drawAll(FxDraw draw, boolean dark, long now, float partial, List<HollowedPenitent> anguished) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        if (!dark) for (HollowedPenitent penitent : anguished) anguish(draw, penitent, now, partial);
        for (Effect effect : EFFECTS) {
            long age = now - effect.start;
            if (age < 0 || age > lifetime(effect)) continue;
            Entity caster = minecraft.level.getEntity(effect.fx.entityId());
            switch (effect.fx.kind()) {
                case PenitentFx.REND -> { if (!dark) rend(draw, effect, age, caster, partial); }
                case PenitentFx.CHARGE -> charge(draw, dark, effect, age);
                case PenitentFx.SHOCKWAVE -> shockwave(draw, dark, effect, age);
                case PenitentFx.LANDING -> landing(draw, dark, effect, age);
                case PenitentFx.TRAIL -> trail(draw, dark, effect, now);
                case PenitentFx.REACH -> reach(draw, dark, effect, age);
                case PenitentFx.HOLD -> hold(draw, dark, effect, age, caster, minecraft.level.getEntity(effect.fx.other()), partial);
                case PenitentFx.POOL -> pool(draw, dark, effect, age);
                case PenitentFx.BURST -> burst(draw, dark, effect, age);
                case PenitentFx.MOURN -> { if (!dark) mourn(draw, effect, age, caster, partial); }
                case PenitentFx.STAGGER -> { if (!dark) stagger(draw, effect, age, caster, partial); }
                default -> { }
            }
        }
    }

    // ---- the effects

    /** Glow around his chest that grows and flickers with his Anguish stacks. */
    private static void anguish(FxDraw draw, HollowedPenitent penitent, long now, float partial) {
        int stacks = penitent.anguish();
        Vec3 chest = penitent.getPosition(partial).add(0, penitent.getBbHeight() * 0.7, 0);
        float flicker = 0.7F + 0.3F * (float) Math.sin(now / 90.0 + penitent.getId());
        draw.faceRing(chest, 0.9F, 1.2F + 0.25F * stacks, argb(0.06F * stacks * flicker, CRIMSON));
        draw.faceRing(chest, 0.8F, 1.0F, argb(0.05F * stacks * flicker, BLOOD));
    }

    /** Three claw marks through the air in front of him, drawn across in the swing's direction. */
    private static void rend(FxDraw draw, Effect effect, long age, Entity caster, float partial) {
        Vec3 origin = caster != null ? caster.getPosition(partial) : effect.fx.a();
        boolean backhand = effect.fx.other() == 2;
        double yaw = Math.toRadians(effect.fx.value() + 90);
        double half = Math.toRadians(55);
        float reveal = Math.min(1F, age / 110F);
        float fade = age < 150 ? 1F : Math.max(0F, 1F - (age - 150) / 270F);
        int segments = 14;
        for (int claw = 0; claw < 3; claw++) {
            double radius = (backhand ? 2.9 : 2.5) + claw * 0.4;
            double height = 1.0 + claw * 0.35 + (backhand ? 0.2 : 0);
            float width = (backhand ? 0.16F : 0.12F) * (1 - Math.abs(claw - 1) * 0.3F);
            Vec3 previous = null;
            for (int i = 0; i <= segments; i++) {
                float t = i / (float) segments;
                if (t > reveal) break;
                double angle = backhand ? yaw - half + 2 * half * t : yaw + half - 2 * half * t;
                double tilt = (t - 0.5) * (backhand ? -0.9 : 0.9);
                Vec3 point = origin.add(Math.cos(angle) * radius, height + tilt, Math.sin(angle) * radius);
                if (previous != null) {
                    float taper = (float) Math.sin(Math.PI * t);
                    draw.beam(previous, point, width * 2.6F * taper + 0.01F, argb(0.35F * fade, CRIMSON));
                    draw.beam(previous, point, width * taper + 0.005F, argb(0.9F * fade, VOID));
                }
                previous = point;
            }
        }
    }

    /** Tar creeping over the danger zone until the wave goes off, under a crimson edge. */
    private static void charge(FxDraw draw, boolean dark, Effect effect, long age) {
        Vec3 at = effect.fx.a();
        float radius = effect.fx.value();
        float progress = Math.min(1F, age / (float) Math.max(1, effect.ms()));
        if (dark) {
            draw.disk(at, radius * progress, argb(0.45F + 0.25F * progress, TAR));
            return;
        }
        float pulse = 0.6F + 0.4F * (float) Math.sin(age / 80.0);
        draw.ring(at, radius, 0.14F, argb(0.6F * pulse + 0.3F * progress, BLOOD));
        draw.ring(at, radius * progress, 0.2F, argb(0.5F, CRIMSON));
        draw.ring(at, radius * progress, 0.05F, argb(0.8F, VOID));
    }

    private static void shockwave(FxDraw draw, boolean dark, Effect effect, long age) {
        Vec3 at = effect.fx.a();
        float radius = effect.fx.value();
        float p = Math.min(1F, age / (float) Math.max(1, effect.ms()));
        float eased = 1 - (1 - p) * (1 - p);
        float fade = age > effect.ms() ? Math.max(0F, 1 - (age - effect.ms()) / 300F) : 1 - p * 0.5F;
        if (dark) {
            draw.ring(at, radius * eased, 0.9F, argb(0.55F * fade, TAR));
            return;
        }
        draw.ring(at, radius * eased, 0.5F, argb(0.5F * fade, CRIMSON));
        draw.ring(at, radius * eased, 0.12F, argb(0.9F * fade, VOID));
        draw.ring(at.add(0, 0.9, 0), radius * eased * 0.92F, 0.08F, argb(0.35F * fade, BLOOD));
        for (int i = 0; i < 7; i++) {
            double angle = i * Math.PI * 2 / 7 + 0.7;
            Vec3 end = at.add(Math.cos(angle) * radius * eased * 0.85, 0, Math.sin(angle) * radius * eased * 0.85);
            draw.groundLine(at, end, 0.1F, argb(0.5F * fade, BLOOD));
        }
    }

    /** Where the lunge lands: a ring that closes in until he hits. */
    private static void landing(FxDraw draw, boolean dark, Effect effect, long age) {
        Vec3 at = effect.fx.a();
        float radius = effect.fx.value();
        float p = Math.min(1F, age / (float) Math.max(1, effect.ms()));
        if (dark) {
            draw.disk(at, radius, argb(0.25F + 0.35F * p, TAR));
            return;
        }
        draw.ring(at, radius, 0.12F, argb(0.8F, BLOOD));
        draw.ring(at, radius * (1.8F - 0.8F * p), 0.18F, argb(0.6F * p + 0.2F, CRIMSON));
        draw.groundLine(at.add(-radius * 0.5, 0, 0), at.add(radius * 0.5, 0, 0), 0.08F, argb(0.6F, VOID));
        draw.groundLine(at.add(0, 0, -radius * 0.5), at.add(0, 0, radius * 0.5), 0.08F, argb(0.6F, VOID));
    }

    /** A ribbon of tar left in the air behind the leap, thinning away. */
    private static void trail(FxDraw draw, boolean dark, Effect effect, long now) {
        List<Vec3> points = effect.points;
        for (int i = 1; i < points.size(); i++) {
            float life = 1 - Math.min(1F, (now - effect.times.get(i)) / 500F);
            if (life <= 0) continue;
            if (dark) draw.beam(points.get(i - 1), points.get(i), 0.55F * life, argb(0.7F * life, TAR));
            else draw.beam(points.get(i - 1), points.get(i), 0.12F * life, argb(0.6F * life, CRIMSON));
        }
    }

    /** The grasp reaching out in front of him, closing when it grabs. */
    private static void reach(FxDraw draw, boolean dark, Effect effect, long age) {
        Vec3 apex = effect.fx.a();
        float half = (float) effect.fx.b().x, radius = (float) effect.fx.b().y, yaw = effect.fx.value();
        float p = Math.min(1F, age / (float) Math.max(1, effect.ms()));
        if (age > effect.ms()) {
            if (!dark) draw.sectorFill(apex, yaw, half, radius * (1 - (age - effect.ms()) / 200F), argb(0.4F, BLOOD));
            return;
        }
        if (dark) draw.sectorFill(apex, yaw, half, radius * p, argb(0.5F, TAR));
        else draw.sector(apex, yaw, half, radius, 0.1F, argb(0.7F, BLOOD), true);
    }

    /** A tendril of tar from his hand to the one he holds, and rings of it binding them. */
    private static void hold(FxDraw draw, boolean dark, Effect effect, long age, Entity caster, Entity held, float partial) {
        if (caster == null || held == null) return;
        Vec3 base = caster.getPosition(partial);
        Vec3 forward = Vec3.directionFromRotation(0, caster.getYRot());
        Vec3 hand = base.add(forward.scale(caster.getBbWidth() / 2 + 1.4)).add(0, 1.4, 0);
        Vec3 feet = held.getPosition(partial);
        Vec3 chest = feet.add(0, held.getBbHeight() * 0.55, 0);
        if (dark) {
            draw.beam(hand, chest, 0.28F, argb(0.85F, TAR));
            draw.faceDisk(hand, 0.45F, argb(0.8F, TAR));
            return;
        }
        float pulse = 0.7F + 0.3F * (float) Math.sin(age / 70.0);
        draw.beam(hand, chest, 0.07F, argb(0.8F * pulse, BLOOD));
        double spin = age / 180.0;
        for (int ring = 0; ring < 3; ring++) {
            double y = held.getBbHeight() * (0.25 + ring * 0.3);
            float r = 0.55F + 0.08F * (float) Math.sin(spin * 2 + ring);
            draw.ring(feet.add(0, y - FxDraw.LIFT, 0), r, 0.1F, argb(0.65F * pulse, ring == 1 ? BLOOD : CRIMSON));
        }
    }

    /** A pool of tar on the ground with a dim crimson rim and slow bubbles. */
    private static void pool(FxDraw draw, boolean dark, Effect effect, long age) {
        Vec3 at = effect.fx.a();
        float radius = effect.fx.value();
        float grow = Math.min(1F, age / 300F);
        float shrink = Math.min(1F, (effect.ms() - age) / 500F);
        float size = radius * grow * Math.max(0F, shrink);
        if (size <= 0.02F) return;
        if (dark) {
            draw.disk(at, size, argb(0.88F, TAR));
            return;
        }
        draw.ring(at, size, 0.1F, argb(0.35F, CRIMSON));
        for (int i = 0; i < 4; i++) {
            long cycle = (age + i * 370L) % 1500L;
            float b = cycle / 1500F;
            double angle = i * 1.9 + (age + i * 370L) / 1500 * 2.3;
            Vec3 spot = at.add(Math.cos(angle) * size * 0.55, 0.01, Math.sin(angle) * size * 0.55);
            draw.ring(spot, 0.1F + 0.3F * b, 0.05F, argb(0.5F * (1 - b), BLOOD));
        }
    }

    /** A splash of tar and a crimson flash spreading out from a point. */
    private static void burst(FxDraw draw, boolean dark, Effect effect, long age) {
        Vec3 at = effect.fx.a();
        float size = effect.fx.value();
        float life = Math.max(400, effect.ms());
        float p = Math.min(1F, age / life);
        float eased = 1 - (1 - p) * (1 - p);
        if (dark) {
            draw.faceDisk(at, size * (0.4F + 0.6F * eased), argb(0.75F * (1 - p), TAR));
            return;
        }
        draw.faceRing(at, size * eased * 0.9F, size * eased * 1.15F, argb(0.7F * (1 - p), BLOOD));
        draw.faceRing(at, size * eased * 1.1F, size * eased * 1.5F, argb(0.3F * (1 - p), CRIMSON));
        if (p < 0.3F) draw.faceDisk(at, size * 0.45F, argb(0.6F * (1 - p / 0.3F), VOID));
    }

    /** A slow pulse around him while he mourns: one swell with every dry sob. */
    private static void mourn(FxDraw draw, Effect effect, long age, Entity caster, float partial) {
        if (caster == null) return;
        Vec3 chest = caster.getPosition(partial).add(0, effect.fx.value() * 0.65, 0);
        float sob = (age % 1000) / 1000F;
        float swell = (float) Math.sin(Math.PI * sob);
        draw.faceRing(chest, 0.9F + 0.6F * sob, 1.1F + 0.9F * sob, argb(0.35F * swell, CRIMSON));
        draw.ring(caster.getPosition(partial), 1.2F + 1.5F * sob, 0.12F, argb(0.4F * (1 - sob), BLOOD));
    }

    /** Dim stars circling over his head while he reels. */
    private static void stagger(FxDraw draw, Effect effect, long age, Entity caster, float partial) {
        if (caster == null) return;
        Vec3 top = caster.getPosition(partial).add(0, effect.fx.value() + 0.3, 0);
        float fade = Math.min(1F, (effect.ms() - age) / 300F);
        for (int i = 0; i < 5; i++) {
            double angle = age / 220.0 + i * Math.PI * 2 / 5;
            Vec3 star = top.add(Math.cos(angle) * 0.7, Math.sin(angle * 2) * 0.08, Math.sin(angle) * 0.7);
            draw.billboard(star, 0.12F, argb(0.85F * fade, VOID));
            draw.billboard(star, 0.25F, argb(0.3F * fade, CRIMSON));
        }
    }
}
