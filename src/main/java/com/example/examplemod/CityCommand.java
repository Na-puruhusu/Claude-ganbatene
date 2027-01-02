package com.example.examplemod;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** /city: 一番近いビル街の場所を表示する。 */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class CityCommand {
    /** 周りに何マスまで探すか。 */
    private static final int SEARCH = 3;

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("city")
                .requires(source -> source.hasPermission(2))
                .executes(context -> locate(context.getSource())));
    }

    static CityPlan.City nearest(ServerLevel level, int x, int z) {
        return nearest(level, x, z, false);
    }

    static CityPlan.City nearest(ServerLevel level, int x, int z, boolean ruinedOnly) {
        if (CityPlan.generatorOf(level) == null) return null;
        CityPlan plan = CityPlan.of(level.getChunkSource().randomState());
        int cx = Math.floorDiv(x, CityPlan.CELL);
        int cz = Math.floorDiv(z, CityPlan.CELL);
        CityPlan.City best = null;
        double distance = Double.MAX_VALUE;
        for (int dx = -SEARCH; dx <= SEARCH; dx++) {
            for (int dz = -SEARCH; dz <= SEARCH; dz++) {
                CityPlan.City city = plan.cell(level, cx + dx, cz + dz);
                if (city == null || ruinedOnly && !city.ruined()) continue;
                double d = Math.hypot(city.x() - x, city.z() - z);
                if (d < distance) {
                    best = city;
                    distance = d;
                }
            }
        }
        return best;
    }

    private static int locate(CommandSourceStack source) {
        CityPlan.City city = nearest(source.getLevel(),
                (int) source.getPosition().x, (int) source.getPosition().z);
        if (city == null) {
            source.sendFailure(Component.literal("近くにビル街が見つかりません"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("一番近いビル街: " + city.x() + " " + (city.base() + 1) + " " + city.z()
                + (city.ruined() ? " (壊れた街)" : " (きれいな街)")), false);
        return 1;
    }
}
