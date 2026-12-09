package ekuzo.echeloncore.client;

import com.mojang.blaze3d.vertex.PoseStack;
import ekuzo.echeloncore.entity.BrazierWitch;
import ekuzo.echeloncore.entity.BrazierWitch.FxPayload;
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
 * Draws the Brazier Witch's attacks as glowing geometry (see {@link FxDraw}), no textures and no particles:
 * <ul>
 *     <li>swing: a sector on the ground that fills, then a streak of fire along the bowl's path;</li>
 *     <li>coals: a marker where each one lands, the coal flying there in an arc with a tail, then ground that
 *     burns with flickering tongues of flame over a scorch mark;</li>
 *     <li>grasp: a ring around her with shadows of arms creeping out, then arms of bone holding each player;</li>
 *     <li>slam: a marker where the bowl lands, cracks and a flash, then a low wall of fire running outwards;</li>
 *     <li>lurkers: a thread of embers from each living lurker to her and a ward ring at her feet;</li>
 *     <li>stoke: embers spiralling into the bowl, a pillar of fire, a ring thrown outwards;</li>
 *     <li>steam when the bowl goes out.</li>
 * </ul>
 */
final class BrazierWitchFxRenderer {
    private static final List<Effect> EFFECTS = new CopyOnWriteArrayList<>();
    private static final int DEEP = 0x8A1A04, FIRE = 0xFF5A0A, BRIGHT = 0xFFA226, PALE = 0xFFE9A8;
    private static final int BONE = 0xD8CDB4, STEAM = 0xB8B8B8, SCORCH = 0x0A0604;

    private record Effect(FxPayload fx, long start) {
        long ms() { return fx.ticks() * 50L; }
    }

    private BrazierWitchFxRenderer() { }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(FxPayload.TYPE, (payload, context) -> {
            // A doused bowl takes all her fire with it.
            if (payload.kind() == FxPayload.STEAM && payload.other() == 1) EFFECTS.removeIf(effect ->
                    effect.fx().entityId() == payload.entityId() && isFire(effect.fx().kind()));
            EFFECTS.add(new Effect(payload, System.currentTimeMillis()));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> EFFECTS.clear());
        LevelRenderEvents.COLLECT_SUBMITS.register(BrazierWitchFxRenderer::submit);
    }

    private static boolean isFire(int kind) {
        return kind == FxPayload.COAL || kind == FxPayload.PATCH || kind == FxPayload.WAVE || kind == FxPayload.SLAM_WARN;
    }

    private static long lifetime(Effect effect) {
        return switch (effect.fx().kind()) {
            case FxPayload.SWING -> effect.ms() + 450;
            case FxPayload.COAL -> effect.ms();
            case FxPayload.GRASP -> effect.ms() + 300;
            case FxPayload.SLAM_WARN -> effect.ms() + 500;
            case FxPayload.WAVE -> effect.ms() + 200;
            case FxPayload.BURST -> effect.ms() + 250;
            case FxPayload.STOKE -> effect.ms() + 700;
            default -> effect.ms();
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
            Entity entity = minecraft.level.getEntity(effect.fx().entityId());
            Vec3 at = entity instanceof BrazierWitch witch ? witch.getPosition(partial) : null;
            float yaw = entity instanceof BrazierWitch witch ? witch.getViewYRot(partial) : 0;
            Entity other = minecraft.level.getEntity(effect.fx().other());
            int kind = effect.fx().kind();
            stack.pushPose();
            // Scorch marks are dark, so they need normal blending; everything else is light.
            if (kind == FxPayload.PATCH || kind == FxPayload.WAVE)
                context.submitNodeCollector().submitCustomGeometry(stack, RenderTypes.debugQuads(), (pose, vertices) -> {
                    FxDraw draw = new FxDraw(pose, vertices, camera);
                    if (kind == FxPayload.PATCH) patchScorch(draw, effect, age);
                    else waveScorch(draw, effect, age);
                });
            context.submitNodeCollector().submitCustomGeometry(stack, RenderTypes.lightning(), (pose, vertices) -> {
                FxDraw draw = new FxDraw(pose, vertices, camera);
                switch (kind) {
                    case FxPayload.SWING -> swing(draw, effect, age);
                    case FxPayload.COAL -> coal(draw, effect, age, at, yaw);
                    case FxPayload.PATCH -> patch(draw, effect, age);
                    case FxPayload.GRASP -> grasp(draw, effect, age);
                    case FxPayload.TETHER -> tether(draw, effect, age, at, other, partial);
                    case FxPayload.SLAM_WARN -> slamWarn(draw, effect, age);
                    case FxPayload.WAVE -> wave(draw, effect, age);
                    case FxPayload.LINK -> link(draw, effect, age, at, other, partial);
                    case FxPayload.BURST -> burst(draw, effect, age);
                    case FxPayload.STEAM -> steam(draw, effect, age);
                    case FxPayload.STOKE -> stoke(draw, effect, age, at, yaw);
                    case FxPayload.DEVOUR -> devour(draw, effect, age, at, yaw);
                    default -> { }
                }
            });
            stack.popPose();
        }
    }

