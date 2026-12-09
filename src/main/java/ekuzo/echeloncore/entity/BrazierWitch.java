package ekuzo.echeloncore.entity;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import ekuzo.echeloncore.EchelonCore;
import ekuzo.crazyworldprogression.encounter.BossEncounters;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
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
 * The Brazier Witch, a boss: a towering hag in a tattered cloak whose mane is a fan of thin clawed arms, carrying a
 * chained brazier in both hands, with small lurkers hiding under her cloak (model: art/brazier_witch.bbmodel). She
 * is slow and controls space instead of chasing. Her attacks are drawn by the client from {@link FxPayload}s
 * (client: BrazierWitchFxRenderer):
 * <ul>
 *     <li><b>Brazier Swing:</b> sweeps the bowl through a wide arc in front of her.</li>
 *     <li><b>Ember Scatter:</b> flings coals that land where their markers are and burn there for a while.</li>
 *     <li><b>Grasping Mane:</b> punishes standing next to her: after a warning ring, the mane arms seize everyone
 *     close by, hold them, and throw them away.</li>
 *     <li><b>Cinder Slam:</b> lifts the bowl overhead and slams it down; a ring of fire runs outwards along the
 *     ground and must be jumped. She is spent afterwards and takes more damage.</li>
 *     <li><b>Release the Lurkers:</b> Cinder Lurkers crawl out from under the cloak. While one lives she takes far
 *     less damage.</li>
 *     <li><b>Stoke the Flame</b> (once, below half health): devours her lurkers to heal and burns hotter from then
 *     on: more coals, a burning trail on the swing, a second ring on the slam.</li>
 *     <li><b>Smother</b> (below a quarter): hides the flame, darkens the fight, rushes someone and slams.</li>
 * </ul>
 * Water douses the brazier (a splash water bottle, rain, standing in water): for a few seconds she has no fire
 * attacks left and her burning ground goes out.
 */
public class BrazierWitch extends Monster implements GeoEntity {
    public static final double MAX_HEALTH = 520.0;
    private static final int IDLE = 0, SWING = 1, SCATTER = 2, GRASP = 3, SLAM = 4, SUMMON = 5, STOKE = 6, SMOTHER = 7;

    /** The flame in the bowl, synced for the animation: burning, stoked, or out. */
    public static final int LIT = 0, STOKED = 1, OUT = 2;
    private static final EntityDataAccessor<Integer> FLAME = SynchedEntityData.defineId(BrazierWitch.class, EntityDataSerializers.INT);
    /** Whether the lurkers under her cloak are out fighting (their figures on the model hide meanwhile). */
    private static final EntityDataAccessor<Boolean> LURKERS_OUT = SynchedEntityData.defineId(BrazierWitch.class, EntityDataSerializers.BOOLEAN);

    // Brazier Swing (animation: 25 ticks)
    private static final int SWING_TICKS = 25, SWING_HIT = 12;
    public static final float SWING_RADIUS = 5.2F, SWING_HALF_ANGLE = 70.0F;
    private static final float SWING_DAMAGE = 9.0F;
    // Ember Scatter (animation: 30 ticks)
    private static final int SCATTER_TICKS = 30, SCATTER_RELEASE = 15;
    public static final float PATCH_RADIUS = 1.7F;
    private static final float PATCH_DAMAGE = 3.0F, COAL_DAMAGE = 6.0F;
    private static final int PATCH_TICKS = 100;
    // Grasping Mane (animation: 44 ticks)
    private static final int GRASP_TICKS = 44, GRASP_SEIZE = 16, GRASP_THROW = 40;
    public static final float GRASP_RADIUS = 5.5F;
    private static final float GRASP_DAMAGE = 5.0F;
    // Cinder Slam (animation: 88 ticks)
    private static final int SLAM_TICKS = 88, SLAM_IMPACT = 26, SLAM_SPENT_UNTIL = 76;
    public static final float SLAM_RADIUS = 3.2F, WAVE_RADIUS = 14.0F;
    private static final double WAVE_SPEED = 0.5;
    private static final float SLAM_DAMAGE = 14.0F, WAVE_DAMAGE = 9.0F, SPENT_DAMAGE_TAKEN = 1.5F;
    // Release the Lurkers (animation: 40 ticks)
    private static final int SUMMON_TICKS = 40, SUMMON_SPAWN = 24;
    private static final float GUARDED_DAMAGE_TAKEN = 0.4F;
    // Stoke the Flame (animation: 60 ticks)
    private static final int STOKE_TICKS = 60, STOKE_FLARE = 40;
    private static final float STOKE_HEALTH = 0.5F, STOKE_HEAL = 0.04F;
    // Smother (animation: 50 ticks)
    private static final int SMOTHER_TICKS = 50, SMOTHER_DARK = 12, PROWL_TICKS = 70;
    private static final float SMOTHER_HEALTH = 0.25F;
    // Dousing
    private static final int DOUSED_TICKS = 160, DOUSE_IMMUNITY = 560;

