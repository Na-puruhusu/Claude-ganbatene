package com.example.examplemod;

import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.concurrent.atomic.AtomicLong;

/** サーバー側の軽量化。設定は config/examplemod-common.toml。/lighten で効き具合を見られる。 */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class Lighten {
    private static final Logger LOGGER = LogUtils.getLogger();

    static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.BooleanValue STOP_RANDOM_TICKS;
    private static final ForgeConfigSpec.DoubleValue GOAT_RABBIT_KEEP;
    private static final ForgeConfigSpec.IntValue FAR_DISTANCE;
    private static final ForgeConfigSpec.IntValue FAR_INTERVAL;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("lighten");
        STOP_RANDOM_TICKS = builder.comment("ワールド開始時にランダムティックを止める(作物や木が育たない)")
                .define("stopRandomTicks", true);
        GOAT_RABBIT_KEEP = builder.comment("ヤギとウサギの自然な湧きを残す割合(1.0で元のまま)")
                .defineInRange("goatRabbitKeep", 0.1, 0.0, 1.0);
        FAR_DISTANCE = builder.comment("この距離(ブロック)より遠い生き物は、ときどきだけ動かす")
                .defineInRange("farDistance", 96, 32, 1024);
        FAR_INTERVAL = builder.comment("遠い生き物を何ティックに1回動かすか(1で元のまま)")
                .defineInRange("farInterval", 10, 1, 100);
        builder.pop();
        SPEC = builder.build();
    }

    /** 照準の先とみなす角度(片側6度)の余弦。 */
    private static final double AIM_COS = Math.cos(Math.toRadians(6));

    private static final AtomicLong DENIED = new AtomicLong();
    private static final AtomicLong SKIPPED = new AtomicLong();

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        DENIED.set(0);
        SKIPPED.set(0);
        if (!STOP_RANDOM_TICKS.get()) return;
        var server = event.getServer();
        server.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, server);
        LOGGER.info("軽量化: ランダムティックを止めました");
    }

    /** 湧く場所の判定。生成直後の群れ(CHUNK_GENERATION)は別スレッドから呼ばれる。 */
    @SubscribeEvent
    public static void onSpawnCheck(MobSpawnEvent.PositionCheck event) {
        MobSpawnType type = event.getSpawnType();
        if (type != MobSpawnType.NATURAL && type != MobSpawnType.CHUNK_GENERATION) return;
        Mob mob = event.getEntity();
        if (mob.getType() != EntityType.GOAT && mob.getType() != EntityType.RABBIT) return;
        if (mob.getRandom().nextDouble() < GOAT_RABBIT_KEEP.get()) return;
        event.setResult(Event.Result.DENY);
        DENIED.incrementAndGet();
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        int interval = FAR_INTERVAL.get();
        if (interval <= 1 || !(entity instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) return;
        if ((mob.tickCount + mob.getId()) % interval == 0) return;
        if (busy(mob) || watched(level, mob)) return;
        event.setCanceled(true);
        SKIPPED.incrementAndGet();
    }

    /** 止めると困る状態。被弾後の無敵時間は動かさないと減らず、次の弾が当たらなくなる。 */
    private static boolean busy(Mob mob) {
        return mob.hurtTime > 0 || mob.invulnerableTime > 0 || mob.deathTime > 0 || mob.getHealth() <= 0
                || mob.getTarget() != null || mob.getLastHurtByMob() != null || mob.isOnFire()
                || !mob.onGround() || mob.isPassenger() || mob.isVehicle() || mob.isLeashed()
                || mob instanceof AbstractVillager
                || !BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getNamespace().equals("minecraft");
    }

    /** どれかのプレイヤーの近くにいるか、照準の先にいる。 */
    private static boolean watched(ServerLevel level, Mob mob) {
        double far = FAR_DISTANCE.get();
        for (Player player : level.players()) {
            double dx = mob.getX() - player.getX();
            double dz = mob.getZ() - player.getZ();
            if (dx * dx + dz * dz < far * far) return true;
            Vec3 toMob = mob.getBoundingBox().getCenter().subtract(player.getEyePosition());
            if (toMob.normalize().dot(player.getLookAngle()) > AIM_COS) return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("lighten").executes(context -> {
            context.getSource().sendSuccess(() -> Component.literal(summary()), false);
            return 1;
        }));
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LOGGER.info(summary());
    }

    private static String summary() {
        return "軽量化: ヤギ・ウサギの湧きを" + DENIED.get() + "回取り消し、遠い生き物の処理を"
                + SKIPPED.get() + "回省きました";
    }
}
