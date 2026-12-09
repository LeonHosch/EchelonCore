package ekuzo.echeloncore.entity;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * A Cinder Lurker: one of the small, hunched things that hide under the Brazier Witch's cloak (model:
 * art/cinder_lurker.bbmodel). It crawls out of the ground, scuttles at players and claws them. A lurker the witch
 * released guards her while it lives, and crumbles when she dies or after {@link #LIFETIME} ticks.
 */
public class CinderLurker extends Monster implements GeoEntity {
    public static final int LIFETIME = 900;
    /** How long it takes to crawl out (the misc.spawn animation). */
    private static final int SPAWN_TICKS = 16;
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("move.walk");
    private static final RawAnimation SPAWN = RawAnimation.begin().thenPlay("misc.spawn");
    private static final RawAnimation CLAW = RawAnimation.begin().thenPlay("attack.claw");
    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private UUID summoner;

    public CinderLurker(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.xpReward = 3;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 26.0)
                .add(Attributes.ATTACK_DAMAGE, 4.0)
                .add(Attributes.MOVEMENT_SPEED, 0.33)
                .add(Attributes.FOLLOW_RANGE, 32.0);
    }

    /** Lets a lurker crawl out at {@code at} for {@code owner}, already hunting {@code target}. */
    public static CinderLurker summon(ServerLevel level, Mob owner, LivingEntity target, Vec3 at) {
        CinderLurker lurker = new CinderLurker(EchelonEntities.CINDER_LURKER, level);
        lurker.summoner = owner.getUUID();
        lurker.setPos(at.x, at.y, at.z);
        lurker.setYRot(owner.getYRot());
        if (target != null) lurker.setTarget(target);
        level.addFreshEntity(lurker);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.ZOMBIE_INFECT, SoundSource.HOSTILE, 0.8F, 1.5F);
        return lurker;
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new LeapAtTargetGoal(this, 0.35F));
        this.goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.15, true));
        this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
        this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10.0F));
        this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, false));
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || !isAlive()) return;
        Entity owner = summoner == null ? null : level.getEntity(summoner);
        if (tickCount > LIFETIME || summoner != null && (owner == null || !owner.isAlive())) crumble(level);
    }

    /** Falls apart into ash, without drops: when the witch dies, devours it, or its time is up. */
    public void crumble(ServerLevel level) {
        level.sendParticles(ParticleTypes.ASH, getX(), getY() + 0.6, getZ(), 24, 0.3, 0.4, 0.3, 0.02);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.5F, 1.6F);
        discard();
    }

    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        boolean hit = super.doHurtTarget(level, target);
        if (hit) triggerAnim("claw", "claw");
        return hit;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(
                new AnimationController<CinderLurker>("main", 3, test -> test.setAndContinue(
                        tickCount <= SPAWN_TICKS ? SPAWN : test.isMoving() ? WALK : IDLE)),
                new AnimationController<CinderLurker>("claw", test -> PlayState.STOP).triggerableAnim("claw", CLAW));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return this.geoCache; }
}
