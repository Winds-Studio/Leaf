package org.dreeam.leaf.config.modules.network;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;

public class PluginMessageChannelLimit extends ConfigModule {

    private static final int PAPER_DEFAULT = 128;

    public static int limit = PAPER_DEFAULT;
    public String basePath() {
        return ConfigCategory.NETWORK.basePath();
    }

    @Override
    public void onLoaded() {
        limit = globalConfig.getInt(basePath() + ".plugin-message-channel-limit", PAPER_DEFAULT, globalConfig.pickStringRegionBased(
            """
                Maximum amount of custom plugin message channels a single client is
                allowed to register after joining. Paper's default is 128, which is
                easily exceeded by clients running a large mod pack - every mod may
                register one or more channels - and the login is then aborted with
                "Cannot register channel. Too many channels registered!".
                Set to 0 to disable the check entirely (same as Paper's
                -Dpaper.disableChannelLimit). Requires a restart.""",
            """
                单个客户端加入后允许注册的自定义插件消息通道数量上限.
                Paper 默认为 128, 在安装了较多 mod 的客户端上很容易超限
                (每个 mod 可能注册一个或多个通道), 随后登录会以
                "Cannot register channel. Too many channels registered!" 中断.
                设为 0 表示完全不检查 (等同 -Dpaper.disableChannelLimit).
                修改后需要重启."""));

        applyToSystemProperties();
    }

    private static void applyToSystemProperties() {
        if (limit == 0) {
            System.setProperty("paper.disableChannelLimit", "true");
        } else if (limit > 0 && limit != PAPER_DEFAULT) {
            System.setProperty("paper.pluginMessageChannelLimit", Integer.toString(limit));
        }
    }
}