    // ---------------------------------------------------------------- helpers

    private static int argb(float alpha, int rgb) { return FxDraw.argb(alpha, rgb); }

    /** A steady pseudo-random number in 0..1 for an index, so flames keep their places from frame to frame. */
    private static float random(int index, int salt) {
        double value = Math.sin(index * 12.9898 + salt * 78.233) * 43758.5453;
        return (float) (value - Math.floor(value));
    }

    private static int salt(Effect effect) { return (int) (effect.start() & 0xFFFF); }

    /** A tongue of flame standing on the ground: a wide dim one and a thin bright core, swaying a little. */
    private static void tongue(FxDraw draw, Vec3 foot, float height, float width, float alpha, long age, int index) {
        if (height <= 0.02F || alpha <= 0.01F) return;
        double sway = Math.sin(age / 90.0 + index * 1.7) * 0.12 * height;
        Vec3 tip = foot.add(sway, height, Math.cos(age / 110.0 + index) * 0.1 * height);
        draw.beam(foot, tip, width, argb(0.45F * alpha, FIRE));
        draw.beam(foot, foot.add(tip.subtract(foot).scale(0.65)), width * 0.45F, argb(0.85F * alpha, BRIGHT));
        draw.billboard(foot.add(0, 0.08, 0), width * 1.1F, argb(0.5F * alpha, PALE));
    }

    private static Vec3 around(Vec3 center, double angle, double radius) {
        return center.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
    }

    // ---------------------------------------------------------------- Brazier Swing

    private static void swing(FxDraw draw, Effect effect, long age) {
        Vec3 apex = effect.fx().a();
        float half = (float) effect.fx().b().x, radius = (float) effect.fx().b().y, yaw = effect.fx().value();
        boolean cold = effect.fx().other() == 1;
        int main = cold ? BONE : FIRE, edge = cold ? BONE : BRIGHT;
        long warn = effect.ms();
        if (age < warn) {
            float progress = age / (float) warn;
            draw.sector(apex, yaw, half, radius, 0.1F, argb(0.65F, edge), true);
            draw.sectorFill(apex, yaw, half, radius * progress, argb(0.16F + 0.14F * progress, main));
            return;
        }
        // The streak follows the bowl from her right to her left, 1 block above the ground.
        float p = (age - warn) / 450F, fade = 1 - p;
        float sweep = Math.min(1F, (age - warn) / 160F);
        double base = Math.toRadians(yaw + 90);
        double from = base + Math.toRadians(half), to = from - Math.toRadians(half * 2) * sweep;
        Vec3 center = apex.add(0, 1.0, 0);
        int steps = 18;
        Vec3 previous = null;
        for (int i = 0; i <= steps; i++) {
            double angle = from + (to - from) * i / steps;
            Vec3 point = around(center, angle, radius - 1.0);
            if (previous != null) {
                float along = i / (float) steps;
                draw.beam(previous, point, 0.55F * fade, argb(0.3F * fade * along, cold ? BONE : DEEP));
                draw.beam(previous, point, 0.28F * fade, argb(0.6F * fade * along, main));
                draw.beam(previous, point, 0.09F, argb(0.9F * fade * along, cold ? BONE : PALE));
            }
            previous = point;
        }
        if (previous != null && !cold) draw.billboard(previous, 0.7F * fade, argb(0.8F * fade, PALE));
        draw.sectorFill(apex, yaw, half, radius, argb(0.25F * fade * fade, edge));
    }

    // ---------------------------------------------------------------- Ember Scatter

