package org.dreeam.leaf.config.modules.gameplay;

import org.dreeam.leaf.config.*;
import org.dreeam.leaf.config.annotations.*;

@ConfigClassInfo(category = ConfigCategory.GAMEPLAY, name = "knockback")
public class Knockback implements ConfigModule {

    @ConfigInfo(name = "snowball-knockback-players", comments = {
        "Make snowball can knockback players.",
        "使雪球可以击退玩家."
    })
    public static boolean snowballCanKnockback = false;

    @ConfigInfo(name = "egg-knockback-players", comments = {
        "Make egg can knockback players.",
        "使鸡蛋可以击退玩家."
    })
    public static boolean eggCanKnockback = false;

    @ConfigInfo(name = "can-player-knockback-zombie", comments = {
        "Make players can knockback zombie.",
        "使玩家可以击退僵尸."
    })
    public static boolean canPlayerKnockbackZombie = true;

    @ConfigInfo(name = "old-blast-protection-explosion-knockback")
    public static boolean oldBlastProtectionKnockbackBehavior = false;

    @ConfigInfo(name = "use-legacy-tracker-ticking")
    public static boolean useLegacyTrackerTicking =  false;

    @ConfigInfo(name = "knockback-synchronization", comments = {
        "Use grounded melee knockback when stable latency indicates the player has already landed on their client.",
        "当稳定的延迟数据表明玩家已在客户端落地时，按地面状态计算近战击退。"
    })
    public static boolean knockbackSynchronization = false;
}
