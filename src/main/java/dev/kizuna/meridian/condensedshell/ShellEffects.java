package dev.kizuna.meridian.condensedshell;

import dev.kizuna.meridian.condensedshell.rules.ShellState.Look;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;

/** 打在甲上的声音和碎屑。身子没伤着，所以没有红闪也不叫；要听得出是磕在硬壳上，还是壳裂了。 */
final class ShellEffects {
    private static final int CHIPS = 6;
    private static final int SHARDS = 60;

    private ShellEffects() { }

    static void struck(LivingEntity body, Look before, Look after, boolean weak) {
        if (after == Look.OPEN) {
            play(body, SoundEvents.GLASS_BREAK, 1.6F, 0.55F);
            chips(body, SHARDS);
        } else if (after != before) {
            play(body, SoundEvents.TURTLE_EGG_CRACK, 1.4F, after == Look.FAILING ? 0.5F : 0.7F);
            chips(body, CHIPS * 2);
        } else {
            // 弱点上的一声更脆，听得出打对了地方。
            play(body, SoundEvents.AMETHYST_BLOCK_HIT, 1, weak ? 1.3F : 0.6F);
            chips(body, CHIPS);
        }
    }

    static void regrown(LivingEntity body) {
        play(body, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2F, 0.6F);
    }

    private static void play(LivingEntity body, SoundEvent sound, float volume, float pitch) {
        body.level().playSound(null, body.getX(), body.getY(0.5), body.getZ(), sound, body.getSoundSource(), volume, pitch);
    }

    private static void chips(LivingEntity body, int count) {
        if (body.level() instanceof ServerLevel level) {
            double spread = body.getBbWidth() / 2;
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.RESIN_BLOCK.defaultBlockState()),
                    body.getX(), body.getY(0.6), body.getZ(), count, spread, body.getBbHeight() / 4, spread, 0.05);
        }
    }
}
