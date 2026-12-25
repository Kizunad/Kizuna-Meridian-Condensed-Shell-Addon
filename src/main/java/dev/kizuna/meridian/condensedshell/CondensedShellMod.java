package dev.kizuna.meridian.condensedshell;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;

/** 入口：读数据、挂到伤害上、按时补甲。 */
public final class CondensedShellMod implements ModInitializer {
    public static final String ID = "meridian_condensed_shell";

    static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(ID, path);
    }

    @Override
    public void onInitialize() {
        ShellCatalog.register();
        CondensedShells.register();
    }
}
