package org.dreeam.leaf.config.modules.misc;

import me.earthme.luminol.enums.EnumRegionFormat;
import me.earthme.luminol.utils.BufferedLinearRegionFileFlusher;
import org.dreeam.leaf.config.*;
import org.dreeam.leaf.config.annotations.*;

@HotReloadUnsupported
@ConfigClassInfo(category = ConfigCategory.MISC, name = "region-format", comments = {
    """
        Buffered Linear is a region format that uses zstd compression instead of zlib.
        Read Leaf docs before using!""",
    """
        Buffered Linear 是一种使用 zstd 压缩而非 ZLIB 的区域格式.
        使用前请阅读 Leaf 文档!"""
})
public class RegionFormatConfig implements ConfigModule {

    @ConfigInfo(name = "format-name", comments = {
        "Available region format names: MCA, B_LINEAR",
        "可用格式: MCA, B_LINEAR"
    })
    public static String regionFormatName = "MCA";

    @ConfigInfo(name = "compress-level")
    public static int rawCompressionLevel = 6;

    @ConfigInfo(name = "io-thread-count")
    public static int ioThreadCount = 6;

    @ConfigInfo(name = "io-flush-delay")
    public static int ioFlushDelay = -1;

    public static @DoNotLoad int compressionLevel;
    public static @DoNotLoad EnumRegionFormat regionFormat = EnumRegionFormat.MCA;
    public static @DoNotLoad BufferedLinearRegionFileFlusher blinearFlusher = null;

    public static void closeFlusherIfEnabled() {
        if (blinearFlusher != null) {
            blinearFlusher.shutdown();
        }
    }

    @Override
    public void onLoaded() {
        regionFormat = EnumRegionFormat.fromString(regionFormatName);
        if (regionFormat == EnumRegionFormat.UNKNOWN) {
            LeafConfig.LOGGER.error("Unknown region format type {}! Falling back to MCA format.", regionFormatName);
            regionFormat = EnumRegionFormat.MCA;
            return;
        }

        if (regionFormat == EnumRegionFormat.B_LINEAR) {
            final int ioFlushDelay = RegionFormatConfig.ioFlushDelay <= 0 ? 3000 : RegionFormatConfig.ioFlushDelay;
            blinearFlusher = new BufferedLinearRegionFileFlusher(ioThreadCount, 20, ioFlushDelay);

            checkCompressionLevel();
        }
    }

    private static void checkCompressionLevel() {
        compressionLevel = rawCompressionLevel;
        if (rawCompressionLevel > 22 || rawCompressionLevel < 1) {
            LeafConfig.LOGGER.error("Buffered Linear region compression level should be between 1 and 22, but got {} in config", rawCompressionLevel);
            LeafConfig.LOGGER.error("Falling back to compression level 1.");
            compressionLevel = 1;
        }
    }
}