    private static final int DEATH_TICKS = 60;
    private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation WALK_ANIM = RawAnimation.begin().thenLoop("move.walk");
    private static final RawAnimation DEATH_ANIM = RawAnimation.begin().thenPlayAndHold("misc.death");
    private static final RawAnimation[] FLAMES = {
            RawAnimation.begin().thenLoop("misc.flame"),
            RawAnimation.begin().thenLoop("misc.flame_stoked"),
            RawAnimation.begin().thenLoop("misc.flame_out"),
    };
    private static final RawAnimation LURKERS_IN_ANIM = RawAnimation.begin().thenLoop("misc.lurkers_in");
    private static final RawAnimation LURKERS_OUT_ANIM = RawAnimation.begin().thenLoop("misc.lurkers_out");

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent bossBar = new ServerBossEvent(UUID.randomUUID(), getDisplayName(),
            BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_10);

    private int attack = IDLE, attackTick;
    private int swingCooldown, scatterCooldown = 60, graspCooldown = 80, slamCooldown = 140, summonCooldown = 200,
            smotherCooldown, globalCooldown = 30;
    /** How long somebody has been standing right next to her; the Grasping Mane answers it. */
    private int closeTicks;
    private boolean stoked;
    private int dousedTicks, douseImmunity, prowlTicks;
    private float attackYaw;
    private Vec3 slamCenter = Vec3.ZERO;
    private final List<Coal> coals = new ArrayList<>();
    private final List<Patch> patches = new ArrayList<>();
    private final List<Wave> waves = new ArrayList<>();
    private final List<ServerPlayer> held = new ArrayList<>();
    private final List<UUID> lurkers = new ArrayList<>();

    private record Coal(Vec3 at, long landTick) { }
    private record Patch(Vec3 at, long endTick) { }
    private record Wave(Vec3 center, long startTick, Set<UUID> hit) { }

    public BrazierWitch(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.xpReward = 150;
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, MAX_HEALTH)
                .add(Attributes.ATTACK_DAMAGE, 9.0)
                .add(Attributes.MOVEMENT_SPEED, 0.17)
                .add(Attributes.ARMOR, 6.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 40.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(FLAME, LIT);
        builder.define(LURKERS_OUT, false);
    }

    public int flame() { return this.entityData.get(FLAME); }

    public boolean lurkersOut() { return this.entityData.get(LURKERS_OUT); }

    private boolean doused() { return dousedTicks > 0; }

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
    public boolean causeFallDamage(double fallDistance, float multiplier, DamageSource source) { return false; }

    /** Water is what puts her brazier out, see {@link #hurtServer}. */
    @Override
    public boolean isSensitiveToWater() { return true; }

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
        if (level() instanceof ServerLevel level) dismissLurkers(level);
        super.remove(reason);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (BossEncounters.manages(this)) bossBar.removeAllPlayers();
        else bossBar.setProgress(getHealth() / getMaxHealth());

        // She has no ordinary melee goal. Keep her combat capable when target selection misses a player.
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

    /** Things that run next to her attacks: flying coals, burning ground, fire rings, held players, the lurkers. */
    @Override
    public void aiStep() {
        super.aiStep();
        if (!(level() instanceof ServerLevel level) || !isAlive()) return;
        tickCoals(level);
        tickPatches(level);
        tickWaves(level);
        tickHeld();
        tickLurkers(level);
        tickDousing(level);
        boolean close = false;
        for (ServerPlayer player : players(level, 4.5)) if (BossEncounters.mayTarget(this, player)) close = true;
        closeTicks = close ? closeTicks + 1 : Math.max(0, closeTicks - 2);
        if (swingCooldown > 0) swingCooldown--;
        if (scatterCooldown > 0) scatterCooldown--;
        if (graspCooldown > 0) graspCooldown--;
        if (slamCooldown > 0) slamCooldown--;
        if (summonCooldown > 0) summonCooldown--;
        if (smotherCooldown > 0) smotherCooldown--;
        if (globalCooldown > 0) globalCooldown--;
        if (douseImmunity > 0) douseImmunity--;
    }

    // ---------------------------------------------------------------- where things are

    private Vec3 forward() { return Vec3.directionFromRotation(0, getYRot()); }

    /** The bowl of the brazier, hanging from her hands in front of her. */
    public static Vec3 bowl(Vec3 position, float yaw) {
        return position.add(Vec3.directionFromRotation(0, yaw).scale(1.0)).add(0, 0.85, 0);
    }

