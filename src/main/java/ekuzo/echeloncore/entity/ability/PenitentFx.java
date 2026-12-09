package ekuzo.echeloncore.entity.ability;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * One Hollowed Penitent effect for the client to draw (client: PenitentFxRenderer) instead of vanilla particles: kind,
 * the caster's entity ID, another entity, two points, a number and a duration in ticks. Abilities send them with
 * {@link #send}; every player tracking the caster receives them.
 */
public record PenitentFx(int kind, int entityId, int other, Vec3 a, Vec3 b, float value, int ticks)
        implements CustomPacketPayload {
    /** Claw swipe: value = yaw, other = 1 for the first rake, 2 for the heavier backhand; ticks = how long it shows. */
    public static final int REND = 0;
    /** A danger zone filling up: a = center on the ground, value = radius; ticks = until it goes off. */
    public static final int CHARGE = 1;
    /** Shockwave: a = center on the ground, value = radius; ticks = how long it spreads. */
    public static final int SHOCKWAVE = 2;
    /** Where the lunge lands: a = point on the ground, value = radius; ticks = until it lands. */
    public static final int LANDING = 3;
    /** A trail of tar behind the caster for ticks (the lunge's flight). */
    public static final int TRAIL = 4;
    /** The grasp reaching out: a = caster's feet, b = (half angle, reach, 0), value = yaw; ticks = until it closes. */
    public static final int REACH = 5;
    /** The grasp holding someone: other = the held entity; ticks = longest hold. Ended early with {@link #END}. */
    public static final int HOLD = 6;
    /** A pool of tar: a = center on the ground, value = radius; ticks = how long it lasts. */
    public static final int POOL = 7;
    /** A burst of tar and anguish at a point: a = where, value = size; ticks = how long it shows. */
    public static final int BURST = 8;
    /** Ends the caster's running effects of kind {@code other} now (a broken grasp or wail). */
    public static final int END = 9;
    /** A slow crimson pulse around the caster for ticks (Tearless Mourning). */
    public static final int MOURN = 10;
    /** Reeling after being broken out of an ability: a ring of dim stars over its head for ticks. */
    public static final int STAGGER = 11;

    public static final Type<PenitentFx> TYPE = new Type<>(ekuzo.echeloncore.EchelonCore.id("penitent_fx"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PenitentFx> CODEC = StreamCodec.of((buf, fx) -> {
        buf.writeVarInt(fx.kind());
        buf.writeVarInt(fx.entityId());
        buf.writeVarInt(fx.other());
        writeVec(buf, fx.a());
        writeVec(buf, fx.b());
        buf.writeFloat(fx.value());
        buf.writeVarInt(fx.ticks());
    }, buf -> new PenitentFx(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), readVec(buf), readVec(buf),
            buf.readFloat(), buf.readVarInt()));

    public static PenitentFx of(int kind, Entity caster, Vec3 a, float value, int ticks) {
        return new PenitentFx(kind, caster.getId(), 0, a, Vec3.ZERO, value, ticks);
    }

    /** Sends the effect to everyone who sees the caster. */
    public static void send(Entity caster, PenitentFx fx) {
        for (ServerPlayer player : PlayerLookup.tracking(caster))
            if (ServerPlayNetworking.canSend(player, TYPE)) ServerPlayNetworking.send(player, fx);
    }

    public static void send(Entity caster, int kind, Vec3 a, float value, int ticks) {
        send(caster, of(kind, caster, a, value, ticks));
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
    }

    private static void writeVec(RegistryFriendlyByteBuf buf, Vec3 vec) {
        buf.writeDouble(vec.x);
        buf.writeDouble(vec.y);
        buf.writeDouble(vec.z);
    }

    private static Vec3 readVec(RegistryFriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    @Override
    public Type<PenitentFx> type() { return TYPE; }
}
