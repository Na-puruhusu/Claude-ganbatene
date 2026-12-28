package com.example.examplemod;

import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * 丘と山の斜面に沢と支尾根を刻む。input(地点ごとの高さの値)の計算は重いので、1回だけ呼ぶ。
 * gully と gully_small は刻む線を決めるノイズ(0 をまたぐ所が沢になる)。
 */
public record CarveFunction(DensityFunction input, DensityFunction gully, DensityFunction gullySmall)
        implements DensityFunction {
    /** この値(y=100 相当)より低い平野には刻まない。 */
    private static final double START = (100 + 64) * 3.0 / 832 - 1.5;
    private static final double DEPTH = 0.055;
    private static final double DEPTH_SMALL = 0.02;

    public static final KeyDispatchDataCodec<CarveFunction> CODEC = KeyDispatchDataCodec.of(
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                    DensityFunction.HOLDER_HELPER_CODEC.fieldOf("input").forGetter(CarveFunction::input),
                    DensityFunction.HOLDER_HELPER_CODEC.fieldOf("gully").forGetter(CarveFunction::gully),
                    DensityFunction.HOLDER_HELPER_CODEC.fieldOf("gully_small").forGetter(CarveFunction::gullySmall)
            ).apply(instance, CarveFunction::new)));

    private double carve(double height, FunctionContext context) {
        double strength = Math.max(0.0, Math.min(1.0, (height - START) * 4.0));
        if (strength == 0.0) return height;
        return height - strength * (DEPTH * groove(gully.compute(context), 3.5)
                + DEPTH_SMALL * groove(gullySmall.compute(context), 3.0));
    }

    private static double groove(double noise, double sharpness) {
        double value = Math.max(0.0, 1.0 - sharpness * Math.abs(noise));
        return value * value;
    }

    @Override
    public double compute(FunctionContext context) {
        return carve(input.compute(context), context);
    }

    @Override
    public void fillArray(double[] values, ContextProvider provider) {
        input.fillArray(values, provider);
        for (int i = 0; i < values.length; i++) {
            values[i] = carve(values[i], provider.forIndex(i));
        }
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        return visitor.apply(new CarveFunction(input.mapAll(visitor), gully.mapAll(visitor),
                gullySmall.mapAll(visitor)));
    }

    @Override
    public double minValue() {
        return input.minValue() - DEPTH - DEPTH_SMALL;
    }

    @Override
    public double maxValue() {
        return input.maxValue();
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
}
