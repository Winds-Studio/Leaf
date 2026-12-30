package org.dreeam.leaf.command.subcommands;

import ca.spottedleaf.common.time.TickData;
import net.kyori.adventure.text.Component;
import net.minecraft.server.MinecraftServer;
import org.dreeam.leaf.command.LeafCommand;
import org.dreeam.leaf.command.PermissionedLeafSubcommand;
import org.dreeam.leaf.config.modules.async.SparklyPaperParallelWorldTicking;
import org.bukkit.command.CommandSender;
import org.bukkit.permissions.PermissionDefault;

import java.text.DecimalFormat;
import java.util.Collections;
import java.util.List;

import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.format.NamedTextColor.*;

public final class MSPTCommand extends PermissionedLeafSubcommand {

    public static final String LITERAL_ARGUMENT = "mspt";
    public static final String PERM = LeafCommand.BASE_PERM + "." + LITERAL_ARGUMENT;
    private static final DecimalFormat DF = new DecimalFormat("########0.0");
    private static final Component SLASH = text("/");
    private static final Component LEGEND = text("(avg/min/max)", YELLOW);
    private static final Component NA = text("N/A", GRAY);
    private static final Times NO_DATA = new Times(NA, NA, NA);

    public MSPTCommand() {
        super(PERM, PermissionDefault.TRUE);
    }

    @Override
    public boolean execute(final CommandSender sender, final String subCommand, final String[] args) {
        if (!SparklyPaperParallelWorldTicking.enabled) {
            sender.sendMessage(text("Per-world MSPT tracking is only available when parallel world ticking is enabled.", RED));
            sender.sendMessage(text("Please enable it in your Leaf configuration to use this command.", GRAY));
            return true;
        }

        MinecraftServer server = MinecraftServer.getServer();
        if (args.length > 0 && args[0].equalsIgnoreCase("compact")) {
            sender.sendMessage(eval(server.tickTimes5s).line("Server: ", GOLD));
            for (net.minecraft.server.level.ServerLevel level : server.getAllLevels()) {
                sender.sendMessage(eval(level.tickTimes5s.getTimes()).line(level.getWorld().getName() + ": ", GOLD));
            }
            return true;
        }

        sender.sendMessage(text("━━━━━━━━━━━━━ ", GOLD)
            .append(text("MSPT Statistics", YELLOW))
            .append(text(" ━━━━━━━━━━━━━", GOLD)));
        sendStats(sender, text("Server tick times ", GOLD).append(LEGEND), GOLD,
            eval(server.tickTimes5s), eval(server.tickTimes10s), eval(server.tickTimes1m));
        sender.sendMessage(Component.empty());
        sender.sendMessage(text("World-specific tick times ", GOLD).append(LEGEND));

        boolean multipleWorlds = server.levelKeys().size() > 1;
        for (net.minecraft.server.level.ServerLevel level : server.getAllLevels()) {
            sendStats(sender, text("➤ ", YELLOW).append(text(level.getWorld().getName(), GOLD)), GRAY,
                eval(level.tickTimes5s.getTimes()), eval(level.tickTimes10s.getTimes()), eval(level.tickTimes1m.getTimes()));
            if (multipleWorlds) {
                sender.sendMessage(Component.empty());
            }
        }
        return true;
    }

    private static void sendStats(CommandSender sender, Component header, net.kyori.adventure.text.format.NamedTextColor color,
                                  Times times5s, Times times10s, Times times1m) {
        sender.sendMessage(header);
        sender.sendMessage(times5s.line("  5s: ", color));
        sender.sendMessage(times10s.line(" 10s: ", color));
        sender.sendMessage(times1m.line(" 60s: ", color));
    }

    private record Times(Component avg, Component min, Component max) {
        Component line(String label, net.kyori.adventure.text.format.NamedTextColor color) {
            return text().content(label).color(color)
                .append(avg).append(SLASH).append(min).append(SLASH).append(max)
                .build();
        }
    }

    private static Times eval(long[] times) {
        long min = Integer.MAX_VALUE;
        long max = 0L;
        long total = 0L;
        int count = 0;

        for (long value : times) {
            if (value > 0L) {
                count++;
                if (value < min) min = value;
                if (value > max) max = value;
                total += value;
            }
        }

        if (count == 0) {
            return NO_DATA;
        }
        return formatTimes((double) total / count, min, max);
    }

    private static Times eval(TickData tickData) {
        TickData.TickReportData reportData = tickData.generateTickReport(null, System.nanoTime(), MinecraftServer.getServer().tickRateManager().nanosecondsPerTick());
        if (reportData == null) {
            return formatTimes(0.0, 0.0, 0.0);
        }
        var segment = reportData.timePerTickData().segmentAll();
        return formatTimes(segment.average(), segment.least(), segment.greatest());
    }

    private static Times formatTimes(double avg, double min, double max) {
        return new Times(getColoredValue(avg), getColoredValue(min), getColoredValue(max));
    }

    private static Component getColoredValue(double nanos) {
        double value = nanos * 1.0E-6D;
        return text(DF.format(value) + "ms",
            value >= 50 ? RED :
                value >= 40 ? YELLOW :
                    value >= 30 ? GOLD :
                        value >= 20 ? GREEN :
                            AQUA);
    }

    @Override
    public List<String> tabComplete(final CommandSender sender, final String subCommand, final String[] args) {
        if (!SparklyPaperParallelWorldTicking.enabled) {
            return Collections.emptyList();
        }

        if (args.length == 1) {
            return Collections.singletonList("compact");
        }

        return Collections.emptyList();
    }
}