    private static void coal(FxDraw draw, Effect effect, long age, Vec3 witch, float yaw) {
        Vec3 land = effect.fx().a();
        float radius = effect.fx().value();
        float progress = age / (float) Math.max(1, effect.ms());
        float pulse = 0.5F + 0.5F * (float) Math.sin(age / 55.0);
        draw.ring(land, radius, 0.1F, argb(0.7F, BRIGHT));
        draw.disk(land, radius * progress, argb(0.14F + 0.16F * progress, FIRE));
        draw.ring(land, radius * progress, 0.05F, argb(0.5F + 0.3F * pulse, PALE));
        if (witch == null) return;
        // Thrown from the bowl at the top of her fling: a high arc.
        Vec3 start = witch.add(Vec3.directionFromRotation(0, yaw).scale(1.6)).add(0, 3.2, 0);
        double height = 3.0 + start.distanceTo(land) * 0.22;
        Vec3 ball = arc(start, land, progress, height);
        Vec3 tail = arc(start, land, Math.max(0, progress - 0.09F), height);
        draw.beam(ball, tail, 0.3F, argb(0.3F, DEEP));
        draw.beam(ball, tail, 0.14F, argb(0.6F, FIRE));
        draw.billboard(ball, 0.42F, argb(0.5F, FIRE));
        draw.billboard(ball, 0.26F, argb(0.85F, BRIGHT));
        draw.billboard(ball, 0.12F, argb(1F, PALE));
    }

    private static Vec3 arc(Vec3 from, Vec3 to, float t, double height) {
        return from.lerp(to, t).add(0, Math.sin(t * Math.PI) * height, 0);
    }

    private static float patchStrength(Effect effect, long age) {
        float in = Math.min(1F, age / 200F), out = Math.min(1F, (effect.ms() - age) / 700F);
        return Math.max(0F, Math.min(in, out));
    }

    private static void patchScorch(FxDraw draw, Effect effect, long age) {
        float strength = patchStrength(effect, age);
        draw.disk(effect.fx().a(), effect.fx().value() * 1.05F, argb(0.55F * strength, SCORCH));
    }

    private static void patch(FxDraw draw, Effect effect, long age) {
        Vec3 at = effect.fx().a();
        float radius = effect.fx().value(), strength = patchStrength(effect, age);
        int salt = salt(effect);
        float flicker = 0.8F + 0.2F * (float) Math.sin(age / 70.0 + salt);
        draw.disk(at, radius * 0.95F, argb(0.2F * strength * flicker, FIRE));
        draw.ring(at, radius, 0.12F, argb(0.55F * strength, BRIGHT));
        draw.ring(at, radius * 0.55F, 0.3F, argb(0.18F * strength * flicker, BRIGHT));
        // A coal that just landed: a quick flash and a ring thrown out.
        if (effect.fx().other() == 1 && age < 320) {
            float p = age / 320F;
            draw.ring(at, radius * (0.4F + 1.1F * p), 0.3F * (1 - p) + 0.05F, argb(0.8F * (1 - p), PALE));
            draw.billboard(at.add(0, 0.5, 0), 1.3F * (1 - p), argb(0.7F * (1 - p), PALE));
        }
        for (int i = 0; i < 9; i++) {
            double angle = random(i, salt) * Math.PI * 2, distance = Math.sqrt(random(i, salt + 7)) * radius * 0.85;
            float beat = 0.5F + 0.5F * (float) Math.sin(age / (95.0 + 30 * random(i, salt + 3)) + i * 2.1);
            float height = (0.45F + 0.75F * beat * random(i, salt + 11) + 0.25F * beat) * strength;
            tongue(draw, around(at, angle, distance), height, 0.16F + 0.08F * random(i, salt + 5), strength, age, i);
        }
        // Sparks drifting up.
        for (int i = 0; i < 6; i++) {
            float cycle = ((age / (900F + 500F * random(i, salt + 13))) + random(i, salt + 17)) % 1F;
            double angle = random(i, salt + 19) * Math.PI * 2, distance = random(i, salt + 23) * radius * 0.8;
            Vec3 spark = around(at, angle + cycle, distance).add(0, 0.3 + cycle * 2.0, 0);
            draw.billboard(spark, 0.05F, argb((1 - cycle) * strength, PALE));
        }
    }

    // ---------------------------------------------------------------- Grasping Mane

