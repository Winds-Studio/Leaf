package org.dreeam.leaf.config.modules.gameplay;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigClassInfo;
import org.dreeam.leaf.config.annotations.ConfigInfo;

@ConfigClassInfo(category = ConfigCategory.GAMEPLAY, name = "player")
public class PlayerTracking implements ConfigModule {

    @ConfigInfo(name = "update-players-every-tick", comments = {
        "Check player movement every tick instead of every two ticks. This can significantly increase outbound bandwidth.",
        "每刻检查一次玩家移动，而不是每两刻一次。这可能会显著增加出站带宽占用。"
    })
    public static boolean updatePlayersEveryTick = false;
}
