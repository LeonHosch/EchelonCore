package ekuzo.echeloncore.entity;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.constant.DefaultAnimations;
import com.geckolib.util.GeckoLibUtil;
import ekuzo.crazyworldprogression.encounter.BossEncounters;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The Umbral Lich, a raid boss: a tall, gaunt hooded caster in torn black robes with one glowing violet eye and a
 * gnarled staff whose thorn cage holds a violet orb (model: art/umbral_lich.bbmodel). Its attacks are drawn by the
 * client from {@link FxPayload}s (client: UmbralLichFxRenderer), with only a few vanilla particles:
 * <ul>
 *     <li><b>Death ray:</b> marks a line on the ground through its target, then sweeps a beam along it.</li>
 *     <li><b>Meteor shower:</b> raises the staff and spins it; circles appear on the ground (many under players) and
 *     a meteor of dark energy strikes each one 1 to 2 seconds later.</li>
 *     <li><b>Grasp and slam:</b> marks a circle sector in front of it; everyone in it when it closes is pulled right
 *     in front of the lich, which slams its staff down for a shockwave around the impact.</li>
 *     <li><b>Shadow bolt:</b> between the big attacks, a quick bolt at its target.</li>
 * </ul>
 */
public class UmbralLich extends Monster implements GeoEntity {
    public static final double MAX_HEALTH = 450.0;
    private static final int IDLE = 0, BOLT = 1, LASER = 2, METEOR = 3, PULL = 4;

    // Shadow bolt
    private static final int BOLT_TICKS = 17;
    private static final double BOLT_RANGE = 24.0;
    private static final float BOLT_DAMAGE = 7.0F;
    // Death ray
    public static final int LASER_TELEGRAPH = 18;
    private static final int LASER_SWEEP = 6;
    private static final double LASER_LENGTH = 17.0;
    private static final float LASER_DAMAGE = 11.0F;
    // Meteor shower (the cast animation is 70 ticks)
    private static final int METEOR_TICKS = 70;
    public static final float METEOR_RADIUS = 2.2F;
    private static final float METEOR_DAMAGE = 10.0F;
    // Grasp and slam
    public static final int CONE_TELEGRAPH = 22;
    public static final float CONE_HALF_ANGLE = 35.0F, CONE_RADIUS = 11.0F;
    private static final int PULL_TICKS = 8;
    private static final int SLAM_IMPACT = 11;
    public static final float SHOCKWAVE_RADIUS = 7.0F;
    private static final float SLAM_DAMAGE = 12.0F;

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent bossBar = new ServerBossEvent(UUID.randomUUID(), getDisplayName(),
            BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);

    private int attack = IDLE, attackTick;
    private int laserCooldown = 40, meteorCooldown = 160, pullCooldown = 100, globalCooldown = 30;
    private Vec3 laserFrom = Vec3.ZERO, laserTo = Vec3.ZERO;
    private final Set<UUID> laserHit = new HashSet<>();
    private final List<Meteor> meteors = new ArrayList<>();
    private float coneYaw;
    private Vec3 coneApex = Vec3.ZERO;
    private final List<ServerPlayer> pulled = new ArrayList<>();

    private record Meteor(Vec3 at, long impactTick) { }

