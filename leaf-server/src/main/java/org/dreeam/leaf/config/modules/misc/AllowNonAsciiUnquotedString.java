package org.dreeam.leaf.config.modules.misc;

import org.dreeam.leaf.config.*;
import org.dreeam.leaf.config.annotations.*;

@ConfigClassInfo(category = ConfigCategory.MISC)
public class AllowNonAsciiUnquotedString implements ConfigModule {

    @ConfigInfo(name = "allow-non-ascii-unquoted-string", comments = {
        "Allow non-ASCII characters in unquoted command arguments.",
        "允许命令参数的无引号字符串中使用非 ASCII 字符."
    })
    public static boolean enabled = false;
}
