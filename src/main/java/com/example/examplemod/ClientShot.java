package com.example.examplemod;

import com.mojang.logging.LogUtils;
import com.seibel.distanthorizons.api.enums.config.EDhApiHorizontalQuality;
import com.seibel.distanthorizons.core.config.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.slf4j.Logger;

/** 自動検査用。環境変数 CLIENT_SHOT があるときだけ、ワールドを作って画面を撮り、終了する。 */
final class ClientShot {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean created;
    private static int ticks;
    private static int ground;
    private static volatile CityPlan.City city;

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(ClientShot::onTick);
    }

    private static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (!created && mc.screen instanceof TitleScreen) {
            created = true;
            nearDropOff();
            LOGGER.info("CLIENT_SHOT creating world");
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("shot",
                    new LevelSettings("shot", GameType.SPECTATOR, false, Difficulty.PEACEFUL, true, rules,
                            WorldDataConfiguration.DEFAULT),
                    new WorldOptions(12345L, true, false),
                    access -> access.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions());
            return;
        }
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || mc.screen != null) return;
        ticks++;
        if (ticks == 1) nearDropOff();
        MinecraftServer server = mc.getSingleplayerServer();
        if (ticks == 20) {
            mc.options.hideGui = true;
            run(server, "time set 4000");
            server.execute(() -> {
                var spawn = server.overworld().getSharedSpawnPos();
                ground = server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING,
                        spawn.getX(), spawn.getZ());
                view(server, spawn.getX(), ground, spawn.getZ(), 30, 12);
            });
        }
        // 周りの読み込みと遠景の生成を待ってから撮る
        if (ticks % 400 == 0) {
            LOGGER.info("CLIENT_SHOT ticks={} fps={} farSections={} requested={} coarse={} shader={} grassSide={}", ticks, mc.getFps(),
                    FarTerrain.GENERATED.get(), FarTerrain.REQUESTED.get(),
                    FarTerrain.GENERATED_COARSE.get(), ShaderSetup.inUse(),
                    ShaderSetup.grassSide());
        }
        if (ticks == 2400 && FarTerrain.GENERATED.get() == 0) dumpFarThreads();
        if (ticks == 4000) shot(mc, "1_near.png");
        if (ticks == 4020) view(server, mc.player.getX(), ground + 60, mc.player.getZ(), 30, 15);
        if (ticks == 4600) shot(mc, "2_high.png");
        if (ticks == 4620) view(server, mc.player.getX(), ground + 60, mc.player.getZ(), 210, 8);
        if (ticks == 5200) shot(mc, "3_back.png");
        // 同じ場所をシェーダーなしでも撮って比べる
        if (ticks == 5220) ShaderSetup.setEnabled(false);
        if (ticks == 5900) shot(mc, "4_back_off.png");
        // 葉を目の前に置いて、飾りの板が出ていないかを近くで撮る
        if (ticks == 5920) {
            run(server, "execute at @p run setblock ^ ^1 ^3 minecraft:oak_leaves[persistent=true]");
        }
        if (ticks == 6100) shot(mc, "5_leaves.png");
        // 一番近いきれいな街を上と通りから、壊れた街を通りから撮る
        if (ticks == 6140) {
            ShaderSetup.setEnabled(true);
            server.execute(() -> {
                city = CityCommand.nearest(server.overworld(), 0, 0);
                LOGGER.info("CLIENT_SHOT city {}", city);
                if (city != null) view(server, city.x(), city.base() + 75, city.z() - 110, 0, 32);
            });
        }
        if (ticks == 8000) shot(mc, "6_city.png");
        if (ticks == 8020) street(server);
        if (ticks == 8700) shot(mc, "7_street.png");
        if (ticks == 8720) server.execute(() -> {
            city = CityCommand.nearest(server.overworld(), 0, 0, true);
            LOGGER.info("CLIENT_SHOT ruined city {}", city);
            street(server);
        });
        if (ticks == 10100) shot(mc, "8_ruined.png");
        if (ticks == 10140) {
            LOGGER.info("CLIENT_SHOT done");
            mc.stop();
        }
    }

    /** 街の南北に続く道路の上に立つ。 */
    private static void street(MinecraftServer server) {
        server.execute(() -> {
            if (city == null) return;
            var level = server.overworld();
            var plan = CityPlan.of(level.getChunkSource().randomState());
            for (int x = city.x(); x < city.x() + city.half(); x++) {
                boolean road = true;
                for (int z = city.z() - 60; z < city.z() - 20 && road; z += 5) {
                    for (int side = -2; side <= 2 && road; side++) {
                        String ground = plan.column(level, city, x + side, z).ground();
                        road = ground.endsWith("_concrete") || ground.equals("moss_block");
                    }
                }
                if (road) {
                    view(server, x + 0.5, city.base() + 2, city.z() - 60, 10, -12);
                    return;
                }
            }
            view(server, city.x(), city.base() + 12, city.z() - 60, 10, 0);
        });
    }

    /** 検査では生成が遠くまで届かないので、粗い区画に切り替わる距離を近づける。 */
    private static void nearDropOff() {
        Config.Client.Advanced.Graphics.Quality.horizontalQuality
                .setWithoutFiringEvents(EDhApiHorizontalQuality.LOWEST);
    }

    /** 遠景が1つもできないときに、DH のスレッドがどこにいるかを残す。 */
    private static void dumpFarThreads() {
        Thread.getAllStackTraces().forEach((thread, stack) -> {
            if (!thread.getName().startsWith("DH-")) return;
            StringBuilder text = new StringBuilder(thread.getName()).append(' ').append(thread.getState());
            for (int i = 0; i < Math.min(8, stack.length); i++) {
                text.append(" | ").append(stack[i]);
            }
            LOGGER.info("CLIENT_SHOT thread {}", text);
        });
    }

    private static void view(MinecraftServer server, double x, double y, double z, int yaw, int pitch) {
        run(server, "tp @p " + x + " " + y + " " + z + " " + yaw + " " + pitch);
    }

    private static void run(MinecraftServer server, String command) {
        server.execute(() -> server.getCommands()
                .performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    private static void shot(Minecraft mc, String name) {
        LOGGER.info("CLIENT_SHOT {} fps={}", name, mc.getFps());
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> { });
    }

    private ClientShot() {
    }
}