    public UmbralLich(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.xpReward = 120;
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, MAX_HEALTH)
                .add(Attributes.ATTACK_DAMAGE, 8.0)
                .add(Attributes.MOVEMENT_SPEED, 0.22)
                .add(Attributes.ARMOR, 6.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 40.0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new BossGoal());
        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.8));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 16.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        if (!BossEncounters.manages(this)) bossBar.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bossBar.removePlayer(player);
    }

    @Override
    public void remove(RemovalReason reason) {
        bossBar.removeAllPlayers();
        super.remove(reason);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (BossEncounters.manages(this)) bossBar.removeAllPlayers();
        else bossBar.setProgress(getHealth() / getMaxHealth());

        // The caster has no melee fallback. Keep it combat capable when ordinary target selection misses a player.
        if (tickCount % 10 == 0 && (getTarget() == null || !getTarget().isAlive())) {
            ServerPlayer nearest = null;
            double best = 40.0 * 40.0;
            for (ServerPlayer player : players(level, 40.0)) {
                if (!BossEncounters.mayTarget(this, player)) continue;
                double distance = distanceToSqr(player);
                if (distance < best) {
                    nearest = player;
                    best = distance;
                }
            }
            if (nearest != null) setTarget(nearest);
        }
    }

    /** Dark mist at the hem, pending meteors, cooldowns. */
    @Override
    public void aiStep() {
        super.aiStep();
        if (!(level() instanceof ServerLevel server)) return;
        if (tickCount % 6 == 0) server.sendParticles(ParticleTypes.SQUID_INK, getX(), getY() + 0.1, getZ(), 1, 0.4, 0.02, 0.4, 0.0);
        tickMeteors(server);
        if (attack == PULL) tickPull();
        if (laserCooldown > 0) laserCooldown--;
        if (meteorCooldown > 0) meteorCooldown--;
        if (pullCooldown > 0) pullCooldown--;
        if (globalCooldown > 0) globalCooldown--;
    }

    /** Where the orb on top of the staff is: held out in the right hand, above the hood. */
    public Vec3 orb() { return orb(position(), getYRot()); }

    public static Vec3 orb(Vec3 position, float yaw) {
        Vec3 right = Vec3.directionFromRotation(0, yaw + 90.0F).scale(0.66);
        Vec3 forward = Vec3.directionFromRotation(0, yaw).scale(0.2);
        return position.add(right).add(forward).add(0, 3.0, 0);
    }

    private Vec3 forward() { return Vec3.directionFromRotation(0, getYRot()); }

    /** Where the staff's tip is while the lich aims it for the death ray (the attack.laser pose). */
    public static Vec3 staffTip(Vec3 position, float yaw) {
        Vec3 right = Vec3.directionFromRotation(0, yaw + 90.0F).scale(0.45);
        Vec3 forward = Vec3.directionFromRotation(0, yaw).scale(2.5);
        return position.add(right).add(forward).add(0, 2.9, 0);
    }

    /** How high above the lich the black hole of the meteor shower opens. */
    public static final double HOLE_HEIGHT = 7.5;
    private Vec3 hole = Vec3.ZERO;

    /** The ground under a point: the first solid block below it, within 8 blocks. */
    private Vec3 ground(Vec3 at) {
        HitResult hit = level().clip(new ClipContext(at.add(0, 1.5, 0), at.add(0, -8, 0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, this));
        return hit.getType() == HitResult.Type.MISS ? at : hit.getLocation();
    }

    private List<ServerPlayer> players(ServerLevel level, double radius) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer player : level.getPlayers(p -> p.isAlive() && !p.isSpectator() && !p.isCreative()
                && p.distanceToSqr(this) <= radius * radius)) out.add(player);
        return out;
    }

    private boolean inCone(LivingEntity entity, Vec3 apex, float yaw) {
        Vec3 offset = entity.position().subtract(apex);
        double flat = Math.sqrt(offset.x * offset.x + offset.z * offset.z);
        if (flat > CONE_RADIUS || Math.abs(offset.y) > 4.0) return false;
        if (flat < 0.8) return true;
        float angle = (float) (Mth.atan2(offset.z, offset.x) * Mth.RAD_TO_DEG) - 90.0F;
        return Math.abs(Mth.wrapDegrees(angle - yaw)) <= CONE_HALF_ANGLE;
    }

    private void sound(net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        level().playSound(null, getX(), getY(), getZ(), sound, SoundSource.HOSTILE, volume, pitch);
    }

    // ---- Shadow bolt

    private void fireBolt(ServerLevel level, LivingEntity target) {
        Vec3 from = orb();
        Vec3 aim = target.getEyePosition().subtract(0, 0.3, 0);
        Vec3 direction = aim.subtract(from).normalize();
        Vec3 end = from.add(direction.scale(BOLT_RANGE));
        HitResult block = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (block.getType() != HitResult.Type.MISS) end = block.getLocation();
        sound(SoundEvents.WITHER_SHOOT, 1.0F, 1.4F);
        send(new FxPayload(FxPayload.BOLT, getId(), 0, end, Vec3.ZERO, 0, 8));
        if (target.getBoundingBox().inflate(0.4).clip(from, end).isPresent()
                && target.hurtServer(level, damageSources().indirectMagic(this, this), BOLT_DAMAGE))
            target.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 0), this);
    }

    // ---- Death ray

    private void startLaser(LivingEntity target) {
        Vec3 to = target.position().subtract(position());
        Vec3 direction = new Vec3(to.x, 0, to.z).normalize();
        if (direction.lengthSqr() < 1.0E-4) direction = forward();
        laserFrom = ground(position().add(direction.scale(1.5)));
        laserTo = ground(position().add(direction.scale(1.5 + LASER_LENGTH)));
        laserTo = new Vec3(laserTo.x, laserFrom.y, laserTo.z);
        laserHit.clear();
        triggerAnim("abilities", "laser");
        sound(SoundEvents.BEACON_ACTIVATE, 1.4F, 0.6F);
        send(new FxPayload(FxPayload.LASER, getId(), 0, laserFrom, laserTo, 0, LASER_TELEGRAPH));
    }

    private void tickLaser(ServerLevel level) {
        if (attackTick == LASER_TELEGRAPH) sound(SoundEvents.WARDEN_SONIC_BOOM, 1.4F, 1.5F);
        if (attackTick >= LASER_TELEGRAPH && attackTick <= LASER_TELEGRAPH + LASER_SWEEP) {
            double progress = Math.min(1.0, (attackTick - LASER_TELEGRAPH + 1) / (double) LASER_SWEEP);
            Vec3 a = laserFrom.add(0, 0.9, 0);
            Vec3 b = a.add(laserTo.subtract(laserFrom).scale(progress));
            for (ServerPlayer player : players(level, LASER_LENGTH + 4)) {
                if (laserHit.contains(player.getUUID())) continue;
                if (player.getBoundingBox().inflate(0.6, 0.4, 0.6).clip(a, b).isPresent()
                        || player.getBoundingBox().inflate(0.6, 0.4, 0.6).contains(b)) {
                    laserHit.add(player.getUUID());
                    player.hurtServer(level, damageSources().indirectMagic(this, this), LASER_DAMAGE);
                }
            }
        }
        if (attackTick >= LASER_TELEGRAPH + 12) finish(40);
    }

    // ---- Meteor shower

    private void tickMeteorShower(ServerLevel level) {
        if (attackTick == 8) sound(SoundEvents.EVOKER_PREPARE_SUMMON, 1.6F, 0.6F);
        if (attackTick >= 12 && attackTick <= 56 && attackTick % 4 == 0) {
            List<ServerPlayer> near = players(level, 24);
            Vec3 at;
            if (!near.isEmpty() && getRandom().nextFloat() < 0.55F) {
                ServerPlayer target = near.get(getRandom().nextInt(near.size()));
                at = target.position().add((getRandom().nextDouble() - 0.5) * 2, 0, (getRandom().nextDouble() - 0.5) * 2);
            } else {
                double angle = getRandom().nextDouble() * Math.PI * 2, radius = 3 + getRandom().nextDouble() * 9;
                at = position().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
            }
            at = ground(at);
            int delay = 20 + getRandom().nextInt(21);
            meteors.add(new Meteor(at, level.getGameTime() + delay));
            send(new FxPayload(FxPayload.METEOR, getId(), 0, at, hole, METEOR_RADIUS, delay));
        }
        if (attackTick >= METEOR_TICKS) finish(40);
    }

    private void tickMeteors(ServerLevel level) {
        for (Iterator<Meteor> it = meteors.iterator(); it.hasNext(); ) {
            Meteor meteor = it.next();
            if (level.getGameTime() < meteor.impactTick()) continue;
            it.remove();
            level.playSound(null, meteor.at().x, meteor.at().y, meteor.at().z, SoundEvents.GENERIC_EXPLODE.value(),
                    SoundSource.HOSTILE, 0.8F, 0.6F);
            level.sendParticles(ParticleTypes.SQUID_INK, meteor.at().x, meteor.at().y + 0.3, meteor.at().z, 6, 0.6, 0.2, 0.6, 0.05);
            for (ServerPlayer player : level.getPlayers(p -> p.isAlive() && !p.isSpectator() && !p.isCreative())) {
                Vec3 offset = player.position().subtract(meteor.at());
                if (offset.x * offset.x + offset.z * offset.z > METEOR_RADIUS * METEOR_RADIUS || Math.abs(offset.y) > 3) continue;
                if (player.hurtServer(level, damageSources().indirectMagic(this, this), METEOR_DAMAGE)) {
                    Vec3 push = new Vec3(offset.x, 0, offset.z);
                    push = push.lengthSqr() < 1.0E-4 ? Vec3.ZERO : push.normalize().scale(0.5);
                    player.push(push.x, 0.35, push.z);
                    player.hurtMarked = true;
                }
            }
        }
    }

    // ---- Grasp and slam

    private void startPull(LivingEntity target) {
        Vec3 to = target.position().subtract(position());
        coneYaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
        setYRot(coneYaw);
        setYBodyRot(coneYaw);
        setYHeadRot(coneYaw);
        coneApex = ground(position());
        pulled.clear();
        triggerAnim("abilities", "pull");
        sound(SoundEvents.EVOKER_PREPARE_ATTACK, 1.4F, 0.5F);
        send(new FxPayload(FxPayload.CONE, getId(), 0, coneApex, new Vec3(CONE_HALF_ANGLE, CONE_RADIUS, 0), coneYaw,
                CONE_TELEGRAPH));
    }

    private void tickPullAttack(ServerLevel level) {
        setYRot(coneYaw);
        setYBodyRot(coneYaw);
        if (attackTick == CONE_TELEGRAPH) {
            sound(SoundEvents.ILLUSIONER_CAST_SPELL, 1.6F, 0.5F);
            Vec3 destination = coneApex.add(Vec3.directionFromRotation(0, coneYaw).scale(2.0));
            for (ServerPlayer player : players(level, CONE_RADIUS + 2)) if (inCone(player, coneApex, coneYaw)) {
                pulled.add(player);
                send(new FxPayload(FxPayload.TETHER, getId(), player.getId(), destination, Vec3.ZERO, 0, PULL_TICKS + 2));
            }
        }
        int slamStart = CONE_TELEGRAPH + PULL_TICKS;
        if (attackTick == slamStart) {
            pulled.clear();
            triggerAnim("abilities", "slam");
        }
        if (attackTick == slamStart + SLAM_IMPACT) slam(level);
        if (attackTick >= slamStart + 24) finish(40);
    }

    /** Pulled players fly to just in front of the lich (runs every tick while the pull lasts). */
    private void tickPull() {
        if (pulled.isEmpty()) return;
        Vec3 destination = coneApex.add(Vec3.directionFromRotation(0, coneYaw).scale(2.0));
        for (ServerPlayer player : pulled) {
            if (!player.isAlive() || player.level() != level()) continue;
            Vec3 to = destination.subtract(player.position());
            double distance = to.length();
            if (distance < 0.6) {
                player.setDeltaMovement(Vec3.ZERO);
            } else {
                Vec3 velocity = to.scale(Math.min(1.6, distance * 0.45) / distance);
                player.setDeltaMovement(velocity.x, Math.max(0.05, velocity.y + 0.08), velocity.z);
            }
            player.hurtMarked = true;
            player.resetFallDistance();
        }
    }

    private void slam(ServerLevel level) {
        // Where the foot of the staff hits the ground: in the right hand, a block in front of the lich.
        Vec3 center = ground(coneApex.add(Vec3.directionFromRotation(0, coneYaw).scale(1.0))
                .add(Vec3.directionFromRotation(0, coneYaw + 90.0F).scale(0.66)));
        sound(SoundEvents.GENERIC_EXPLODE.value(), 1.2F, 0.5F);
        sound(SoundEvents.WARDEN_ATTACK_IMPACT, 1.6F, 0.6F);
        send(new FxPayload(FxPayload.SHOCKWAVE, getId(), 0, center, Vec3.ZERO, SHOCKWAVE_RADIUS, 14));
        level.sendParticles(ParticleTypes.SQUID_INK, center.x, center.y + 0.2, center.z, 10, 1.0, 0.1, 1.0, 0.08);
        for (ServerPlayer player : players(level, SHOCKWAVE_RADIUS + 6)) {
            Vec3 offset = player.position().subtract(center);
            if (offset.x * offset.x + offset.z * offset.z > SHOCKWAVE_RADIUS * SHOCKWAVE_RADIUS || Math.abs(offset.y) > 3) continue;
            if (player.hurtServer(level, damageSources().mobAttack(this), SLAM_DAMAGE)) {
                Vec3 push = new Vec3(offset.x, 0, offset.z);
                push = push.lengthSqr() < 1.0E-4 ? forward().scale(0.8) : push.normalize().scale(0.8);
                player.push(push.x, 0.7, push.z);
                player.hurtMarked = true;
            }
        }
    }

    private void finish(int cooldown) {
        attack = IDLE;
        attackTick = 0;
        globalCooldown = Math.max(globalCooldown, cooldown);
    }

    private void send(FxPayload payload) {
        if (!(level() instanceof ServerLevel)) return;
        for (ServerPlayer player : PlayerLookup.tracking(this))
            if (ServerPlayNetworking.canSend(player, FxPayload.TYPE)) ServerPlayNetworking.send(player, payload);
    }

    public static void registerPayload() {
        PayloadTypeRegistry.clientboundPlay().register(FxPayload.TYPE, FxPayload.CODEC);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(DefaultAnimations.genericWalkIdleController(),
                new AnimationController<UmbralLich>("abilities", test -> PlayState.STOP)
                        .triggerableAnim("cast", RawAnimation.begin().thenPlay("attack.cast"))
                        .triggerableAnim("laser", RawAnimation.begin().thenPlay("attack.laser"))
                        .triggerableAnim("meteor", RawAnimation.begin().thenPlay("attack.meteor"))
                        .triggerableAnim("pull", RawAnimation.begin().thenPlay("attack.pull"))
                        .triggerableAnim("slam", RawAnimation.begin().thenPlay("attack.slam")));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    /** Picks an attack when it is free, plays it out tick by tick, and keeps 5 to 11 blocks from its target between. */
    private final class BossGoal extends Goal {
        BossGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override
        public boolean canUse() { return attack != IDLE || getTarget() != null && getTarget().isAlive(); }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            if (!(level() instanceof ServerLevel level)) return;
            LivingEntity target = getTarget();
            if (attack != IDLE) {
                getNavigation().stop();
                attackTick++;
                if (target != null && attack != PULL && attack != LASER) getLookControl().setLookAt(target, 30.0F, 30.0F);
                switch (attack) {
                    case BOLT -> {
                        if (attackTick >= BOLT_TICKS) {
                            if (target != null && target.isAlive()) fireBolt(level, target);
                            finish(30);
                        }
                    }
                    case LASER -> tickLaser(level);
                    case METEOR -> tickMeteorShower(level);
                    case PULL -> tickPullAttack(level);
                    default -> finish(20);
                }
                return;
            }
            if (target == null || !target.isAlive()) return;
            getLookControl().setLookAt(target, 30.0F, 30.0F);
            double distance = distanceTo(target);
            boolean sees = getSensing().hasLineOfSight(target);
            if (distance > 11.0 || !sees) getNavigation().moveTo(target, 1.0);
            else if (distance < 5.0) {
                Vec3 away = position().subtract(target.position()).normalize().scale(4.0).add(position());
                getNavigation().moveTo(away.x, away.y, away.z, 1.1);
            } else getNavigation().stop();
            if (globalCooldown > 0 || !sees) return;
            attackTick = 0;
            float yaw = (float) (Mth.atan2(target.getZ() - getZ(), target.getX() - getX()) * Mth.RAD_TO_DEG) - 90.0F;
            boolean coneHasPlayers = players(level, CONE_RADIUS).stream().anyMatch(p -> inCone(p, position(), yaw));
            if (pullCooldown <= 0 && coneHasPlayers && distance <= CONE_RADIUS) {
                attack = PULL;
                pullCooldown = 280;
                startPull(target);
            } else if (meteorCooldown <= 0) {
                attack = METEOR;
                meteorCooldown = 360;
                triggerAnim("abilities", "meteor");
                hole = position().add(0, HOLE_HEIGHT, 0);
                send(new FxPayload(FxPayload.BLACK_HOLE, getId(), 0, hole, Vec3.ZERO, 0, METEOR_TICKS));
            } else if (laserCooldown <= 0 && distance <= LASER_LENGTH) {
                attack = LASER;
                laserCooldown = 110;
                startLaser(target);
            } else if (distance <= BOLT_RANGE - 2) {
                attack = BOLT;
                triggerAnim("abilities", "cast");
                sound(SoundEvents.EVOKER_PREPARE_ATTACK, 1.0F, 0.8F);
            }
        }
    }

    /**
     * One attack effect for the client to draw: kind, the lich's entity ID, another entity (the pulled player of a
     * tether), two points, a number (meteor radius, cone yaw, shockwave radius) and how many ticks its warning or
     * spread takes.
     */
    public record FxPayload(int kind, int entityId, int other, Vec3 a, Vec3 b, float value, int ticks)
            implements CustomPacketPayload {
        /** a = beam end. */
        public static final int BOLT = 0;
        /** a = line start on the ground, b = line end; ticks = warning before the beam. */
        public static final int LASER = 1;
        /** a = impact point on the ground, b = the black hole it is shot from, value = radius; ticks = until it lands. */
        public static final int METEOR = 2;
        /** a = apex on the ground, b = (half angle, radius, 0), value = yaw; ticks = warning before the grasp. */
        public static final int CONE = 3;
        /** other = pulled player, a = where they are pulled to; ticks = how long the tether shows. */
        public static final int TETHER = 4;
        /** a = center on the ground, value = radius; ticks = how long the wave takes to spread. */
        public static final int SHOCKWAVE = 5;
        /** a = center of the black hole above the lich during the meteor shower; ticks = how long it stays open. */
        public static final int BLACK_HOLE = 6;

        public static final Type<FxPayload> TYPE = new Type<>(ekuzo.echeloncore.EchelonCore.id("umbral_lich_fx"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FxPayload> CODEC = StreamCodec.of((buf, payload) -> {
            buf.writeVarInt(payload.kind());
            buf.writeVarInt(payload.entityId());
            buf.writeVarInt(payload.other());
            writeVec(buf, payload.a());
            writeVec(buf, payload.b());
            buf.writeFloat(payload.value());
            buf.writeVarInt(payload.ticks());
        }, buf -> new FxPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), readVec(buf), readVec(buf),
                buf.readFloat(), buf.readVarInt()));

        private static void writeVec(RegistryFriendlyByteBuf buf, Vec3 vec) {
            buf.writeDouble(vec.x);
            buf.writeDouble(vec.y);
            buf.writeDouble(vec.z);
        }

        private static Vec3 readVec(RegistryFriendlyByteBuf buf) {
            return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        }

        @Override
        public Type<FxPayload> type() { return TYPE; }
    }
}