    private static void grasp(FxDraw draw, Effect effect, long age) {
        Vec3 at = effect.fx().a();
        float radius = effect.fx().value();
        long warn = effect.ms();
        if (age >= warn) {
            float p = (age - warn) / 300F;
            draw.ring(at, radius * (1 - p), 0.5F * (1 - p), argb(0.7F * (1 - p), BONE));
            draw.disk(at, radius * (1 - p), argb(0.2F * (1 - p), BONE));
            return;
        }
        float progress = age / (float) warn;
        draw.ring(at, radius, 0.12F, argb(0.7F, BONE));
        draw.disk(at, radius, argb(0.06F + 0.1F * progress, BONE));
        // Shadows of the arms creep outwards across the ground, bent like fingers.
        for (int i = 0; i < 10; i++) {
            double angle = i * Math.PI * 2 / 10 + 0.3;
            double reach = radius * Math.min(1.0, progress * 1.15);
            Vec3 elbow = around(at, angle + 0.12, reach * 0.55), claw = around(at, angle - 0.1, reach);
            draw.groundLine(around(at, angle, 0.9), elbow, 0.2F, argb(0.5F, BONE));
            draw.groundLine(elbow, claw, 0.14F, argb(0.6F, BONE));
            for (int finger = -1; finger <= 1; finger++)
                draw.groundLine(claw, around(at, angle - 0.1 + finger * 0.09, reach + 0.45), 0.06F, argb(0.7F, PALE));
        }
    }

    /** An arm of bone from her mane to a held player: two jointed segments and a claw closed around them. */
    private static void tether(FxDraw draw, Effect effect, long age, Vec3 witch, Entity held, float partial) {
        if (witch == null || held == null) return;
        float fade = Math.min(1F, (effect.ms() - age) / 200F);
        Vec3 from = BrazierWitch.mane(witch);
        Vec3 to = held.getPosition(partial).add(0, held.getBbHeight() * 0.6, 0);
        Vec3 elbow = from.lerp(to, 0.5).add(0, 0.9 + 0.15 * Math.sin(age / 120.0), 0);
        for (Vec3[] segment : new Vec3[][]{{from, elbow}, {elbow, to}}) {
            draw.beam(segment[0], segment[1], 0.16F, argb(0.35F * fade, BONE));
            draw.beam(segment[0], segment[1], 0.06F, argb(0.9F * fade, PALE));
        }
        draw.billboard(elbow, 0.16F, argb(0.7F * fade, BONE));
        for (int i = 0; i < 4; i++) {
            double angle = i * Math.PI / 2 + age / 400.0;
            Vec3 tip = to.add(Math.cos(angle) * 0.55, -0.25, Math.sin(angle) * 0.55);
            draw.beam(to.add(0, 0.35, 0), tip, 0.05F, argb(0.85F * fade, BONE));
        }
    }

    // ---------------------------------------------------------------- Cinder Slam

    private static void slamWarn(FxDraw draw, Effect effect, long age) {
        Vec3 at = effect.fx().a();
        float radius = effect.fx().value();
        long warn = effect.ms();
        if (age < warn) {
            float progress = age / (float) warn;
            draw.ring(at, radius, 0.14F, argb(0.8F, BRIGHT));
            draw.disk(at, radius * progress, argb(0.2F + 0.2F * progress, FIRE));
            // Rings running outwards say where the fire will go.
            for (int i = 0; i < 2; i++) {
                float cycle = ((age / 520F) + i * 0.5F) % 1F;
                draw.ring(at, radius + cycle * 4.5F, 0.07F, argb(0.45F * (1 - cycle), BRIGHT));
            }
            return;
        }
        // Impact: a flash and cracks glowing in the ground.
        float p = (age - warn) / 500F, fade = 1 - p;
        draw.disk(at, radius * (1 + 0.3F * p), argb(0.6F * fade * fade, PALE));
        draw.billboard(at.add(0, 0.7, 0), 2.6F * fade, argb(0.6F * fade, PALE));
        int salt = salt(effect);
        for (int i = 0; i < 11; i++) {
            double angle = i * Math.PI * 2 / 11 + random(i, salt) * 0.4;
            double length = radius * (1.1 + 0.9 * random(i, salt + 3)) * Math.min(1F, p * 3F);
            Vec3 middle = around(at, angle + 0.12 * (random(i, salt + 5) - 0.5), length * 0.5);
            Vec3 end = around(at, angle, length);
            draw.groundLine(at, middle, 0.16F, argb(0.8F * fade, BRIGHT));
            draw.groundLine(middle, end, 0.09F, argb(0.8F * fade, PALE));
        }
    }

    private static float waveRadius(Effect effect, long age) {
        return effect.fx().value() * Math.min(1F, age / (float) Math.max(1, effect.ms()));
    }

