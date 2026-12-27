package org.dreeam.leaf.config.modules.misc;

import org.dreeam.leaf.config.*;
import org.dreeam.leaf.config.annotations.*;

import java.util.Locale;

@ConfigClassInfo(category = ConfigCategory.MISC, name = "gui")
public class ServerGui implements ConfigModule {

    @ConfigInfo(name = "theme", comments = {
        "GUI theme: system, dark, or light.",
        "GUI 主题：system 跟随系统，dark 强制深色，light 强制浅色。"
    })
    public static String rawTheme = "system";

    public static @DoNotLoad String theme = "system";

    @Override
    public void onLoaded() {
        String configuredTheme = rawTheme.trim().toLowerCase(Locale.ROOT);
        theme = switch (configuredTheme) {
            case "system", "dark", "light" -> configuredTheme;
            default -> {
                LeafConfig.LOGGER.warn("Unknown GUI theme '{}', using system. Expected system, dark, or light.", configuredTheme);
                yield "system";
            }
        };
    }
}
