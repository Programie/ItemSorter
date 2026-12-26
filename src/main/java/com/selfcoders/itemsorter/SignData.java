package com.selfcoders.itemsorter;

import org.bukkit.ChatColor;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;

final class SignData {
    final boolean source, target;
    final String name, player;
    boolean multi, persistent;
    int order;
    SignData(Sign sign) { this(sign.getSide(Side.FRONT).getLines()); }
    SignData(String[] lines) {
        String tag = ChatColor.stripColor(lines[0]).trim();
        source = tag.equals("[投料箱]") || tag.equalsIgnoreCase("[ItemSource]");
        target = tag.equals("[储存箱]") || tag.equalsIgnoreCase("[ItemTarget]");
        name = ChatColor.stripColor(lines[1]).trim();
        player = ChatColor.stripColor(lines[2]).trim();
        for (String raw : ChatColor.stripColor(lines[3]).replace('：',':').split("[,，]")) {
            String[] pair = raw.trim().split(":",2);
            switch (pair[0]) {
                case "连箱", "mc" -> multi = true;
                case "记忆", "p" -> persistent = true;
                case "顺序", "o" -> {
                    if (pair.length > 1) try { order = Integer.parseInt(pair[1].trim()); }
                    catch (NumberFormatException ignored) { order = 0; }
                }
            }
        }
    }
    boolean matches(Link link) {
        return (link.source() ? source : target) && name.equalsIgnoreCase(link.name())
            && player.equalsIgnoreCase(link.player());
    }
}
