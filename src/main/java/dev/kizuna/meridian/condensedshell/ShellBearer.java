package dev.kizuna.meridian.condensedshell;

import dev.kizuna.meridian.vanilla.fabric.IncomingDamage;
import java.util.Optional;
import net.minecraft.world.entity.LivingEntity;

/** 生物的仓告诉凝甲三件事；不登记的身子没有东西喂，弱点只按部位认。 */
public interface ShellBearer {
    /** 此刻有没有东西在喂它。每半秒问一次，挨打时也问。 */
    default boolean fed(LivingEntity body) {
        return false;
    }

    /** 它正使到一半的那一招；没在出招为空。 */
    default Optional<String> move(LivingEntity body) {
        return Optional.empty();
    }

    /** 这一下打在哪个箱上；弱点比部位细的，由登记方回更细的箱名。 */
    default Optional<String> box(IncomingDamage hit) {
        return hit.part();
    }
}
