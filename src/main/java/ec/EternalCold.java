package ec;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.*;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.LightType;
import net.minecraft.world.World;

import java.util.*;

public class EternalCold implements ModInitializer {
    private final Map<UUID, Float> warmth = new HashMap<>();

    public static int day(World w) {
        return (int) (w.getTimeOfDay() / 24000L) + 1;
    }

    @Override
    public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ServerWorld w = server.getOverworld();
            int day = day(w);
            for (ServerPlayerEntity p : w.getPlayers()) {
                int tries = Math.min(40 + day * 8, 200);
                Random r = w.random;
                for (int i = 0; i < tries; i++) {
                    int x = p.getBlockX() + r.nextInt(129) - 64;
                    int z = p.getBlockZ() + r.nextInt(129) - 64;
                    if (w.isChunkLoaded(x >> 4, z >> 4)) freezeColumn(w, x, z, day);
                }
                player(w, p, day);
            }
            if (day >= 6 && server.getTicks() % 60 == 0) creatures(w, day);
        });
    }

    private static boolean heated(World w, BlockPos pos) {
        return w.getLightLevel(LightType.BLOCK, pos) >= 10;
    }

    private void freezeColumn(ServerWorld w, int x, int z, int day) {
        BlockPos pos = w.getTopPosition(Heightmap.Type.MOTION_BLOCKING, new BlockPos(x, 0, z));
        if (heated(w, pos)) return;
        BlockPos below = pos.down();
        BlockState under = w.getBlockState(below);

        // вода замерзает, с каждым днём всё глубже
        if (day >= 4 && (under.isOf(Blocks.ICE) || isWater(under))) {
            BlockPos.Mutable m = below.mutableCopy();
            int depth = (day - 3) * 2;
            for (int i = 0; i < depth; i++) {
                BlockState s = w.getBlockState(m);
                if (isWater(s)) {
                    w.setBlockState(m, Blocks.ICE.getDefaultState(), Block.NOTIFY_LISTENERS);
                    return;
                }
                if (!s.isOf(Blocks.ICE)) break;
                m.move(0, -1, 0);
            }
        }

        // деревья и растения гибнут
        if (day >= 8 && under.isIn(BlockTags.LEAVES)) {
            BlockPos.Mutable m = below.mutableCopy();
            for (int i = 0; i < 6 && w.getBlockState(m).isIn(BlockTags.LEAVES); i++) {
                w.setBlockState(m, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
                m.move(0, -1, 0);
            }
            return;
        }
        BlockState here = w.getBlockState(pos);
        if (day >= 5 && (here.getBlock() instanceof PlantBlock || here.isOf(Blocks.SUGAR_CANE))) {
            w.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
            here = w.getBlockState(pos);
        }

        // снег: день 1 только вершины
        if (day == 1 && pos.getY() < 100) return;
        int limit = day <= 3 ? day : Math.min((day - 2) * 2, 40); // в слоях, 8 слоёв = блок

        BlockPos target = under.isOf(Blocks.SNOW) ? below : pos;
        BlockState t = w.getBlockState(target);
        int full = 0;
        while (full < 5 && w.getBlockState(target.down(full + 1)).isOf(Blocks.SNOW_BLOCK)) full++;
        int layers = t.isOf(Blocks.SNOW) ? t.get(SnowBlock.LAYERS) : 0;
        if (full * 8 + layers >= limit) return;

        if (t.isOf(Blocks.SNOW)) {
            w.setBlockState(target, layers >= 7 ? Blocks.SNOW_BLOCK.getDefaultState()
                    : t.with(SnowBlock.LAYERS, layers + 1), Block.NOTIFY_LISTENERS);
        } else if (t.isAir() || t.isOf(Blocks.GRASS)) {
            BlockState snow = Blocks.SNOW.getDefaultState();
            if (snow.canPlaceAt(w, target)) w.setBlockState(target, snow, Block.NOTIFY_LISTENERS);
        }
    }

    private static boolean isWater(BlockState s) {
        return s.isOf(Blocks.WATER) || s.isOf(Blocks.SEAGRASS) || s.isOf(Blocks.TALL_SEAGRASS)
                || s.isOf(Blocks.KELP) || s.isOf(Blocks.KELP_PLANT) || s.isOf(Blocks.BUBBLE_COLUMN);
    }

    private void creatures(ServerWorld w, int day) {
        List<LivingEntity> cold = new ArrayList<>();
        for (var e : w.iterateEntities()) {
            if (e instanceof LivingEntity l && !(e instanceof ServerPlayerEntity) && !(e instanceof HostileEntity)
                    && l.isAlive() && !heated(w, l.getBlockPos())
                    && (w.isSkyVisible(l.getBlockPos()) || day >= 12)) cold.add(l);
        }
        float damage = Math.min((day - 5) * 0.5f, 4f);
        for (LivingEntity l : cold) l.damage(w.getDamageSources().freeze(), damage);
    }

    private void player(ServerWorld w, ServerPlayerEntity p, int day) {
        if (p.isCreative() || p.isSpectator()) return;
        float v = warmth.getOrDefault(p.getUuid(), 100f);
        if (!p.isAlive()) { warmth.remove(p.getUuid()); return; }
        BlockPos pos = p.getBlockPos();
        float change;
        if (heated(w, pos) || p.isOnFire()) {
            change = 0.25f;
        } else {
            float loss = Math.min(day, 20) * 0.004f;
            if (!w.isSkyVisible(pos)) loss *= 0.4f;
            if (p.isTouchingWater()) loss += 0.1f;
            int leather = 0, other = 0;
            for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                var item = p.getEquippedStack(slot).getItem();
                if (item.getTranslationKey().contains("leather")) leather++;
                else if (!p.getEquippedStack(slot).isEmpty()) other++;
            }
            loss *= 1f - leather * 0.2f - other * 0.05f;
            change = -loss;
        }
        v = Math.max(0f, Math.min(100f, v + change));
        warmth.put(p.getUuid(), v);

        if (v < 60) p.setFrozenTicks((int) ((60 - v) / 60 * 139));
        if (w.getTime() % 20 == 0) {
            if (v < 40) p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, v < 20 ? 1 : 0, true, false));
            if (v < 25) p.addStatusEffect(new StatusEffectInstance(StatusEffects.MINING_FATIGUE, 40, 0, true, false));
            if (v <= 5) p.damage(w.getDamageSources().freeze(), 1f);
            p.sendMessage(Text.literal("День " + day + " | Тепло: " + (int) v + "%")
                    .formatted(v > 60 ? Formatting.GOLD : v > 25 ? Formatting.AQUA : Formatting.RED), true);
        }
    }
}
