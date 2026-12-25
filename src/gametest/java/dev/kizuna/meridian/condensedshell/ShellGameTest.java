package dev.kizuna.meridian.condensedshell;

import dev.kizuna.meridian.condensedshell.rules.ShellState;
import dev.kizuna.meridian.condensedshell.rules.ShellState.Look;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

/** 游戏里的凝甲：甲在不伤身，碎了才伤，按时长回，跟着存档走。测试数据：满甲 100，敞一秒，没人喂长回两成。 */
public final class ShellGameTest {
    private static final Vec3 STAND = new Vec3(3.5, 2, 3.5);
    private static final Vec3 ASIDE = new Vec3(5.5, 2, 3.5);
    private static final float BLOW = 4;
    private static final float CRUSHING = 4000;
    private static final double CLOSE = 0.02;
    private static final int REGROWN = 35;

    private static Mob body(GameTestHelper test, EntityType<? extends Mob> type, Vec3 where) {
        Mob body = test.spawnWithNoFreeWill(type, where);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            body.setItemSlot(slot, ItemStack.EMPTY);
        }
        test.assertTrue(VanillaDamageFabric.inspectBody(body).isPresent(), "样本没有身体，走不到凝甲那一步");
        return body;
    }

    private static void hit(GameTestHelper test, LivingEntity body, DamageSource source, float damage) {
        body.invulnerableTime = 0;
        body.hurtServer(test.getLevel(), source, damage);
    }

    private static double amount(LivingEntity body) {
        return CondensedShells.state(body).orElseThrow().amount();
    }

    private static Look look(LivingEntity body) {
        return CondensedShells.look(body).orElseThrow();
    }

    @GameTest(maxTicks = 40)
    public void theShellTakesTheBlowAndTheBodyDoesNot(GameTestHelper test) {
        Mob husk = body(test, EntityTypes.HUSK, STAND);
        Mob zombie = body(test, EntityTypes.ZOMBIE, ASIDE);
        test.assertTrue(look(husk) == Look.WHOLE && amount(husk) == 100, "生出来甲不是满的");
        test.assertTrue(CondensedShells.look(zombie).isEmpty() && CondensedShells.state(zombie).isEmpty(), "没写数据的也有甲");
        float before = husk.getHealth();
        float bare = zombie.getHealth();
        DamageSource source = test.getLevel().damageSources().generic();
        hit(test, husk, source, BLOW);
        hit(test, zombie, source, BLOW);
        test.assertTrue(husk.getHealth() == before, "甲还在，身子掉了血");
        test.assertTrue(amount(husk) < 100 && amount(husk) > 0, "甲没有磨掉一点：" + amount(husk));
        test.assertTrue(zombie.getHealth() < bare, "没有甲的反而没伤着");
        test.succeed();
    }

    @GameTest(maxTicks = 40)
    public void theAttackersRealmIsReadFromTheirBody(GameTestHelper test) {
        // 出手人是真身体，境界从身体上读；没有出手人的按最低一档。各境界的倍率由规则单测管。
        // 不用近战类型：近战先乘出手人的肌肉系数，再轮到磨甲，比出来的就不只是境界了。
        Mob husk = body(test, EntityTypes.HUSK, STAND);
        Mob zombie = body(test, EntityTypes.ZOMBIE, ASIDE);
        double wear = switch (VanillaDamageFabric.inspectBody(zombie).orElseThrow().getRealm()) {
            case WANDERING_QI -> 0.1;
            case TRUE_QI -> 0.2;
            default -> throw new IllegalStateException("僵尸不该有更高的境界");
        };
        var damage = new VanillaDamageFabric.DirectDamage(husk, test.getLevel().damageSources().generic(),
                VanillaDamageFabric.aimedPart(husk, test.getLevel().damageSources().generic()).orElseThrow(), 20);
        VanillaDamageFabric.damageDirect(damage).orElseThrow();
        double nobody = 100 - amount(husk);
        var struck = new VanillaDamageFabric.DirectDamage(husk, zombie.damageSources().indirectMagic(zombie, zombie),
                damage.partId(), 20);
        VanillaDamageFabric.damageDirect(struck).orElseThrow();
        double someone = 100 - nobody - amount(husk);
        test.assertTrue(nobody > 0 && Math.abs(someone / nobody - wear / 0.1) < CLOSE,
                "境界没算对：没人 " + nobody + "，僵尸 " + someone + "，该是 " + wear / 0.1 + " 倍");
        test.succeed();
    }

    @GameTest(maxTicks = 80)
    public void breakingOpensItForAWhileThenItGrowsBack(GameTestHelper test) {
        Mob husk = body(test, EntityTypes.HUSK, STAND);
        Mob drowned = body(test, EntityTypes.DROWNED, ASIDE);
        List<LivingEntity> broken = new ArrayList<>();
        CondensedShells.BROKEN.register((body, source) -> {
            if (body == husk) {
                broken.add(body);
            }
        });
        DamageSource source = test.getLevel().damageSources().generic();
        float before = husk.getHealth();
        hit(test, husk, source, CRUSHING);
        hit(test, drowned, source, CRUSHING);
        test.assertTrue(husk.isAlive() && husk.getHealth() == before, "碎的那一下漏到身上了");
        test.assertTrue(broken.size() == 1 && look(husk) == Look.OPEN, "碎了没有报一次，或样子不对：" + broken.size() + look(husk));
        hit(test, husk, source, BLOW);
        test.assertTrue(husk.getHealth() < before, "敞着还打不进去");
        test.assertTrue(broken.size() == 1, "敞着又报了一次碎");
        test.runAfterDelay(REGROWN, () -> {
            test.assertTrue(Math.abs(amount(husk) - 20) < CLOSE, "没人喂该长回两成，得 " + amount(husk));
            test.assertTrue(look(husk) == Look.FAILING, "长回两成的样子不对：" + look(husk));
            test.assertTrue(amount(drowned) > 50, "有人喂的没有长回一半再接着补：" + amount(drowned));
            float now = husk.getHealth();
            hit(test, husk, source, BLOW);
            test.assertTrue(husk.getHealth() == now, "长回来了还是伤到身上");
            test.succeed();
        });
    }

    @GameTest(maxTicks = 40)
    public void theWeakSpotOnlyCountsWhileItIsBared(GameTestHelper test) {
        Mob covered = body(test, EntityTypes.DROWNED, STAND);
        Mob bared = body(test, EntityTypes.DROWNED, ASIDE);
        bared.setCustomName(Component.literal(TestBearers.BARED));
        DamageSource source = test.getLevel().damageSources().generic();
        for (Mob body : List.of(covered, bared)) {
            String part = VanillaDamageFabric.aimedPart(body, source).orElseThrow();
            VanillaDamageFabric.damageDirect(new VanillaDamageFabric.DirectDamage(body, source, part, 20)).orElseThrow();
        }
        double plain = 100 - amount(covered);
        double weak = 100 - amount(bared);
        test.assertTrue(plain > 0 && Math.abs(weak / plain - 2.5) < CLOSE, "弱点该快一倍半：" + plain + "，" + weak);
        test.succeed();
    }

    @GameTest(maxTicks = 40)
    public void itIsSavedWithTheBody(GameTestHelper test) {
        Mob husk = body(test, EntityTypes.HUSK, STAND);
        hit(test, husk, test.getLevel().damageSources().generic(), CRUSHING / 100);
        ShellState worn = CondensedShells.state(husk).orElseThrow();
        test.assertTrue(worn.amount() < 100, "没磨着，测不出存档");
        var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, test.getLevel().registryAccess());
        husk.saveWithoutId(saved);
        Mob back = EntityTypes.HUSK.create(test.getLevel(), EntitySpawnReason.LOAD);
        back.load(TagValueInput.create(ProblemReporter.DISCARDING, test.getLevel().registryAccess(), saved.buildResult()));
        test.assertTrue(CondensedShells.state(back).orElseThrow().equals(worn),
                "读回来的不一样：" + CondensedShells.state(back) + "，存的 " + worn);
        test.succeed();
    }

    @GameTest(maxTicks = 40)
    public void theKillCommandIgnoresIt(GameTestHelper test) {
        Mob husk = body(test, EntityTypes.HUSK, STAND);
        husk.kill(test.getLevel());
        test.assertTrue(husk.isDeadOrDying(), "指令清不掉有甲的");
        test.succeed();
    }
}
