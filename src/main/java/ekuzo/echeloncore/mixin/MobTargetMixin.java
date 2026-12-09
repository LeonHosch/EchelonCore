package ekuzo.echeloncore.mixin;

import ekuzo.echeloncore.encounter.BossEncounters;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Encounter bosses and their adds refuse targets outside the arena the moment they are chosen. */
@Mixin(Mob.class)
public abstract class MobTargetMixin {
    @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
    private void echeloncore$arenaTargetsOnly(LivingEntity target, CallbackInfo ci) {
        if (target != null && BossEncounters.blocksTarget((Mob) (Object) this, target)) ci.cancel();
    }
}
