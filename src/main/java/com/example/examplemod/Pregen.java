package com.example.examplemod;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

/** /pregen: 指定した半径のチャンクを、中心から外へ少しずつ生成する。 */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class Pregen {
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create(ExampleMod.MODID + "_pregen", Comparator.comparingLong(ChunkPos::toLong));
    // 同時に生成を頼む数は、重さを見ながら自動で増減する
    private static final int START_IN_FLIGHT = 4;
    private static final int MIN_IN_FLIGHT = 2;
    private static final int MAX_IN_FLIGHT = 48;
    /** 何tickごとに重さを判定するか (40tick = 約2秒)。 */
    private static final int WINDOW = 40;

    private static Job job;

    private static final class Job {
        final CommandSourceStack source;
        final ServerLevel level;
        final ChunkPos center;
        final int radius;
        final int total;
        final List<ChunkPos> pending = new ArrayList<>();
        final long startMillis = System.currentTimeMillis();
        long lastReportMillis = startMillis;
        int done;
        int inFlight = START_IN_FLIGHT;
        int windowTicks;
        long windowStartNanos;
        long tickStartNanos;
        long workNanos;
        // 中心から外へ広がる正方形の輪の上の現在位置
        int ring;
        int index;

        Job(CommandSourceStack source, ServerLevel level, ChunkPos center, int radius) {
            this.source = source;
            this.level = level;
            this.center = center;
            this.radius = radius;
            this.total = (radius * 2 + 1) * (radius * 2 + 1);
        }

        ChunkPos next() {
            if (ring > radius) return null;
            ChunkPos pos;
            if (ring == 0) {
                pos = center;
                ring = 1;
            } else {
                int side = ring * 2;
                int step = index % side;
                int dx;
                int dz;
                switch (index / side) {
                    case 0 -> { dx = -ring + step; dz = -ring; }
                    case 1 -> { dx = ring; dz = -ring + step; }
                    case 2 -> { dx = ring - step; dz = ring; }
                    default -> { dx = -ring; dz = ring - step; }
                }
                pos = new ChunkPos(center.x + dx, center.z + dz);
                if (++index == side * 4) {
                    index = 0;
                    ring++;
                }
            }
            return pos;
        }
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("pregen")
                // 1人で遊ぶときはチートがオフでも使える
                .requires(source -> source.hasPermission(2) || source.getServer().isSingleplayer())
                .then(Commands.literal("start")
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 256))
                                .executes(context -> {
                                    start(context.getSource(), IntegerArgumentType.getInteger(context, "radius"));
                                    return 1;
                                })))
                .then(Commands.literal("stop").executes(context -> {
                    if (job == null) {
                        say(context.getSource(), "事前生成は動いていません。");
                    } else {
                        say(context.getSource(), "事前生成を止めました。" + progress(job));
                        stop();
                    }
                    return 1;
                }))
                .then(Commands.literal("status").executes(context -> {
                    say(context.getSource(), job == null ? "事前生成は動いていません。" : progress(job));
                    return 1;
                })));
    }

    static void start(CommandSourceStack source, int radius) {
        if (job != null) stop();
        ChunkPos center = new ChunkPos((int) Math.floor(source.getPosition().x) >> 4,
                (int) Math.floor(source.getPosition().z) >> 4);
        job = new Job(source, source.getLevel(), center, radius);
        say(source, "事前生成を始めます: 半径" + radius + "チャンク (" + job.total + "チャンク)。"
                + "ゲームを一時停止すると生成も止まります。");
    }

    static boolean isRunning() {
        return job != null;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (job == null) return;
        if (event.phase == TickEvent.Phase.START) {
            job.tickStartNanos = System.nanoTime();
            return;
        }
        adjust(job);

        Iterator<ChunkPos> iterator = job.pending.iterator();
        while (iterator.hasNext()) {
            ChunkPos pos = iterator.next();
            if (job.level.getChunkSource().getChunkNow(pos.x, pos.z) != null) {
                job.level.getChunkSource().removeRegionTicket(TICKET, pos, 0, pos);
                iterator.remove();
                job.done++;
            }
        }
        while (job.pending.size() < job.inFlight) {
            ChunkPos pos = job.next();
            if (pos == null) break;
            job.level.getChunkSource().addRegionTicket(TICKET, pos, 0, pos);
            job.pending.add(pos);
        }

        long now = System.currentTimeMillis();
        if (job.done >= job.total) {
            say(job.source, "事前生成が終わりました。" + job.total + "チャンク、" + time((now - job.startMillis) / 1000));
            job = null;
        } else if (now - job.lastReportMillis >= 10_000) {
            job.lastReportMillis = now;
            say(job.source, progress(job));
        }
    }

    /**
     * 約2秒ごとに、tickの間隔(50msを超えると遅れている)、tick内の処理時間、メモリの空きを見て調整する。
     * 余裕があれば少しずつ増やし、重ければ大きく減らす。
     */
    private static void adjust(Job current) {
        long now = System.nanoTime();
        if (current.windowStartNanos == 0) {
            current.windowStartNanos = now;
            return;
        }
        if (current.tickStartNanos != 0) current.workNanos += now - current.tickStartNanos;
        if (++current.windowTicks < WINDOW) return;

        double interval = (now - current.windowStartNanos) / 1.0e6 / WINDOW;
        double work = current.workNanos / 1.0e6 / WINDOW;
        Runtime runtime = Runtime.getRuntime();
        double memory = (double) (runtime.totalMemory() - runtime.freeMemory()) / runtime.maxMemory();

        if (interval > 60 || work > 45 || memory > 0.92) {
            current.inFlight = Math.max(MIN_IN_FLIGHT, current.inFlight / 2);
        } else if (interval < 53 && work < 30 && memory < 0.85) {
            current.inFlight = Math.min(MAX_IN_FLIGHT, current.inFlight + 4);
        }
        current.windowStartNanos = now;
        current.workNanos = 0;
        current.windowTicks = 0;
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        if (job != null) stop();
    }

    private static void stop() {
        for (ChunkPos pos : job.pending) {
            job.level.getChunkSource().removeRegionTicket(TICKET, pos, 0, pos);
        }
        job = null;
    }

    private static String progress(Job current) {
        long elapsed = (System.currentTimeMillis() - current.startMillis) / 1000;
        String rest = current.done == 0 ? "計算中" : time(elapsed * (current.total - current.done) / current.done);
        return "事前生成 " + (100L * current.done / current.total) + "% (" + current.done + "/" + current.total
                + ") 残り約" + rest + " 同時生成数" + current.inFlight;
    }

    private static String time(long seconds) {
        return seconds >= 60 ? (seconds / 60) + "分" + (seconds % 60) + "秒" : seconds + "秒";
    }

    private static void say(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
    }
}
