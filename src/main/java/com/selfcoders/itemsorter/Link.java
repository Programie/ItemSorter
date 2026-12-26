package com.selfcoders.itemsorter;

import java.util.*;
import org.bukkit.block.Block;

record Pos(String world, int x, int y, int z) {
    static Pos of(Block b) { return new Pos(b.getWorld().getName(), b.getX(), b.getY(), b.getZ()); }
    boolean near(Pos other, boolean cross, int max) {
        if (!world.equals(other.world)) return cross;
        double a = x - (double) other.x, b = y - (double) other.y, c = z - (double) other.z;
        return max <= 0 || a*a + b*b + c*c <= (double) max * max;
    }
}

record Group(UUID owner, String name) {
    Group { name = name.toLowerCase(Locale.ROOT); }
}

record Link(Pos pos, UUID owner, String player, String name, boolean source, int order, Set<String> memory) {
    Link { memory = Set.copyOf(memory); }
    Group group() { return new Group(owner, name); }
    Link withMemory(Set<String> items) { return new Link(pos, owner, player, name, source, order, items); }
}
