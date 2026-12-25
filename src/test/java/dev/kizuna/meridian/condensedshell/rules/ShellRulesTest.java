package dev.kizuna.meridian.condensedshell.rules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import dev.kizuna.meridian.condensedshell.rules.ShellState.Look;
import dev.kizuna.meridian.core.Realm;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

/** 凝甲的规矩：甲在伤不到身子，境界低磨不动，碎了敞一阵，有东西喂才补；数据写错拒绝。 */
public class ShellRulesTest {
    private static final double EXACT = 1e-9;
    private static final int SECOND = 20;
    private static final Path DATA = Path.of("src/test/resources/condensed_shell");

    /** 只给规矩用的一份样子，数不跟着守护改。 */
    private static String sample() throws IOException {
        return Files.readString(Path.of("src/test/resources/sample_shell.json"));
    }

    private static ShellSpec chi() throws IOException {
        return ShellSpec.parse("sample", sample());
    }

    /** 十五份守护的数据，由设计稿的 guardians.py 生成。 */
    private static List<String> guardians() throws IOException {
        try (var files = Files.list(DATA)) {
            return files.map(file -> file.getFileName().toString().replace(".json", "")).sorted().toList();
        }
    }

    private static double wear(ShellSpec spec, Realm realm) {
        return spec.wear(Optional.of(realm));
    }

    @Test
    public void lowerRealmsBarelyWearIt() throws IOException {
        var spec = chi();
        assertEquals(0.05, wear(spec, Realm.WANDERING_QI), EXACT);
        assertEquals(0.05, wear(spec, Realm.TRUE_QI), EXACT);
        assertEquals(0.35, wear(spec, Realm.ESSENCE_TRANSFORMATION), EXACT);
        assertEquals(1, wear(spec, Realm.ESSENCE_CONDENSATION), EXACT);
        assertEquals("境界更高的不打折", 1, wear(spec, Realm.HEAVENLY_PATTERN), EXACT);
        assertEquals(1, wear(spec, Realm.VOID_TRANSFORMATION), EXACT);
        assertEquals("没有出手人按最低一档", 0.05, spec.wear(Optional.empty()), EXACT);
    }

    @Test
    public void bodyIsUntouchedWhileItHolds() throws IOException {
        var spec = chi();
        var hit = ShellState.whole(spec).strike(spec, 100, 0.35, false);
        assertEquals(0, hit.through(), EXACT);
        assertEquals(35, hit.worn(), EXACT);
        assertEquals(1065, hit.after().amount(), EXACT);
        assertFalse(hit.broke());
        assertEquals("弱点快一倍半", 87.5, ShellState.whole(spec).strike(spec, 100, 0.35, true).worn(), EXACT);
        assertEquals(ShellState.whole(spec), ShellState.whole(spec).strike(spec, 0, 1, false).after());
    }

    @Test
    public void breakingBlowDoesNotSpillOver() throws IOException {
        var spec = chi();
        var broken = ShellState.whole(spec).strike(spec, 5000, 1, false);
        assertTrue(broken.broke());
        assertEquals("碎的那一下多出来的不进身子", 0, broken.through(), EXACT);
        assertEquals(1100, broken.worn(), EXACT);
        assertTrue(broken.after().open());
        var next = broken.after().strike(spec, 30, 0.05, false);
        assertEquals("敞着的时候谁打都算数", 30, next.through(), EXACT);
        assertFalse("敞着的时候不会再碎一次", next.broke());
        assertEquals("正好磨光也算碎", true, ShellState.whole(spec).strike(spec, 1100, 1, false).broke());
    }

    @Test
    public void growsBackPartWayThenOnlyMendsWhenFed() throws IOException {
        var spec = chi();
        var open = ShellState.whole(spec).strike(spec, 1100, 1, false).after();
        assertEquals(12 * SECOND, open.openTicks());
        assertTrue(open.pass(spec, 12 * SECOND - 1, true).open());
        assertEquals(550, open.pass(spec, 12 * SECOND, true).amount(), EXACT);
        assertEquals("离了树只长回一点", 165, open.pass(spec, 12 * SECOND, false).amount(), EXACT);
        assertEquals("长回来以后接着补", 550 + 12, open.pass(spec, 13 * SECOND, true).amount(), EXACT);
        assertEquals("离了树不补", 165, open.pass(spec, 1000 * SECOND, false).amount(), EXACT);
        assertEquals("补不过满甲", 1100, open.pass(spec, 1000 * SECOND, true).amount(), EXACT);
    }

    @Test
    public void passingInOneGoEqualsTickByTick() throws IOException {
        // 没人在附近时不跑，回来按时间差一次补完，两种走法要一样。
        var spec = chi();
        var stepped = ShellState.whole(spec).strike(spec, 1100, 1, false).after();
        var leaped = stepped.pass(spec, 30 * SECOND, true);
        for (int tick = 0; tick < 30 * SECOND; tick++) {
            stepped = stepped.pass(spec, 1, true);
        }
        assertEquals(leaped.amount(), stepped.amount(), 1e-6);
        assertEquals(leaped.openTicks(), stepped.openTicks());
    }

    @Test
    public void weakSpotOpensOnlyDuringItsMove() throws IOException {
        var weak = chi().weak().orElseThrow();
        assertTrue(weak.struck("neck/throat", Optional.of("throat_bite")));
        assertFalse(weak.struck("neck/throat", Optional.of("tail_wall")));
        assertFalse(weak.struck("neck/throat", Optional.empty()));
        assertFalse(weak.struck("neck/nape", Optional.of("throat_bite")));
        var always = ShellSpec.parse("x", sample().replace("\"throat_bite\"", "")).weak().orElseThrow();
        assertTrue("没写哪一招就是一直露着", always.struck("neck/throat", Optional.empty()));
    }

