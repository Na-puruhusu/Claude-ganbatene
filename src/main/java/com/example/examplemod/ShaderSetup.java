package com.example.examplemod;

import com.mojang.logging.LogUtils;
import com.seibel.distanthorizons.api.enums.config.EDhApiGrassSideRendering;
import com.seibel.distanthorizons.core.config.Config;
import net.irisshaders.iris.Iris;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

/** 自作シェーダーを shaderpacks へ置き、最初の1回だけ有効にする。Oculus があるときだけ呼ぶ。 */
final class ShaderSetup {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PACK = "examplemod-atmosphere";
    private static boolean checked;

    static void init() {
        install();
        MinecraftForge.EVENT_BUS.addListener(ShaderSetup::onScreen);
        MinecraftForge.EVENT_BUS.addListener(ShaderSetup::onJoin);
    }

    /** jar の中のシェーダーを毎回上書きする。modを更新すればシェーダーも新しくなる。 */
    private static void install() {
        Path source = ModList.get().getModFileById(ExampleMod.MODID).getFile().findResource("shaderpack");
        Path target = FMLPaths.GAMEDIR.get().resolve("shaderpacks").resolve(PACK);
        try (Stream<Path> files = Files.walk(source)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Path out = target.resolve(source.relativize(file).toString());
                Files.createDirectories(out.getParent());
                Files.copy(file, out, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.error("シェーダーを展開できませんでした", e);
        }
    }

    /** タイトル画面が出た時点で Oculus の準備は終わっている。以後の設定はプレイヤーに任せる。 */
    private static void onScreen(ScreenEvent.Init.Post event) {
        if (checked || !(event.getScreen() instanceof TitleScreen)) return;
        checked = true;
        Path marker = FMLPaths.CONFIGDIR.get().resolve("examplemod-shader.txt");
        if (Files.exists(marker)) return;
        try {
            Iris.getIrisConfig().setShaderPackName(PACK);
            setEnabled(true);
            Files.writeString(marker, "シェーダーを一度有効にしました。このファイルを消すと次の起動でもう一度有効にします。\n");
        } catch (IOException e) {
            LOGGER.error("シェーダーを有効にできませんでした", e);
        }
    }

    /**
     * 遠景の段差の側面を土色にしない(縞模様に見えるため)。
     * 起動直後に設定すると DH の画質プリセットに上書きされるので、ワールドに入るときに設定する。
     * 通常の set() は遠景の作り直しを起こし、その後の生成が止まったため、値だけを差し替える。
     */
    private static void onJoin(ClientPlayerNetworkEvent.LoggingIn event) {
        var setting = Config.Client.Advanced.Graphics.Quality.grassSideRendering;
        LOGGER.info("遠景の草の側面: {}", setting.get());
        if (setting.get() != EDhApiGrassSideRendering.AS_GRASS) {
            setting.setWithoutFiringEvents(EDhApiGrassSideRendering.AS_GRASS);
        }
    }

    static String grassSide() {
        return String.valueOf(Config.Client.Advanced.Graphics.Quality.grassSideRendering.get());
    }

    static void setEnabled(boolean enabled) {
        try {
            Iris.getIrisConfig().setShadersEnabled(enabled);
            Iris.getIrisConfig().save();
            Iris.reload();
        } catch (IOException e) {
            LOGGER.error("シェーダーを切り替えられませんでした", e);
        }
    }

    static boolean inUse() {
        return Iris.getCurrentPack().isPresent();
    }

    private ShaderSetup() {
    }
}
