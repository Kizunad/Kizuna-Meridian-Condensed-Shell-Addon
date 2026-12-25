package dev.kizuna.meridian.condensedshell;

import dev.kizuna.meridian.vanilla.fabric.IncomingDamage;
import java.util.Optional;
import net.fabricmc.api.ModInitializer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;

/** 测试用的两种身子：尸壳没有登记，溺尸一直有东西喂，名叫「露」时弱点露着、每一下都打在上面。 */
public final class TestBearers implements ModInitializer {
    static final String BARED = "露";

    @Override
    public void onInitialize() {
        CondensedShells.bear(EntityTypes.DROWNED, new ShellBearer() {
            @Override
            public boolean fed(LivingEntity body) {
                return true;
            }

            @Override
            public Optional<String> move(LivingEntity body) {
                return body.hasCustomName() && BARED.equals(body.getCustomName().getString())
                        ? Optional.of("test_move") : Optional.empty();
            }

            @Override
            public Optional<String> box(IncomingDamage hit) {
                return Optional.of("test_spot");
            }
        });
    }
}
