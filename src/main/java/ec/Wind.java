package ec;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.world.World;

public class Wind implements ClientModInitializer {
    private int ticks;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            var p = mc.player;
            var w = mc.world;
            if (p == null || w == null || mc.isPaused() || w.getRegistryKey() != World.OVERWORLD) return;
            int day = EternalCold.day(w);
            if (day < 3 || !w.isSkyVisible(p.getBlockPos())) return;
            double power = Math.min(day - 2, 15) / 15.0;
            double angle = w.getTimeOfDay() / 6000.0;
            double gust = 0.6 + 0.4 * Math.sin(w.getTime() / 40.0);
            double dx = Math.cos(angle), dz = Math.sin(angle);
            if (!p.isCreative() && !p.isSpectator()) {
                double push = 0.02 * power * gust;
                p.addVelocity(dx * push, 0, dz * push);
            }
            var r = w.random;
            for (int i = 0; i < (int) (60 * power); i++) {
                w.addParticle(ParticleTypes.SNOWFLAKE,
                        p.getX() + r.nextDouble() * 24 - 12, p.getY() + r.nextDouble() * 8,
                        p.getZ() + r.nextDouble() * 24 - 12,
                        dx * power * 0.8, -0.05, dz * power * 0.8);
            }
            if (ticks++ % 80 == 0) {
                w.playSound(p.getX(), p.getY(), p.getZ(), SoundEvents.ITEM_ELYTRA_FLYING,
                        SoundCategory.WEATHER, (float) (0.4 * power), 0.6f, false);
            }
        });
    }
}
