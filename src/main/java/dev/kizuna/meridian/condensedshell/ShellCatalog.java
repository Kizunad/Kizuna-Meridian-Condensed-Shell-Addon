package dev.kizuna.meridian.condensedshell;

import dev.kizuna.meridian.condensedshell.rules.ShellSpec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.EntityType;

/** 哪种身子有凝甲：{@code data/<仓>/condensed_shell/<实体>.json}，文件名就是实体编号。 */
final class ShellCatalog {
    private static final FileToIdConverter FILES = FileToIdConverter.json("condensed_shell");
    private static volatile Map<EntityType<?>, ShellSpec> specs = Map.of();

    private ShellCatalog() { }

    static void register() {
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(CondensedShellMod.id("shells"),
                (ResourceManagerReloadListener) ShellCatalog::reload);
    }

    static Optional<ShellSpec> of(EntityType<?> type) {
        return Optional.ofNullable(specs.get(type));
    }

    /** 有一份写错就整批不换：悄悄少一份，那只守护就成了没有甲的。 */
    private static void reload(ResourceManager manager) {
        var loaded = new HashMap<EntityType<?>, ShellSpec>();
        FILES.listMatchingResources(manager).forEach((file, resource) -> {
            Identifier id = FILES.fileToId(file);
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElseThrow(
                    () -> new IllegalArgumentException("凝甲 " + file + "：没有 " + id + " 这种实体"));
            try (var reader = resource.openAsReader()) {
                loaded.put(type, ShellSpec.parse(id.toString(), reader.readAllAsString()));
            } catch (IOException failure) {
                throw new UncheckedIOException("凝甲 " + file + " 读不出来", failure);
            }
        });
        specs = Map.copyOf(loaded);
    }
}