    @Test
    public void fourLooks() throws IOException {
        var spec = chi();
        assertEquals(Look.WHOLE, ShellState.whole(spec).look(spec));
        assertEquals(Look.WHOLE, new ShellState(770, 0).look(spec));
        assertEquals(Look.CRACKED, new ShellState(769, 0).look(spec));
        assertEquals(Look.CRACKED, new ShellState(330, 0).look(spec));
        assertEquals(Look.FAILING, new ShellState(329, 0).look(spec));
        assertEquals(Look.OPEN, new ShellState(0, 1).look(spec));
    }

    @Test
    public void savedStateIsPutRight() throws IOException {
        var spec = chi();
        assertEquals(new ShellState(300, 0), ShellState.restore(spec, 300, 0));
        assertEquals(new ShellState(0, 40), ShellState.restore(spec, 0, 40));
        assertEquals("数值改薄以后不超过满甲", ShellState.whole(spec), ShellState.restore(spec, 9999, 0));
        assertEquals("敞着的时间也不超过", 12 * SECOND, ShellState.restore(spec, 0, 99999).openTicks());
        assertEquals("读不出数按满甲", ShellState.whole(spec), ShellState.restore(spec, 0, 0));
        assertEquals(ShellState.whole(spec), ShellState.restore(spec, Double.NaN, 0));
        assertThrows(IllegalArgumentException.class, () -> new ShellState(0, 0));
        assertThrows(IllegalArgumentException.class, () -> new ShellState(5, 5));
        assertThrows(IllegalArgumentException.class, () -> ShellState.whole(spec).strike(spec, -1, 1, false));
        assertThrows(IllegalArgumentException.class, () -> ShellState.whole(spec).pass(spec, -1, true));
    }

    @Test
    public void paceMatchesTheDesignTable() throws IOException {
        // 设计里的假定：第四境每秒打得着 30，三成打在弱点；第二境 3.2，一成。贴着树时前者约 35 秒打碎，后者打不动。
        assertEquals(15, guardians().size());
        for (String id : guardians()) {
            var spec = ShellSpec.parse(id, Files.readString(DATA.resolve(id + ".json")));
            assertEquals(id, spec.look());
            double peer = 30 * (1 + 0.3 * (spec.weak().orElseThrow().multiplier() - 1));
            double expected = spec.amount() / (peer - spec.mendPerSecond());
            assertEquals(id, expected, secondsToBreak(spec, 30, 0.3, 1), expected * 0.05 + 1);
            assertEquals(id + " 贴着树，第二境不该打得动", -1, secondsToBreak(spec, 3.2, 0.1, 0.05), EXACT);
        }
    }

    /** 每秒打一下，弱点按成数轮；一千秒打不碎回 -1。 */
    private static int secondsToBreak(ShellSpec spec, double damage, double weakShare, double wear) {
        var state = ShellState.whole(spec);
        double turn = 0;
        for (int second = 1; second <= 1000; second++) {
            turn += weakShare;
            boolean weak = turn >= 1 - EXACT;
            if (weak) {
                turn -= 1;
            }
            var hit = state.strike(spec, damage, wear, weak);
            if (hit.broke()) {
                return second;
            }
            state = hit.after().pass(spec, SECOND, true);
        }
        return -1;
    }

    @Test
    public void badDataIsRefused() throws IOException {
        String good = sample();
        refuse("不认识的栏", good.replace("\"look\"", "\"glow\": 1, \"look\""), "glow");
        refuse("少一栏", good.replace("\"mend_per_second\": 12,", ""), "mend_per_second");
        refuse("少一境", good.replace("\"TRUE_QI\": 0.05,", ""), "TRUE_QI");
        refuse("没有这一境", good.replace("\"TRUE_QI\"", "\"TRUE_CHI\""), "TRUE_CHI");
        refuse("境界高的反而磨得少", good.replace("\"ESSENCE_TRANSFORMATION\": 0.35", "\"ESSENCE_TRANSFORMATION\": 0.01"),
                "ESSENCE_TRANSFORMATION");
        refuse("写了高过自己的境界", good.replace("\"ESSENCE_CONDENSATION\": 1.0",
                "\"ESSENCE_CONDENSATION\": 1.0, \"HEAVENLY_PATTERN\": 1"), "HEAVENLY_PATTERN");
        refuse("没树喂长得更多", good.replace("\"unfed\": 0.15", "\"unfed\": 0.9"), "regrow");
        refuse("甲量是零", good.replace("\"amount\": 1100", "\"amount\": 0"), "amount");
        refuse("数写成了文字", good.replace("\"amount\": 1100", "\"amount\": \"1100\""), "amount");
        refuse("弱点反而慢", good.replace("\"multiplier\": 2.5", "\"multiplier\": 1"), "multiplier");
        refuse("弱点没写箱", good.replace("\"neck/throat\"", ""), "boxes");
        refuse("不是 JSON", "{", "sample");
    }

    private static void refuse(String why, String text, String mentions) {
        var failure = assertThrows(why, IllegalArgumentException.class, () -> ShellSpec.parse("sample", text));
        assertTrue(why + "，报错没说清是哪里：" + failure.getMessage(), failure.getMessage().contains(mentions));
    }
}
