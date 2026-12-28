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
    // 同時に生成を頼む数は、最初の約10秒で候補を試して決める
    private static final int[] CANDIDATES = {8, 16, 32, 48};
    /** 始めた直後は速さが安定しないので、測らずに待つ時間。 */
    private static final long WARMUP_MILLIS = 2_000;
    private static final long TRIAL_MILLIS = 2_000;
    /** 手動で指定できる上限。 */
    private static final int MAX_IN_FLIGHT = 64;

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
        int inFlight = CANDIDATES[0];
        // trial は -1 が準備中、CANDIDATES.length 以上が測定終了
        int trial = -1;
        long trialStartMillis = startMillis;
        int trialStartDone;
        int trialTicks;
        final double[] speeds = new double[CANDIDATES.length];
        final boolean[] heavy = new boolean[CANDIDATES.length];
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
                .then(Commands.literal("speed")
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, MAX_IN_FLIGHT))
                                .executes(context -> {
                                    speed(context.getSource(), IntegerArgumentType.getInteger(context, "count"));
                                    return 1;
                                })))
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

    /** 同時生成数を手動で変える。測定中なら測定は打ち切る。 */
    private static void speed(CommandSourceStack source, int count) {
        if (job == null) {
            say(source, "事前生成は動いていません。開始してから指定してください。");
            return;
        }
        job.inFlight = count;
        job.trial = CANDIDATES.length;
        say(source, "同時生成数を" + count + "にしました。");
    }

    static boolean isRunning() {
        return job != null;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || job == null) return;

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
        if (job.done < job.total) benchmark(job, now);
        if (job.done >= job.total) {
            say(job.source, "事前生成が終わりました。" + job.total + "チャンク、" + time((now - job.startMillis) / 1000));
            job = null;
        } else if (now - job.lastReportMillis >= 10_000) {
            job.lastReportMillis = now;
            say(job.source, progress(job));
        }
    }

    /** 各候補を2秒ずつ試して、速くて重くなりすぎない値に固定する。 */
    private static void benchmark(Job current, long now) {
        if (current.trial >= CANDIDATES.length) return;
        current.trialTicks++;
        long elapsed = now - current.trialStartMillis;
        if (elapsed < (current.trial < 0 ? WARMUP_MILLIS : TRIAL_MILLIS)) return;

        if (current.trial >= 0) {
            Runtime runtime = Runtime.getRuntime();
            double memory = (double) (runtime.totalMemory() - runtime.freeMemory()) / runtime.maxMemory();
            current.speeds[current.trial] = (current.done - current.trialStartDone) * 1000.0 / elapsed;
            // 1刻みは通常50ミリ秒。平均60を超えるか、メモリがほぼ満杯なら重すぎる
            current.heavy[current.trial] = (double) elapsed / current.trialTicks > 60 || memory > 0.92;
        }
        current.trial++;
        current.trialStartMillis = now;
        current.trialStartDone = current.done;
        current.trialTicks = 0;
        if (current.trial < CANDIDATES.length) {
            current.inFlight = CANDIDATES[current.trial];
            return;
        }

        double best = 0;
        for (int i = 0; i < CANDIDATES.length; i++) {
            if (!current.heavy[i]) best = Math.max(best, current.speeds[i]);
        }
        // 最速の9割以上出る値の中で、いちばん小さい(軽い)もの。全部重ければ最小値
        int chosen = CANDIDATES[0];
        StringBuilder detail = new StringBuilder();
        boolean found = false;
        for (int i = 0; i < CANDIDATES.length; i++) {
            if (!found && !current.heavy[i] && current.speeds[i] >= best * 0.9) {
                chosen = CANDIDATES[i];
                found = true;
            }
            detail.append(String.format("%s%d=毎秒%.1f%s", i == 0 ? "" : ", ",
                    CANDIDATES[i], current.speeds[i], current.heavy[i] ? "(重い)" : ""));
        }
        current.inFlight = chosen;
        say(current.source, "測定結果: " + detail + " → 同時生成数" + chosen
                + "に固定します。変更は /pregen speed <数>");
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