    private static void waveScorch(FxDraw draw, Effect effect, long age) {
        float radius = waveRadius(effect, age);
        if (radius < 1.2F) return;
        float fade = age > effect.ms() ? 1 - (age - effect.ms()) / 200F : 1F;
        draw.ring(effect.fx().a(), radius - 0.9F, 1.1F, argb(0.4F * fade, SCORCH));
    }

    /** A low wall of fire on a ring that runs outwards: low enough to jump, and it thins as it spreads. */
    private static void wave(FxDraw draw, Effect effect, long age) {
        Vec3 at = effect.fx().a();
        float radius = waveRadius(effect, age);
        float reach = Math.min(1F, age / (float) Math.max(1, effect.ms()));
        float fade = age > effect.ms() ? 1 - (age - effect.ms()) / 200F : 1F - 0.35F * reach;
        int hot = effect.fx().other() == 1 ? PALE : BRIGHT;
        draw.ring(at, radius, 0.7F, argb(0.3F * fade, DEEP));
        draw.ring(at, radius, 0.4F, argb(0.6F * fade, FIRE));
        draw.ring(at, radius, 0.12F, argb(0.95F * fade, hot));
        draw.ring(at, Math.max(0F, radius - 0.9F), 0.5F, argb(0.2F * fade, FIRE));
        int salt = salt(effect);
        int count = Math.max(10, (int) (radius * 5.5F));
        for (int i = 0; i < count; i++) {
            double angle = i * Math.PI * 2 / count + random(i, salt) * 0.08;
            float beat = 0.5F + 0.5F * (float) Math.sin(age / 60.0 + i * 1.9);
            float height = 0.35F + 0.4F * beat * random(i, salt + 9) + 0.12F * beat;
            tongue(draw, around(at, angle, radius).add(0, FxDraw.LIFT, 0), height, 0.16F, fade, age, i);
        }
    }

    // ---------------------------------------------------------------- lurkers

    /** A thread of embers from a lurker to her, with beads of light running along it, and a ward at her feet. */
    private static void link(FxDraw draw, Effect effect, long age, Vec3 witch, Entity lurker, float partial) {
        if (witch == null || lurker == null || !lurker.isAlive()) return;
        float fade = Math.min(1F, (effect.ms() - age) / 150F);
        Vec3 from = lurker.getPosition(partial).add(0, lurker.getBbHeight() * 0.75, 0);
        Vec3 to = witch.add(0, 2.4, 0);
        Vec3 middle = from.lerp(to, 0.5).add(0, -0.5, 0);
        long clock = System.currentTimeMillis();
        for (Vec3[] segment : new Vec3[][]{{from, middle}, {middle, to}}) {
            draw.beam(segment[0], segment[1], 0.1F, argb(0.25F * fade, FIRE));
            draw.beam(segment[0], segment[1], 0.03F, argb(0.8F * fade, BRIGHT));
        }
        for (int i = 0; i < 3; i++) {
            float along = ((clock % 900L) / 900F + i / 3F) % 1F;
            Vec3 bead = along < 0.5F ? from.lerp(middle, along * 2) : middle.lerp(to, along * 2 - 1);
            draw.billboard(bead, 0.09F, argb(0.9F * fade, PALE));
        }
        float pulse = 0.5F + 0.5F * (float) Math.sin(clock / 180.0);
        draw.ring(witch, 2.1F, 0.1F, argb((0.35F + 0.25F * pulse) * fade, BRIGHT));
        draw.ring(witch, 2.35F, 0.04F, argb(0.3F * fade, PALE));
    }

    // ---------------------------------------------------------------- flame

    private static void burst(FxDraw draw, Effect effect, long age) {
        Vec3 at = effect.fx().a();
        float radius = effect.fx().value();
        float p = Math.min(1F, age / (float) Math.max(1, effect.ms()));
        float eased = 1 - (1 - p) * (1 - p);
        float fade = age > effect.ms() ? 1 - (age - effect.ms()) / 250F : 1 - p * 0.5F;
        if (effect.fx().other() == 1) {
            // The bowl catches fire again.
            draw.billboard(at, radius * 0.5F * (1 - p) + 0.2F, argb(0.8F * fade, PALE));
            draw.faceRing(at, radius * eased * 0.6F, radius * eased * 0.6F + 0.12F, argb(0.7F * fade, BRIGHT));
            return;
        }
        draw.ring(at, radius * eased, 0.6F, argb(0.5F * fade, FIRE));
        draw.ring(at, radius * eased, 0.16F, argb(0.9F * fade, PALE));
        draw.ring(at, radius * eased * 0.6F, 0.3F, argb(0.3F * fade, BRIGHT));
        if (p < 0.4F) draw.disk(at, radius * 0.5F, argb(0.5F * (1 - p / 0.4F), PALE));
        int count = 20;
        for (int i = 0; i < count; i++)
            tongue(draw, around(at, i * Math.PI * 2 / count, radius * eased).add(0, FxDraw.LIFT, 0),
                    0.9F * fade, 0.18F, fade, age, i);
    }

