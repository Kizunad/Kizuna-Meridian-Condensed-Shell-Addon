package dev.kizuna.meridian.condensedshell.rules;

/**
 * 一只身上的凝甲此刻怎样；随实体存档的就是这两个数。
 *
 * @param amount 还剩多厚，身体血单位；敞着的时候是 0
 * @param openTicks 还要敞几刻；0 是甲在身上
 */
public record ShellState(double amount, int openTicks) {
    private static final double TICKS_PER_SECOND = 20;
    private static final double CRACKED_BELOW = 0.7;
    private static final double FAILING_BELOW = 0.3;

    /** 画面只分四级：完好、起纹、将碎、碎开。 */
    public enum Look { WHOLE, CRACKED, FAILING, OPEN }

    /**
     * 挨了一下以后。
     *
     * @param through 落到身子上的伤
     * @param worn 甲磨掉多少
     * @param broke 正是这一下打碎的
     */
    public record Struck(ShellState after, double through, double worn, boolean broke) { }

    public ShellState {
        // 甲在身上就一定有厚度；敞着就一定没有。
        if (!(amount >= 0) || openTicks < 0 || amount > 0 == openTicks > 0) {
            throw new IllegalArgumentException("凝甲的状态对不上：" + amount + "，敞 " + openTicks);
        }
    }

    public static ShellState whole(ShellSpec spec) {
        return new ShellState(spec.amount(), 0);
    }

    /** 从存档读回来：数值改薄过、存档坏了，都落回说得通的状态。 */
    public static ShellState restore(ShellSpec spec, double amount, int openTicks) {
        if (openTicks > 0) {
            return new ShellState(0, Math.min(openTicks, openTicks(spec)));
        }
        return amount > 0 ? new ShellState(Math.min(amount, spec.amount()), 0) : whole(spec);
    }

    public boolean open() {
        return openTicks > 0;
    }

    /**
     * 挨一下。甲在就只磨甲，碎的那一下多出来的也不进身子；敞着就全落到身上。
     *
     * @param damage 护甲算完的伤，身体血单位
     * @param wear 出手人的境界打几成，见 {@link ShellSpec#wear}
     * @param weak 是不是打在弱点上
     */
    public Struck strike(ShellSpec spec, double damage, double wear, boolean weak) {
        if (!(damage >= 0) || !Double.isFinite(damage)) {
            throw new IllegalArgumentException("伤害不对：" + damage);
        }
        if (open()) {
            return new Struck(this, damage, 0, false);
        }
        double multiplier = weak ? spec.weak().orElseThrow().multiplier() : 1;
        double worn = Math.min(amount, damage * wear * multiplier);
        if (worn < amount) {
            return new Struck(new ShellState(amount - worn, 0), 0, worn, false);
        }
        return new Struck(new ShellState(0, openTicks(spec)), 0, worn, true);
    }

    /** 过去若干刻：敞着的先等够，长回几成以后有东西喂才接着补。{@code fed} 按这一段从头到尾都一样算。 */
    public ShellState pass(ShellSpec spec, int ticks, boolean fed) {
        if (ticks < 0) {
            throw new IllegalArgumentException("时间倒着走：" + ticks);
        }
        if (ticks < openTicks) {
            return new ShellState(0, openTicks - ticks);
        }
        double from = amount;
        if (open()) {
            from = spec.amount() * (fed ? spec.regrow().fed() : spec.regrow().unfed());
        }
        double mended = fed ? spec.mendPerSecond() / TICKS_PER_SECOND * (ticks - openTicks) : 0;
        return new ShellState(Math.min(spec.amount(), from + mended), 0);
    }

    public Look look(ShellSpec spec) {
        if (open()) {
            return Look.OPEN;
        }
        double share = amount / spec.amount();
        if (share < FAILING_BELOW) {
            return Look.FAILING;
        }
        return share < CRACKED_BELOW ? Look.CRACKED : Look.WHOLE;
    }

    private static int openTicks(ShellSpec spec) {
        return Math.max(1, (int) Math.round(spec.openSeconds() * TICKS_PER_SECOND));
    }
}
