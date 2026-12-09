package ekuzo.echeloncore.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import ekuzo.echeloncore.entity.UmbralLich;
import ekuzo.echeloncore.entity.UmbralLich.FxPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Draws the Umbral Lich's attacks as glowing geometry (the Void Wraith beam's render type), no textures and almost
 * no particles:
 * <ul>
 *     <li>death ray: a violet line on the ground that fills from start to end, then a beam that races along it;</li>
 *     <li>meteors: a ring on the ground that fills in, a falling ball of dark energy with a trail, a flash ring;</li>
 *     <li>grasp: a circle sector that fills outwards, then snaps shut towards the lich; tethers to pulled players;</li>
 *     <li>shockwave: rings and cracks spreading over the ground from the staff;</li>
 *     <li>shadow bolt: a short-lived streak from the orb.</li>
 * </ul>
 */
final class UmbralLichFxRenderer {
    private static final List<Effect> EFFECTS = new CopyOnWriteArrayList<>();
    private static final int DEEP = 0x4A0E8F, VIOLET = 0x8E2DE2, BRIGHT = 0xC77DFF, PALE = 0xF2DDFF;

    private record Effect(FxPayload fx, long start) {
        long warnMs() { return fx.ticks() * 50L; }
    }

    private UmbralLichFxRenderer() { }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(FxPayload.TYPE,
                (payload, context) -> EFFECTS.add(new Effect(payload, System.currentTimeMillis())));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> EFFECTS.clear());
        LevelRenderEvents.COLLECT_SUBMITS.register(UmbralLichFxRenderer::submit);
    }

    private static long lifetime(Effect effect) {
        return switch (effect.fx().kind()) {
            case FxPayload.BOLT -> 350;
            case FxPayload.LASER -> effect.warnMs() + 950;
            case FxPayload.METEOR -> effect.warnMs() + 550;
            case FxPayload.BLACK_HOLE -> effect.warnMs() + 450;
            case FxPayload.CONE -> effect.warnMs() + 400;
            case FxPayload.TETHER -> effect.warnMs();
            default -> effect.warnMs() + 250;
        };
    }

    private static void submit(LevelRenderContext context) {
        if (EFFECTS.isEmpty()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        long now = System.currentTimeMillis();
        Vec3 camera = context.levelState().cameraRenderState.pos;
        float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        PoseStack stack = context.poseStack();
        for (Effect effect : EFFECTS) {
            long age = now - effect.start();
            if (age > lifetime(effect)) {
                EFFECTS.remove(effect);
                continue;
            }
            Entity lich = minecraft.level.getEntity(effect.fx().entityId());
            Vec3 orb = lich instanceof UmbralLich l ? UmbralLich.orb(l.getPosition(partial), l.getViewYRot(partial)) : null;
            Vec3 tip = lich instanceof UmbralLich l ? UmbralLich.staffTip(l.getPosition(partial), l.getViewYRot(partial)) : null;
            stack.pushPose();
            if (effect.fx().kind() == FxPayload.BLACK_HOLE)
                context.submitNodeCollector().submitCustomGeometry(stack, RenderTypes.debugQuads(),
                        (pose, vertices) -> blackHoleCore(new FxDraw(pose, vertices, camera), effect, age));
            context.submitNodeCollector().submitCustomGeometry(stack, RenderTypes.lightning(), (pose, vertices) -> {
                FxDraw draw = new FxDraw(pose, vertices, camera);
                switch (effect.fx().kind()) {
                    case FxPayload.BOLT -> bolt(draw, effect, age, orb);
                    case FxPayload.LASER -> laser(draw, effect, age, tip);
                    case FxPayload.BLACK_HOLE -> blackHoleGlow(draw, effect, age);
                    case FxPayload.METEOR -> meteor(draw, effect, age);
                    case FxPayload.CONE -> cone(draw, effect, age);
                    case FxPayload.TETHER -> tether(draw, effect, age, orb, minecraft.level.getEntity(effect.fx().other()), partial);
                    case FxPayload.SHOCKWAVE -> shockwave(draw, effect, age);
                    default -> { }
                }
            });
            stack.popPose();
        }
    }

    // ---- the attacks

    private static void bolt(FxDraw draw, Effect effect, long age, Vec3 orb) {
        if (orb == null) return;
        float fade = 1 - age / 350F;
        draw.beam(orb, effect.fx().a(), 0.22F, argb(0.35F * fade, VIOLET));
        draw.beam(orb, effect.fx().a(), 0.07F, argb(fade, PALE));
    }

    /**
     * The death ray: while the lich aims, a faint line on the ground and a thin thread from the staff's tip to where
     * the line starts. Then the beam leaves the tip and its end runs along the line, burning it into the ground;
     * the beam vanishes quickly, the burnt line fades a little later.
     */
    private static void laser(FxDraw draw, Effect effect, long age, Vec3 tip) {
        Vec3 from = effect.fx().a(), to = effect.fx().b();
        long warn = effect.warnMs();
        if (age < warn) {
            float progress = age / (float) warn;
            float pulse = 0.5F + 0.5F * (float) Math.sin(age / 60.0);
            draw.groundLine(from, to, 0.55F, argb(0.18F + 0.1F * pulse, DEEP));
            draw.groundLine(from, from.add(to.subtract(from).scale(progress)), 0.32F, argb(0.45F, VIOLET));
            draw.groundLine(from, to, 0.05F, argb(0.7F, BRIGHT));
            if (tip != null) {
                draw.beam(tip, from, 0.02F + 0.04F * progress, argb(0.3F + 0.5F * progress, BRIGHT));
                draw.billboard(tip, 0.15F + 0.3F * progress, argb(0.6F + 0.3F * progress, PALE));
            }
            return;
        }
        long fire = age - warn;
        float sweep = Math.min(1F, fire / 300F);
        float beamFade = fire < 320 ? 1F : Math.max(0F, 1F - (fire - 320) / 250F);
        float burnFade = fire < 400 ? 1F : Math.max(0F, 1F - (fire - 400) / 550F);
        Vec3 head = from.add(to.subtract(from).scale(sweep));
        // The burnt line on the ground, from the start to where the beam is now.
        draw.groundLine(from, head, 1.0F, argb(0.3F * burnFade, DEEP));
        draw.groundLine(from, head, 0.45F, argb(0.6F * burnFade, VIOLET));
        draw.groundLine(from, head, 0.12F, argb(0.9F * burnFade, PALE));
        if (tip == null || beamFade <= 0) return;
        // The beam from the staff's tip down to the moving end of the line.
        Vec3 hit = head.add(0, 0.05, 0);
        draw.beam(tip, hit, 0.5F, argb(0.3F * beamFade, DEEP));
        draw.beam(tip, hit, 0.24F, argb(0.65F * beamFade, VIOLET));
        draw.beam(tip, hit, 0.08F, argb(beamFade, PALE));
        draw.billboard(tip, 0.55F * beamFade, argb(0.9F * beamFade, PALE));
        draw.billboard(hit, 0.8F * beamFade + 0.2F, argb(0.8F * beamFade, BRIGHT));
        draw.ring(head, 0.6F + 0.3F * (float) Math.sin(fire / 40.0), 0.15F, argb(0.7F * beamFade, PALE));
    }

    /** Opens over half a second, stays while the meteors fly, and closes after the shower. */
    private static float holeSize(Effect effect, long age) {
        float open = Math.min(1F, age / 500F);
        open = 1 - (1 - open) * (1 - open);
        if (age > effect.warnMs()) open *= Math.max(0F, 1F - (age - effect.warnMs()) / 450F);
        return open;
    }

    /** The black center of the hole, drawn with normal blending so it can be dark. */
    private static void blackHoleCore(FxDraw draw, Effect effect, long age) {
        float size = holeSize(effect, age);
        if (size <= 0.01F) return;
        Vec3 at = effect.fx().a();
        draw.faceDisk(at, 1.95F * size, 0xC0050208);
        draw.faceDisk(at, 1.45F * size, 0xFA000000);
    }

    /** Glow around the hole: a bright photon ring, a wide violet haze and three arms of light swirling into it. */
    private static void blackHoleGlow(FxDraw draw, Effect effect, long age) {
        float size = holeSize(effect, age);
        if (size <= 0.01F) return;
        Vec3 at = effect.fx().a();
        float flicker = 0.85F + 0.15F * (float) Math.sin(age / 70.0);
        draw.faceRing(at, 1.45F * size, 1.75F * size, argb(0.9F * flicker, PALE));
        draw.faceRing(at, 1.7F * size, 2.6F * size, argb(0.35F, VIOLET));
        draw.faceRing(at, 2.5F * size, 4.2F * size, argb(0.15F, DEEP));
        double spin = age / 260.0;
        for (int arm = 0; arm < 3; arm++) {
            Vec3 previous = null;
            for (int step = 0; step <= 14; step++) {
                double r = (4.6 - step * 0.22) * size;
                double angle = spin + arm * Math.PI * 2 / 3 + step * 0.38;
                Vec3 point = at.add(Math.cos(angle) * r, Math.sin(angle * 2) * 0.25 * size, Math.sin(angle) * r);
                if (previous != null) {
                    float t = step / 14F;
                    draw.beam(previous, point, (0.32F - 0.18F * t) * size, argb((0.15F + 0.45F * t) * flicker, t > 0.7F ? BRIGHT : VIOLET));
                }
                previous = point;
            }
        }
    }

    private static void meteor(FxDraw draw, Effect effect, long age) {
        Vec3 at = effect.fx().a();
        float radius = effect.fx().value();
        long warn = effect.warnMs();
        if (age < warn) {
            float progress = age / (float) warn;
            draw.ring(at, radius, 0.12F, argb(0.75F, BRIGHT));
            draw.disk(at, radius * progress, argb(0.22F + 0.15F * progress, VIOLET));
            draw.ring(at, radius * progress, 0.06F, argb(0.6F, PALE));
            // Shot out of the black hole (older servers send none: then it falls from the sky).
            Vec3 hole = effect.fx().b();
            boolean fromHole = hole.lengthSqr() > 1.0E-6;
            Vec3 start = fromHole ? hole : at.add(-3, 16.5, -2);
            long fallMs = fromHole ? 520 : 380;
            if (age > warn - fallMs) {
                float fall = (age - (warn - fallMs)) / (float) fallMs;
                fall = fall * fall;
                Vec3 ball = start.lerp(at.add(0, 0.5, 0), fall);
                Vec3 back = start.subtract(ball);
                Vec3 tail = back.lengthSqr() < 1.0E-4 ? ball : ball.add(back.normalize().scale(Math.min(5.0, back.length())));
                draw.beam(ball, tail, 0.55F, argb(0.25F, DEEP));
                draw.beam(ball, tail, 0.22F, argb(0.5F, VIOLET));
                draw.billboard(ball, 1.1F, argb(0.5F, DEEP));
                draw.billboard(ball, 0.7F, argb(0.8F, VIOLET));
                draw.billboard(ball, 0.35F, argb(1F, PALE));
            }
            return;
        }
        float p = (age - warn) / 550F, fade = 1 - p;
        draw.ring(at, radius * (0.6F + 1.0F * p), 0.35F * fade + 0.05F, argb(0.8F * fade, BRIGHT));
        draw.disk(at, radius * (1 - p * 0.5F), argb(0.4F * fade, VIOLET));
        draw.billboard(at.add(0, 0.6, 0), 1.6F * fade, argb(0.7F * fade, PALE));
    }

    private static void cone(FxDraw draw, Effect effect, long age) {
        Vec3 apex = effect.fx().a();
        float half = (float) effect.fx().b().x, radius = (float) effect.fx().b().y, yaw = effect.fx().value();
        long warn = effect.warnMs();
        if (age < warn) {
            float progress = age / (float) warn;
            draw.sector(apex, yaw, half, radius, 0.12F, argb(0.7F, BRIGHT), true);
            draw.sectorFill(apex, yaw, half, radius * progress, argb(0.22F + 0.12F * progress, VIOLET));
            return;
        }
        float p = (age - warn) / 400F;
        draw.sectorFill(apex, yaw, half, radius * (1 - p), argb(0.45F * (1 - p), BRIGHT));
    }

    private static void tether(FxDraw draw, Effect effect, long age, Vec3 orb, Entity pulled, float partial) {
        if (orb == null || pulled == null) return;
        float fade = 1 - age / (float) Math.max(1, effect.warnMs());
        Vec3 at = pulled.getPosition(partial).add(0, pulled.getBbHeight() * 0.55, 0);
        draw.beam(orb, at, 0.2F, argb(0.35F * fade, VIOLET));
        draw.beam(orb, at, 0.06F, argb(0.9F * fade, PALE));
        draw.billboard(at, 0.5F, argb(0.5F * fade, BRIGHT));
    }

    private static void shockwave(FxDraw draw, Effect effect, long age) {
        Vec3 at = effect.fx().a();
        float radius = effect.fx().value();
        float p = Math.min(1F, age / (float) effect.warnMs());
        float eased = 1 - (1 - p) * (1 - p), fade = age > effect.warnMs() ? 1 - (age - effect.warnMs()) / 250F : 1 - p * 0.6F;
        draw.ring(at, radius * eased, 0.55F, argb(0.6F * fade, VIOLET));
        draw.ring(at, radius * eased, 0.15F, argb(0.9F * fade, PALE));
        draw.ring(at, radius * eased * 0.65F, 0.3F, argb(0.35F * fade, BRIGHT));
        if (p < 0.35F) draw.disk(at, 1.8F, argb(0.6F * (1 - p / 0.35F), PALE));
        for (int i = 0; i < 9; i++) {
            double angle = i * Math.PI * 2 / 9 + 0.4;
            Vec3 end = at.add(Math.cos(angle) * radius * eased * 0.9, 0, Math.sin(angle) * radius * eased * 0.9);
            draw.groundLine(at, end, 0.12F, argb(0.55F * fade, BRIGHT));
        }
    }


    private static int argb(float alpha, int rgb) {
        return Math.max(0, Math.min(255, Math.round(alpha * 255))) << 24 | rgb;
    }
}
