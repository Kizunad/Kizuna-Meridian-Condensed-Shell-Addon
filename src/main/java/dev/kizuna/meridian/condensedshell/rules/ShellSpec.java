package dev.kizuna.meridian.condensedshell.rules;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.kizuna.meridian.core.Realm;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 一种身子的凝甲，一份 {@code data/<仓>/condensed_shell/<实体>.json}。甲量一律是身体血的单位。
 *
 * @param realm 凝出这层甲的境界；高过它的人出手，磨甲不打折
 * @param amount 满甲有多厚
 * @param mendPerSecond 有东西在喂的时候每秒补多少；没人喂不补
 * @param openSeconds 碎了以后敞着几秒
 * @param regrow 敞够了以后长回几成
 * @param wearByRealm 各境界打出的伤有几成算到甲上
 * @param weak 弱点；没有为空
 * @param look 画面用哪一套壳
 */
public record ShellSpec(Realm realm, double amount, double mendPerSecond, double openSeconds, Regrow regrow,
                        Map<Realm, Double> wearByRealm, Optional<Weak> weak, String look) {
    /** 长回来时有东西在喂、没东西在喂，各长回几成。 */
    public record Regrow(double fed, double unfed) {
        public Regrow {
            require(unfed > 0 && unfed <= fed && fed <= 1, "regrow 须 0 < unfed ≤ fed ≤ 1");
        }
    }

    /**
     * 弱点：打中 {@code boxes} 里的箱，磨甲快 {@code multiplier} 倍。
     * {@code during} 列出哪几招使到一半时才露；空着就是一直露着。
     */
    public record Weak(Set<String> boxes, Set<String> during, double multiplier) {
        public Weak {
            boxes = Set.copyOf(boxes);
            during = Set.copyOf(during);
            require(!boxes.isEmpty(), "weak.boxes 一个箱也没写");
            require(multiplier > 1 && multiplier <= MAX_WEAK, "weak.multiplier 须大于 1、不过 " + MAX_WEAK);
        }

        /** {@code move} 是它此刻正使的一招，没在出招为空。 */
        public boolean struck(String box, Optional<String> move) {
            return boxes.contains(box) && (during.isEmpty() || move.filter(during::contains).isPresent());
        }
    }

    private static final Set<String> KEYS = Set.of("realm", "amount", "mend_per_second", "open_seconds", "regrow",
            "wear_by_realm", "weak", "look");
    private static final Set<String> REGROW_KEYS = Set.of("fed", "unfed");
    private static final Set<String> WEAK_KEYS = Set.of("boxes", "during", "multiplier");
    private static final double MAX_AMOUNT = 1_000_000;
    private static final double MAX_OPEN_SECONDS = 600;
    private static final double MAX_WEAK = 10;

    public ShellSpec {
        require(amount > 0 && amount <= MAX_AMOUNT, "amount 须大于 0、不过 " + MAX_AMOUNT);
        require(mendPerSecond >= 0 && mendPerSecond <= amount, "mend_per_second 须在 0 到 amount 之间");
        require(openSeconds > 0 && openSeconds <= MAX_OPEN_SECONDS, "open_seconds 须大于 0、不过 " + MAX_OPEN_SECONDS);
        require(!look.isBlank(), "look 没写");
        // 到自己这一境为止每一境都要写，免得漏一格被悄悄当成别的数。
        double last = 0;
        for (Realm each : Realm.values()) {
            Double wear = wearByRealm.get(each);
            if (each.compareTo(realm) > 0) {
                require(wear == null, "wear_by_realm 不用写高过 realm 的境界：" + each);
                continue;
            }
            require(wear != null, "wear_by_realm 少了 " + each);
            require(wear > 0 && wear <= 1, "wear_by_realm 须大于 0、不过 1：" + each);
            require(wear >= last, "wear_by_realm 境界高的反而磨得少：" + each);
            last = wear;
        }
        wearByRealm = Map.copyOf(wearByRealm);
    }

    /** 这个境界打出的伤有几成算到甲上；没有出手人、或出手的没有身体，按最低一档。 */
    public double wear(Optional<Realm> attacker) {
        Realm from = attacker.orElse(Realm.values()[0]);
        return from.compareTo(realm) > 0 ? 1 : wearByRealm.get(from);
    }

    /** 写错一栏就整份拒绝，报错里带上是哪一份。 */
    public static ShellSpec parse(String id, String text) {
        try {
            JsonObject root = object(JsonParser.parseString(text), "整份");
            keys(root, KEYS, "");
            JsonObject regrow = object(field(root, "regrow"), "regrow");
            keys(regrow, REGROW_KEYS, "regrow.");
            var wear = new EnumMap<Realm, Double>(Realm.class);
            JsonObject byRealm = object(field(root, "wear_by_realm"), "wear_by_realm");
            for (String name : byRealm.keySet()) {
                wear.put(Realm.valueOf(name), number(byRealm, name));
            }
            return new ShellSpec(Realm.valueOf(string(field(root, "realm"), "realm")), number(root, "amount"),
                    number(root, "mend_per_second"), number(root, "open_seconds"),
                    new Regrow(number(regrow, "fed"), number(regrow, "unfed")), wear, weak(root),
                    string(field(root, "look"), "look"));
        } catch (IllegalArgumentException | JsonParseException failure) {
            throw new IllegalArgumentException("凝甲 " + id + " 写错了：" + failure.getMessage(), failure);
        }
    }

    private static Optional<Weak> weak(JsonObject root) {
        if (!root.has("weak")) {
            return Optional.empty();
        }
        JsonObject weak = object(root.get("weak"), "weak");
        keys(weak, WEAK_KEYS, "weak.");
        Set<String> during = weak.has("during") ? strings(weak, "during") : Set.of();
        return Optional.of(new Weak(strings(weak, "boxes"), during, number(weak, "multiplier")));
    }

    private static Set<String> strings(JsonObject from, String key) {
        JsonElement value = field(from, key);
        require(value.isJsonArray(), key + " 须是一列名字");
        JsonArray array = value.getAsJsonArray();
        var names = new LinkedHashSet<String>();
        for (JsonElement each : array) {
            require(names.add(string(each, key)), key + " 里重复了：" + each);
        }
        return names;
    }

    private static double number(JsonObject from, String key) {
        JsonElement value = field(from, key);
        require(value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber(), key + " 须是数");
        double number = value.getAsDouble();
        require(Double.isFinite(number), key + " 须是有限的数");
        return number;
    }

    private static String string(JsonElement value, String key) {
        require(value.isJsonPrimitive() && value.getAsJsonPrimitive().isString(), key + " 须是文字");
        return value.getAsString();
    }

    private static JsonObject object(JsonElement value, String key) {
        require(value.isJsonObject(), key + " 须是一段 { }");
        return value.getAsJsonObject();
    }

    private static JsonElement field(JsonObject from, String key) {
        require(from.has(key), "少了 " + key);
        return from.get(key);
    }

    private static void keys(JsonObject from, Set<String> allowed, String prefix) {
        for (String key : from.keySet()) {
            require(allowed.contains(key), "不认识 " + prefix + key);
        }
    }

    private static void require(boolean holds, String message) {
        if (!holds) {
            throw new IllegalArgumentException(message);
        }
    }
}