    public Vec3 bowl() { return bowl(position(), getYRot()); }

    /** The middle of her mane, where the thin arms grow from. */
    public static Vec3 mane(Vec3 position) { return position.add(0, 3.15, 0); }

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

    private static double flatDistance(Vec3 a, Vec3 b) {
        double x = a.x - b.x, z = a.z - b.z;
        return Math.sqrt(x * x + z * z);
    }

    private float yawTo(Vec3 point) {
        return (float) (Mth.atan2(point.z - getZ(), point.x - getX()) * Mth.RAD_TO_DEG) - 90.0F;
    }

    private void face(float yaw) {
        setYRot(yaw);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
    }

    private void sound(SoundEvent sound, float volume, float pitch) {
        level().playSound(null, getX(), getY(), getZ(), sound, SoundSource.HOSTILE, volume, pitch);
    }

    private void burn(ServerLevel level, ServerPlayer player, float damage, int seconds) {
        if (player.hurtServer(level, damageSources().onFire(), damage) && seconds > 0) player.igniteForSeconds(seconds);
    }

    private int cooldown(int ticks) { return stoked ? ticks * 3 / 4 : ticks; }

    // ---------------------------------------------------------------- Brazier Swing

    private void startSwing(LivingEntity target) {
        attackYaw = yawTo(target.position());
        face(attackYaw);
        triggerAnim("abilities", "swing");
        sound(SoundEvents.CHAIN_PLACE, 1.6F, 0.6F);
        send(new FxPayload(FxPayload.SWING, getId(), doused() ? 1 : 0, ground(position()),
                new Vec3(SWING_HALF_ANGLE, SWING_RADIUS, 0), attackYaw, SWING_HIT));
    }

