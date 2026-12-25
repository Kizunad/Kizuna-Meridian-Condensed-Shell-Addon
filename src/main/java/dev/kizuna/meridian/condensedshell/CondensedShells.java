package dev.kizuna.meridian.condensedshell;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.kizuna.meridian.condensedshell.rules.ShellSpec;
import dev.kizuna.meridian.condensedshell.rules.ShellState;
import dev.kizuna.meridian.condensedshell.rules.ShellState.Look;
import dev.kizuna.meridian.core.Realm;
import dev.kizuna.meridian.vanilla.fabric.IncomingDamage;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

/** 身上的凝甲：挡伤、随实体存档、按时补，画面只同步四级样子。 */
public final class CondensedShells {
    /** 甲碎的那一刻，在伤害结算里头发出；听的人不要在里面再打它。 */
    @FunctionalInterface
    public interface Broken {
        void broken(LivingEntity body, DamageSource source);
    }

    public static final Event<Broken> BROKEN = EventFactory.createArrayBacked(Broken.class,
            listeners -> (body, source) -> {
                for (Broken listener : listeners) {
                    listener.broken(body, source);
                }
            });

    /** 存档里的甲，和它算到哪一刻。没有这一项就是满的。 */
    private record Stored(double amount, int openTicks, long at) {
        private static final Codec<Stored> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.DOUBLE.fieldOf("amount").forGetter(Stored::amount),
                Codec.INT.fieldOf("open_ticks").forGetter(Stored::openTicks),
                Codec.LONG.fieldOf("at").forGetter(Stored::at)).apply(instance, Stored::new));
    }

    private static final AttachmentType<Stored> STORED = AttachmentRegistry.create(CondensedShellMod.id("shell"),
            builder -> builder.persistent(Stored.CODEC));
    private static final AttachmentType<Look> LOOK = AttachmentRegistry.create(CondensedShellMod.id("look"),
            builder -> builder.syncWith(ByteBufCodecs.idMapper(index -> Look.values()[index], Look::ordinal).cast(),
                    AttachmentSyncPredicate.all()));
    private static final ShellBearer PLAIN = new ShellBearer() { };
    private static final Map<EntityType<?>, ShellBearer> BEARERS = new ConcurrentHashMap<>();
    /** 已加载、身上有甲的；只在服务端线程上动。 */
    private static final Set<LivingEntity> WORN = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final int MEND_EVERY = 10;

    private CondensedShells() { }

    static void register() {
        IncomingDamage.registerAbsorber(CondensedShells::absorb);
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> track(entity));
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof LivingEntity body) {
                WORN.remove(body);
            }
        });
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> retrack(server));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> WORN.clear());
        ServerTickEvents.END_SERVER_TICK.register(CondensedShells::mend);
    }

    /** 生物的仓在模组初始化时登记一次；同一种登记两回是接线错了。 */
    public static void bear(EntityType<?> type, ShellBearer bearer) {
        if (BEARERS.putIfAbsent(type, Objects.requireNonNull(bearer)) != null) {
            throw new IllegalStateException("凝甲重复登记：" + EntityType.getKey(type));
        }
    }

    /** 此刻的甲，已经算到现在；没有凝甲的身子为空。只在服务端问。 */
    public static Optional<ShellState> state(LivingEntity body) {
        return ShellCatalog.of(body.getType()).map(spec -> now(body, spec));
    }

    /** 两端都能问的样子；没有凝甲的身子为空。 */
    public static Optional<Look> look(Entity body) {
        return Optional.ofNullable(body.getAttached(LOOK));
    }

    private static void track(Entity entity) {
        if (!(entity instanceof LivingEntity body)) {
            return;
        }
        var spec = ShellCatalog.of(body.getType());
        if (spec.isPresent()) {
            WORN.add(body);
            show(body, now(body, spec.get()).look(spec.get()));
        } else {
            WORN.remove(body);
            body.removeAttached(LOOK);
        }
    }

    private static void retrack(MinecraftServer server) {
        // 数据包换过：哪些有甲、甲多厚都可能变了。
        for (ServerLevel level : server.getAllLevels()) {
            level.getAllEntities().forEach(CondensedShells::track);
        }
    }

    private static void mend(MinecraftServer server) {
        if (server.getTickCount() % MEND_EVERY != 0) {
            return;
        }
        for (LivingEntity body : List.copyOf(WORN)) {
            ShellCatalog.of(body.getType()).ifPresent(spec -> {
                // 满的没有存档项，不用动。
                if (body.isAlive() && body.hasAttached(STORED)) {
                    Look before = look(body).orElse(Look.WHOLE);
                    ShellState state = now(body, spec);
                    keep(body, spec, state);
                    if (before == Look.OPEN && !state.open()) {
                        ShellEffects.regrown(body);
                    }
                }
            });
        }
    }

    private static ShellBearer bearer(LivingEntity body) {
        return BEARERS.getOrDefault(body.getType(), PLAIN);
    }

    private static ShellState now(LivingEntity body, ShellSpec spec) {
        Stored stored = body.getAttached(STORED);
        if (stored == null) {
            return ShellState.whole(spec);
        }
        // 没加载的那段时间也在这里一次补完；世界时间只会往前走，倒退只可能是换了存档，当没过去。
        long passed = Math.clamp(body.level().getGameTime() - stored.at(), 0L, Integer.MAX_VALUE);
        return ShellState.restore(spec, stored.amount(), stored.openTicks())
                .pass(spec, (int) passed, bearer(body).fed(body));
    }

    private static void keep(LivingEntity body, ShellSpec spec, ShellState state) {
        if (state.equals(ShellState.whole(spec))) {
            body.removeAttached(STORED);
        } else {
            body.setAttached(STORED, new Stored(state.amount(), state.openTicks(), body.level().getGameTime()));
        }
        show(body, state.look(spec));
    }

    private static void show(LivingEntity body, Look look) {
        // 同样的值再写一次也会发包。
        if (body.getAttached(LOOK) != look) {
            body.setAttached(LOOK, look);
        }
    }

    private static double absorb(IncomingDamage hit, double vanillaHp) {
        LivingEntity body = hit.target();
        DamageSource source = hit.provider().source();
        var found = ShellCatalog.of(body.getType());
        // 指令清除、掉出世界这类要命的，不归甲管。
        if (found.isEmpty() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return vanillaHp;
        }
        ShellSpec spec = found.get();
        ShellState before = now(body, spec);
        if (before.open()) {
            return vanillaHp;
        }
        ShellBearer bearer = bearer(body);
        boolean weak = spec.weak().isPresent() && bearer.box(hit)
                .filter(box -> spec.weak().get().struck(box, bearer.move(body))).isPresent();
        Optional<Realm> realm = hit.provider().attacker().flatMap(VanillaDamageFabric::inspectBody)
                .map(snapshot -> Realm.valueOf(snapshot.getRealm().name()));
        var struck = before.strike(spec, VanillaDamageFabric.bodyHp(vanillaHp), spec.wear(realm), weak);
        keep(body, spec, struck.after());
        ShellEffects.struck(body, before.look(spec), struck.after().look(spec), weak);
        if (struck.broke()) {
            BROKEN.invoker().broken(body, source);
        }
        // 甲在的时候整下都进不去，碎的那一下也一样。
        return 0;
    }
}