    private static void steam(FxDraw draw, Effect effect, long age) {
        Vec3 at = effect.fx().a();
        int salt = salt(effect);
        float life = age / (float) Math.max(1, effect.ms());
        for (int i = 0; i < 9; i++) {
            float cycle = life * (0.7F + 0.6F * random(i, salt)) + random(i, salt + 3) * 0.25F;
            if (cycle > 1F) continue;
            double angle = random(i, salt + 5) * Math.PI * 2;
            Vec3 puff = around(at, angle, 0.2 + cycle * 0.7).add(0, cycle * 2.8, 0);
            draw.billboard(puff, 0.25F + 0.55F * cycle, argb(0.3F * (1 - cycle) * (1 - life * 0.5F), STEAM));
        }
    }

    /** Where the bowl is while she holds it up to her face for Stoke the Flame. */
    private static Vec3 raisedBowl(Vec3 witch, float yaw) {
        return witch.add(Vec3.directionFromRotation(0, yaw).scale(1.25)).add(0, 2.5, 0);
    }

    private static void stoke(FxDraw draw, Effect effect, long age, Vec3 witch, float yaw) {
        if (witch == null) return;
        Vec3 bowl = raisedBowl(witch, yaw);
        long gather = effect.ms();
        if (age < gather) {
            float progress = age / (float) gather;
            double spin = age / 170.0;
            // Three arms of embers spiral into the bowl, tightening as she breathes in.
            for (int arm = 0; arm < 3; arm++) {
                Vec3 previous = null;
                for (int step = 0; step <= 12; step++) {
                    double r = (3.4 - step * 0.26) * (1.0 - 0.35 * progress);
                    double angle = spin + arm * Math.PI * 2 / 3 + step * 0.42;
                    Vec3 point = bowl.add(Math.cos(angle) * r, (12 - step) * 0.06 - 0.3, Math.sin(angle) * r);
                    if (previous != null) {
                        float t = step / 12F;
                        draw.beam(previous, point, 0.22F - 0.14F * t, argb(0.15F + 0.5F * t, t > 0.6F ? BRIGHT : FIRE));
                    }
                    previous = point;
                }
            }
            draw.billboard(bowl.add(0, 0.3, 0), 0.4F + 0.7F * progress, argb(0.35F + 0.4F * progress, BRIGHT));
            draw.billboard(bowl.add(0, 0.3, 0), 0.2F + 0.35F * progress, argb(0.9F, PALE));
            return;
        }
        // The flame flares: a pillar of fire out of the bowl.
        float p = (age - gather) / 700F, fade = 1 - p;
        Vec3 top = bowl.add(0, 5.5 * Math.min(1F, p * 4F), 0);
        draw.beam(bowl, top, 1.1F * fade, argb(0.3F * fade, DEEP));
        draw.beam(bowl, top, 0.6F * fade, argb(0.6F * fade, FIRE));
        draw.beam(bowl, top, 0.22F * fade, argb(0.95F * fade, PALE));
        draw.billboard(bowl.add(0, 0.3, 0), 2.2F * fade, argb(0.7F * fade, PALE));
    }

    /** A lurker's embers streak into her bowl. */
    private static void devour(FxDraw draw, Effect effect, long age, Vec3 witch, float yaw) {
        if (witch == null) return;
        float progress = age / (float) Math.max(1, effect.ms());
        Vec3 from = effect.fx().a(), to = raisedBowl(witch, yaw);
        Vec3 head = arc(from, to, progress, 1.2), tail = arc(from, to, Math.max(0, progress - 0.3F), 1.2);
        draw.beam(head, tail, 0.2F, argb(0.5F, FIRE));
        draw.beam(head, tail, 0.07F, argb(0.9F, PALE));
        draw.billboard(head, 0.3F, argb(0.8F, BRIGHT));
    }
}