    private void tickSwing(ServerLevel level) {
        face(attackYaw);
        if (attackTick == SWING_HIT) {
            sound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.6F, 0.6F);
            if (!doused()) sound(SoundEvents.BLAZE_SHOOT, 1.0F, 0.7F);
            for (ServerPlayer player : players(level, SWING_RADIUS + 1)) {
                if (!inSector(player.position(), position(), attackYaw, SWING_HALF_ANGLE, SWING_RADIUS)) continue;
                if (!player.hurtServer(level, damageSources().mobAttack(this), SWING_DAMAGE)) continue;
                Vec3 push = player.position().subtract(position()).multiply(1, 0, 1);
                push = push.lengthSqr() < 1.0E-4 ? forward() : push.normalize();
                player.push(push.x * 0.9, 0.4, push.z * 0.9);
                player.hurtMarked = true;
                if (!doused()) player.igniteForSeconds(3);
            }
            // Stoked: the arc keeps burning where the bowl passed.
            if (stoked && !doused()) for (int i = -2; i <= 2; i++) {
                Vec3 at = ground(position().add(Vec3.directionFromRotation(0, attackYaw + i * 28.0F).scale(SWING_RADIUS - 1.3)));
                addPatch(level, at, 60, 0);
            }
        }
        if (attackTick >= SWING_TICKS) finish(cooldown(24));
    }

    private static boolean inSector(Vec3 point, Vec3 apex, float yaw, float half, float radius) {
        Vec3 offset = point.subtract(apex);
        double flat = Math.sqrt(offset.x * offset.x + offset.z * offset.z);
        if (flat > radius || Math.abs(offset.y) > 4.0) return false;
        if (flat < 1.2) return true;
        float angle = (float) (Mth.atan2(offset.z, offset.x) * Mth.RAD_TO_DEG) - 90.0F;
        return Math.abs(Mth.wrapDegrees(angle - yaw)) <= half;
    }

    // ---------------------------------------------------------------- Ember Scatter

    private void tickScatter(ServerLevel level, LivingEntity target) {
        if (attackTick == 1) sound(SoundEvents.FIRECHARGE_USE, 1.2F, 0.6F);
        if (attackTick == SCATTER_RELEASE) {
            sound(SoundEvents.BLAZE_SHOOT, 1.6F, 0.8F);
            Vec3 aim = target != null && target.isAlive() ? target.position() : position().add(forward().scale(8));
            int count = stoked ? 8 : 5;
            List<ServerPlayer> near = players(level, 22);
            for (int i = 0; i < count; i++) {
                Vec3 at;
                // The first coal is aimed, a few go for other players, the rest fall around the aim.
                if (i == 0) at = aim;
                else if (i <= 2 && near.size() > 1) at = near.get(getRandom().nextInt(near.size())).position();
                else {
                    double angle = getRandom().nextDouble() * Math.PI * 2, radius = 2.5 + getRandom().nextDouble() * 5.0;
                    at = aim.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
                }
                at = ground(at.add((getRandom().nextDouble() - 0.5) * 1.2, 0, (getRandom().nextDouble() - 0.5) * 1.2));
                int flight = 18 + getRandom().nextInt(10);
                coals.add(new Coal(at, level.getGameTime() + flight));
                send(new FxPayload(FxPayload.COAL, getId(), 0, at, Vec3.ZERO, PATCH_RADIUS, flight));
            }
        }
        if (attackTick >= SCATTER_TICKS) finish(cooldown(30));
    }

    private void tickCoals(ServerLevel level) {
        for (Iterator<Coal> it = coals.iterator(); it.hasNext(); ) {
            Coal coal = it.next();
            if (level.getGameTime() < coal.landTick()) continue;
            it.remove();
            if (doused()) continue;
            level.playSound(null, coal.at().x, coal.at().y, coal.at().z, SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 0.8F, 0.7F);
            for (ServerPlayer player : players(level, 40))
                if (flatDistance(player.position(), coal.at()) <= PATCH_RADIUS && Math.abs(player.getY() - coal.at().y) < 2.5)
                    burn(level, player, COAL_DAMAGE, 4);
            addPatch(level, coal.at(), stoked ? PATCH_TICKS + 40 : PATCH_TICKS, 1);
        }
    }

    /** Burning ground at a point; {@code landed} = 1 lets the client flash the impact of a coal. */
    private void addPatch(ServerLevel level, Vec3 at, int ticks, int landed) {
        patches.add(new Patch(at, level.getGameTime() + ticks));
        send(new FxPayload(FxPayload.PATCH, getId(), landed, at, Vec3.ZERO, PATCH_RADIUS, ticks));
    }

    private void tickPatches(ServerLevel level) {
        patches.removeIf(patch -> level.getGameTime() >= patch.endTick());
        if (patches.isEmpty() || tickCount % 10 != 0) return;
        for (ServerPlayer player : players(level, 48)) for (Patch patch : patches) {
            if (flatDistance(player.position(), patch.at()) > PATCH_RADIUS || Math.abs(player.getY() - patch.at().y) > 2.0) continue;
            burn(level, player, PATCH_DAMAGE, 3);
            break;
        }
    }

    // ---------------------------------------------------------------- Grasping Mane

    private void tickGrasp(ServerLevel level) {
        if (attackTick == 1) {
            sound(SoundEvents.WITCH_AMBIENT, 1.8F, 0.5F);
            send(new FxPayload(FxPayload.GRASP, getId(), 0, ground(position()), Vec3.ZERO, GRASP_RADIUS, GRASP_SEIZE));
        }
        if (attackTick == GRASP_SEIZE) {
            sound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 0.4F);
            held.clear();
            for (ServerPlayer player : players(level, GRASP_RADIUS + 1)) {
                if (flatDistance(player.position(), position()) > GRASP_RADIUS || Math.abs(player.getY() - getY()) > 4.0) continue;
                player.hurtServer(level, damageSources().mobAttack(this), GRASP_DAMAGE);
                held.add(player);
                send(new FxPayload(FxPayload.TETHER, getId(), player.getId(), Vec3.ZERO, Vec3.ZERO, 0, GRASP_THROW - GRASP_SEIZE));
            }
            if (!held.isEmpty()) sound(SoundEvents.WITCH_CELEBRATE, 1.8F, 0.5F);
        }
        if (attackTick == GRASP_THROW) {
            for (ServerPlayer player : held) {
                if (!player.isAlive() || player.level() != level()) continue;
                Vec3 away = player.position().subtract(position()).multiply(1, 0, 1);
                away = away.lengthSqr() < 1.0E-4 ? forward() : away.normalize();
                player.setDeltaMovement(away.x * 1.3, 0.55, away.z * 1.3);
                player.hurtMarked = true;
            }
            held.clear();
        }
        if (attackTick >= GRASP_TICKS) {
            closeTicks = 0;
            finish(cooldown(30));
        }
    }

    /** Held players hang in the arms, 2.6 blocks out from her and a little off the ground. */
    private void tickHeld() {
        if (held.isEmpty()) return;
        if (attack != GRASP) {
            held.clear();
            return;
        }
        for (ServerPlayer player : held) {
            if (!player.isAlive() || player.level() != level()) continue;
            Vec3 out = player.position().subtract(position()).multiply(1, 0, 1);
            out = out.lengthSqr() < 1.0E-4 ? forward() : out.normalize();
            Vec3 to = position().add(out.scale(2.6)).add(0, 0.9, 0).subtract(player.position());
            double distance = to.length();
            player.setDeltaMovement(distance < 0.3 ? Vec3.ZERO : to.scale(Math.min(0.9, distance * 0.4) / distance));
            player.hurtMarked = true;
            player.resetFallDistance();
        }
    }

    // ---------------------------------------------------------------- Cinder Slam

    private void startSlam(LivingEntity target) {
        if (target != null) attackYaw = yawTo(target.position());
        face(attackYaw);
        slamCenter = ground(position().add(Vec3.directionFromRotation(0, attackYaw).scale(1.3)));
        triggerAnim("abilities", "slam");
        sound(SoundEvents.CHAIN_BREAK, 1.8F, 0.5F);
        sound(SoundEvents.BLAZE_AMBIENT, 1.6F, 0.5F);
        send(new FxPayload(FxPayload.SLAM_WARN, getId(), 0, slamCenter, Vec3.ZERO, SLAM_RADIUS, SLAM_IMPACT));
    }

    private void tickSlam(ServerLevel level) {
        face(attackYaw);
        if (attackTick == SLAM_IMPACT) {
            sound(SoundEvents.GENERIC_EXPLODE.value(), 1.6F, 0.6F);
            sound(SoundEvents.ANVIL_LAND, 1.4F, 0.5F);
            for (ServerPlayer player : players(level, SLAM_RADIUS + 3)) {
                if (flatDistance(player.position(), slamCenter) > SLAM_RADIUS || Math.abs(player.getY() - slamCenter.y) > 3.0) continue;
                if (!player.hurtServer(level, damageSources().mobAttack(this), SLAM_DAMAGE)) continue;
                player.igniteForSeconds(4);
                player.push(0, 0.7, 0);
                player.hurtMarked = true;
            }
            startWave(level, 0);
        }
        if (stoked && attackTick == SLAM_IMPACT + 14) startWave(level, 1);
        if (attackTick == SLAM_SPENT_UNTIL) sound(SoundEvents.WITCH_AMBIENT, 1.4F, 0.6F);
        if (attackTick >= SLAM_TICKS) finish(cooldown(30));
    }

    private void startWave(ServerLevel level, int second) {
        waves.add(new Wave(slamCenter, level.getGameTime(), new HashSet<>()));
        send(new FxPayload(FxPayload.WAVE, getId(), second, slamCenter, Vec3.ZERO, WAVE_RADIUS, (int) (WAVE_RADIUS / WAVE_SPEED)));
    }

    /** The ring of fire runs along the ground: it only burns who is standing in it, a jump clears it. */
    private void tickWaves(ServerLevel level) {
        for (Iterator<Wave> it = waves.iterator(); it.hasNext(); ) {
            Wave wave = it.next();
            double radius = (level.getGameTime() - wave.startTick()) * WAVE_SPEED;
            if (radius > WAVE_RADIUS) {
                it.remove();
                continue;
            }
            for (ServerPlayer player : players(level, WAVE_RADIUS + 6)) {
                if (wave.hit().contains(player.getUUID())) continue;
                if (Math.abs(flatDistance(player.position(), wave.center()) - radius) > 0.7) continue;
                double height = player.getY() - wave.center().y;
                if (height > 0.55 || height < -2.0) continue;
                wave.hit().add(player.getUUID());
                burn(level, player, WAVE_DAMAGE, 3);
            }
        }
    }

    /** Spent after a slam: the bowl is stuck in the ground and she takes more damage. */
    private boolean spent() { return attack == SLAM && attackTick > SLAM_IMPACT && attackTick < SLAM_SPENT_UNTIL; }

    // ---------------------------------------------------------------- Release the Lurkers

    private void tickSummon(ServerLevel level, LivingEntity target) {
        if (attackTick == 1) sound(SoundEvents.WITCH_CELEBRATE, 2.0F, 0.4F);
        if (attackTick == SUMMON_SPAWN) {
            int count = stoked ? 3 : 2;
            for (int i = 0; i < count; i++) {
                float side = getYRot() + (i % 2 == 0 ? 105.0F : -105.0F) + (i >= 2 ? 180.0F : 0.0F);
                Vec3 at = ground(position().add(Vec3.directionFromRotation(0, side).scale(1.7)));
                List<ServerPlayer> near = players(level, 30);
                LivingEntity prey = near.isEmpty() ? target : near.get(getRandom().nextInt(near.size()));
                CinderLurker lurker = CinderLurker.summon(level, this, prey, at);
                lurkers.add(lurker.getUUID());
            }
            this.entityData.set(LURKERS_OUT, true);
            sound(SoundEvents.ZOMBIE_VILLAGER_CURE, 0.8F, 1.6F);
        }
        if (attackTick >= SUMMON_TICKS) finish(cooldown(30));
    }

    private List<CinderLurker> livingLurkers(ServerLevel level) {
        List<CinderLurker> out = new ArrayList<>();
        for (Iterator<UUID> it = lurkers.iterator(); it.hasNext(); ) {
            Entity entity = level.getEntity(it.next());
            if (entity instanceof CinderLurker lurker && lurker.isAlive()) out.add(lurker);
            else it.remove();
        }
        return out;
    }

    /** While a lurker lives she is guarded; a thread of embers from each lurker to her shows it. */
    private void tickLurkers(ServerLevel level) {
        if (lurkers.isEmpty()) {
            if (lurkersOut() && attack != SUMMON) this.entityData.set(LURKERS_OUT, false);
            return;
        }
        if (tickCount % 10 != 0) return;
        for (CinderLurker lurker : livingLurkers(level))
            send(new FxPayload(FxPayload.LINK, getId(), lurker.getId(), Vec3.ZERO, Vec3.ZERO, 0, 12));
    }

    private void dismissLurkers(ServerLevel level) {
        for (CinderLurker lurker : livingLurkers(level)) lurker.crumble(level);
        lurkers.clear();
    }

    // ---------------------------------------------------------------- Stoke the Flame

    private void tickStoke(ServerLevel level) {
        if (attackTick == 1) {
            sound(SoundEvents.WITCH_AMBIENT, 2.0F, 0.4F);
            sound(SoundEvents.FIRECHARGE_USE, 1.4F, 0.5F);
            send(new FxPayload(FxPayload.STOKE, getId(), 0, Vec3.ZERO, Vec3.ZERO, 0, STOKE_FLARE));
        }
        if (attackTick == STOKE_FLARE) {
            stoked = true;
            this.entityData.set(FLAME, STOKED);
            bossBar.setColor(BossEvent.BossBarColor.RED);
            // Every lurker still alive is drawn into the bowl and feeds her.
            for (CinderLurker lurker : livingLurkers(level)) {
                heal(getMaxHealth() * STOKE_HEAL);
                send(new FxPayload(FxPayload.DEVOUR, getId(), 0, lurker.position().add(0, 0.6, 0), Vec3.ZERO, 0, 10));
                lurker.crumble(level);
            }
            lurkers.clear();
            sound(SoundEvents.BLAZE_SHOOT, 2.0F, 0.5F);
            sound(SoundEvents.GENERIC_EXPLODE.value(), 1.0F, 1.2F);
            Vec3 center = ground(position());
            send(new FxPayload(FxPayload.BURST, getId(), 0, center, Vec3.ZERO, 6.5F, 12));
            for (ServerPlayer player : players(level, 6.5)) {
                Vec3 away = player.position().subtract(position()).multiply(1, 0, 1);
                away = away.lengthSqr() < 1.0E-4 ? forward() : away.normalize();
                burn(level, player, 5.0F, 3);
                player.push(away.x * 1.2, 0.45, away.z * 1.2);
                player.hurtMarked = true;
            }
        }
        if (attackTick >= STOKE_TICKS) finish(20);
    }

    // ---------------------------------------------------------------- Smother

    private void tickSmother(ServerLevel level) {
        if (attackTick == 1) sound(SoundEvents.WITCH_AMBIENT, 2.0F, 0.3F);
        if (attackTick == SMOTHER_DARK) {
            this.entityData.set(FLAME, OUT);
            sound(SoundEvents.FIRE_EXTINGUISH, 1.6F, 0.5F);
            send(new FxPayload(FxPayload.STEAM, getId(), 0, bowl(), Vec3.ZERO, 0, 30));
            for (ServerPlayer player : players(level, 28)) player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 150, 0), this);
        }
        if (attackTick >= SMOTHER_TICKS) {
            prowlTicks = PROWL_TICKS;
            finish(0);
            globalCooldown = 0;
        }
    }

    private void relight() {
        if (doused()) return;
        this.entityData.set(FLAME, stoked ? STOKED : LIT);
    }

    // ---------------------------------------------------------------- dousing

    /**
     * Water never hurts her, it puts the brazier out: a splash or lingering water bottle, rain, or standing in
     * water. A lurker guard cuts what she takes, the time after a slam raises it.
     */
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        Entity direct = source.getDirectEntity();
        boolean bottle = direct != null && amount <= 1.0F
                && BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType()).getPath().contains("potion");
        if (source.is(DamageTypes.DROWN) || bottle) {
            douse(level);
            return false;
        }
        if (spent()) amount *= SPENT_DAMAGE_TAKEN;
        if (!lurkers.isEmpty() && !livingLurkers(level).isEmpty()) amount *= GUARDED_DAMAGE_TAKEN;
        return super.hurtServer(level, source, amount);
    }

    private void douse(ServerLevel level) {
        if (douseImmunity > 0 || !isAlive() || attack == STOKE) return;
        dousedTicks = DOUSED_TICKS;
        douseImmunity = DOUSE_IMMUNITY;
        prowlTicks = 0;
        this.entityData.set(FLAME, OUT);
        sound(SoundEvents.FIRE_EXTINGUISH, 2.0F, 0.7F);
        sound(SoundEvents.WITCH_AMBIENT, 1.8F, 1.4F);
        // Her fire on the ground and in the air dies with the flame (the client drops those effects on STEAM).
        coals.clear();
        patches.clear();
        waves.clear();
        send(new FxPayload(FxPayload.STEAM, getId(), 1, bowl(), Vec3.ZERO, 0, 40));
        if (attack == SCATTER || attack == SMOTHER || attack == SLAM && attackTick < SLAM_IMPACT) finish(30);
        if (attack == IDLE) triggerAnim("abilities", "doused");
    }

    private void tickDousing(ServerLevel level) {
        if (dousedTicks <= 0) return;
        if (--dousedTicks > 0) return;
        relight();
        sound(SoundEvents.FLINTANDSTEEL_USE, 1.6F, 0.6F);
        sound(SoundEvents.BLAZE_SHOOT, 1.0F, 0.6F);
        send(new FxPayload(FxPayload.BURST, getId(), 1, bowl(), Vec3.ZERO, 2.0F, 8));
    }

    // ---------------------------------------------------------------- death

    /** She takes three seconds to die: folds into her cloak while the bowl tips over. */
    @Override
    protected void tickDeath() {
        ++this.deathTime;
        if (this.deathTime >= DEATH_TICKS && !level().isClientSide() && !isRemoved()) {
            level().broadcastEntityEvent(this, (byte) 60);
            remove(RemovalReason.KILLED);
        }
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        attack = IDLE;
        held.clear();
        coals.clear();
        patches.clear();
        waves.clear();
        this.entityData.set(FLAME, OUT);
        if (level() instanceof ServerLevel level) {
            dismissLurkers(level);
            sound(SoundEvents.FIRE_EXTINGUISH, 2.0F, 0.5F);
            sound(SoundEvents.WITCH_DEATH, 2.0F, 0.5F);
            send(new FxPayload(FxPayload.STEAM, getId(), 1, bowl(), Vec3.ZERO, 0, 50));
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

    // ---------------------------------------------------------------- animation

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(
                new AnimationController<BrazierWitch>("main", 5, test -> test.setAndContinue(
                        isDeadOrDying() ? DEATH_ANIM : test.isMoving() ? WALK_ANIM : IDLE_ANIM)),
                new AnimationController<BrazierWitch>("flame", 4, test -> test.setAndContinue(
                        FLAMES[isDeadOrDying() ? OUT : Mth.clamp(flame(), LIT, OUT)])),
                new AnimationController<BrazierWitch>("lurkers", 6, test -> test.setAndContinue(
                        lurkersOut() ? LURKERS_OUT_ANIM : LURKERS_IN_ANIM)),
                new AnimationController<BrazierWitch>("abilities", test -> PlayState.STOP)
                        .triggerableAnim("swing", RawAnimation.begin().thenPlay("attack.swing"))
                        .triggerableAnim("scatter", RawAnimation.begin().thenPlay("attack.scatter"))
                        .triggerableAnim("grasp", RawAnimation.begin().thenPlay("attack.grasp"))
                        .triggerableAnim("slam", RawAnimation.begin().thenPlay("attack.slam"))
                        .triggerableAnim("summon", RawAnimation.begin().thenPlay("attack.summon"))
                        .triggerableAnim("stoke", RawAnimation.begin().thenPlay("attack.stoke"))
                        .triggerableAnim("smother", RawAnimation.begin().thenPlay("attack.smother"))
                        .triggerableAnim("doused", RawAnimation.begin().thenPlay("misc.doused")));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    /**
     * Picks an attack when she is free and plays it out tick by tick. Between attacks she glides slowly towards
     * her target; after Smother she rushes it in the dark and slams.
     */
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
                boolean turns = attack == SCATTER || attack == SUMMON || attack == STOKE || attack == SMOTHER;
                if (target != null && turns) getLookControl().setLookAt(target, 30.0F, 30.0F);
                switch (attack) {
                    case SWING -> tickSwing(level);
                    case SCATTER -> tickScatter(level, target);
                    case GRASP -> tickGrasp(level);
                    case SLAM -> tickSlam(level);
                    case SUMMON -> tickSummon(level, target);
                    case STOKE -> tickStoke(level);
                    case SMOTHER -> tickSmother(level);
                    default -> finish(20);
                }
                return;
            }
            if (target == null || !target.isAlive()) {
                if (prowlTicks > 0) {
                    prowlTicks = 0;
                    relight();
                }
                return;
            }
            getLookControl().setLookAt(target, 30.0F, 30.0F);
            double distance = distanceTo(target);
            boolean sees = getSensing().hasLineOfSight(target);

            // After Smother: rush the target in the dark, then light up again with a slam.
            if (prowlTicks > 0) {
                prowlTicks--;
                getNavigation().moveTo(target, 2.6);
                if (distance < 5.5 || prowlTicks == 0) {
                    prowlTicks = 0;
                    relight();
                    if (!doused()) {
                        sound(SoundEvents.BLAZE_SHOOT, 1.6F, 0.5F);
                        begin(SLAM, 0);
                        slamCooldown = cooldown(260);
                        startSlam(target);
                    }
                }
                return;
            }

            if (distance > 4.0 || !sees) getNavigation().moveTo(target, 1.0);
            else getNavigation().stop();
            if (globalCooldown > 0 || !sees) return;

            float health = getHealth() / getMaxHealth();
            if (!stoked && health <= STOKE_HEALTH && !doused()) {
                begin(STOKE, 0);
                triggerAnim("abilities", "stoke");
            } else if (stoked && health <= SMOTHER_HEALTH && smotherCooldown <= 0 && !doused()) {
                begin(SMOTHER, 0);
                smotherCooldown = 700;
                triggerAnim("abilities", "smother");
            } else if (graspCooldown <= 0 && closeTicks >= 50 && distance <= GRASP_RADIUS) {
                begin(GRASP, 0);
                graspCooldown = cooldown(220);
                triggerAnim("abilities", "grasp");
            } else if (summonCooldown <= 0 && livingLurkers(level).isEmpty()) {
                begin(SUMMON, 0);
                summonCooldown = cooldown(640);
                triggerAnim("abilities", "summon");
            } else if (slamCooldown <= 0 && !doused() && distance <= 11.0) {
                begin(SLAM, 0);
                slamCooldown = cooldown(280);
                startSlam(target);
            } else if (scatterCooldown <= 0 && !doused() && distance >= 3.5 && distance <= 22.0) {
                begin(SCATTER, 0);
                scatterCooldown = cooldown(130);
                triggerAnim("abilities", "scatter");
            } else if (swingCooldown <= 0 && distance <= SWING_RADIUS) {
                begin(SWING, 0);
                swingCooldown = cooldown(40);
                startSwing(target);
            }
        }

        private void begin(int which, int tick) {
            attack = which;
            attackTick = tick;
        }
    }

    /**
     * One attack effect for the client to draw: kind, the witch's entity ID, another number (a second entity or a
     * variant), two points, a number (radius or yaw) and how many ticks its warning, flight or spread takes.
     */
    public record FxPayload(int kind, int entityId, int other, Vec3 a, Vec3 b, float value, int ticks)
            implements CustomPacketPayload {
        /** a = apex on the ground, b = (half angle, radius, 0), value = yaw, other = 1 when doused; ticks = until the hit. */
        public static final int SWING = 0;
        /** a = where the coal lands, value = radius of the fire it leaves; ticks = flight time. */
        public static final int COAL = 1;
        /** a = center on the ground, value = radius, other = 1 after a coal landed there; ticks = how long it burns. */
        public static final int PATCH = 2;
        /** a = center on the ground under her, value = radius; ticks = warning before the arms seize. */
        public static final int GRASP = 3;
        /** other = the held player; ticks = how long the arms hold. */
        public static final int TETHER = 4;
        /** a = where the bowl will land, value = radius of the direct hit; ticks = warning before the impact. */
        public static final int SLAM_WARN = 5;
        /** a = center on the ground, value = how far the ring runs, other = 1 for the second ring; ticks = how long it runs. */
        public static final int WAVE = 6;
        /** other = a living lurker guarding her; ticks = how long the thread shows (resent while it lives). */
        public static final int LINK = 7;
        /** a = center, value = radius, other = 1 for the small flare when the bowl relights; ticks = spread time. */
        public static final int BURST = 8;
        /** a = the bowl, other = 1 when the flame was doused (all her fire effects end); ticks = how long steam rises. */
        public static final int STEAM = 9;
        /** ticks = how long she breathes into the bowl before the flame flares. */
        public static final int STOKE = 10;
        /** a = a lurker being drawn into the bowl; ticks = flight time. */
        public static final int DEVOUR = 11;

        public static final Type<FxPayload> TYPE = new Type<>(EchelonCore.id("brazier_witch_fx"));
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
