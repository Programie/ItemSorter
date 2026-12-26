package com.selfcoders.itemsorter;

import java.util.*;
import org.bukkit.block.*;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.inventory.*;
import org.bukkit.Material;
import org.bukkit.Tag;

final class InventoryHelper {
    static final BlockFace[] SIDES = {BlockFace.NORTH,BlockFace.SOUTH,BlockFace.WEST,BlockFace.EAST,BlockFace.UP,BlockFace.DOWN};
    private final ItemSorter plugin;
    private final boolean single, cross, multi;
    private final int distance, limit;

    InventoryHelper(ItemSorter plugin) {
        this.plugin = plugin;
        var c = plugin.getConfig();
        single = c.getBoolean("transfer-single-item-per-interval",true);
        cross = !plugin.tasks.folia && c.getBoolean("allow-cross-world-connections");
        multi = c.getBoolean("allow-multi-chests",true);
        distance = c.getInt("max-distance",100);
        int max = c.getInt("max-multi-chests-blocks",32);
        limit = max <= 0 ? 256 : Math.min(256,max);
    }

    Block adjacent(Block b, BlockFace f) {
        return plugin.tasks.block(new Pos(b.getWorld().getName(),b.getX()+f.getModX(),b.getY()+f.getModY(),b.getZ()+f.getModZ()));
    }
    Block attached(Block sign) {
        if (!(sign.getBlockData() instanceof WallSign wall)) return null;
        return adjacent(sign,wall.getFacing().getOppositeFace());
    }
    Inventory inventory(Block b) {
        if (b == null || !(b.getState(false) instanceof Container c)) return null;
        if (b.getBlockData() instanceof org.bukkit.block.data.type.Chest chest
            && chest.getType() != org.bukkit.block.data.type.Chest.Type.SINGLE) {
            BlockFace facing = chest.getFacing();
            // 双箱的两半必须同时可访问。
            BlockFace side = switch(facing) {
                case NORTH -> BlockFace.EAST;
                case EAST -> BlockFace.SOUTH;
                case SOUTH -> BlockFace.WEST;
                default -> BlockFace.NORTH;
            };
            if (adjacent(b,chest.getType() == org.bukkit.block.data.type.Chest.Type.LEFT
                    ? side : side.getOppositeFace()) == null) return null;
        }
        return c.getInventory();
    }

    private SignData check(Link link, Block b) {
        if (b == null) return null;
        if (b.getState(false) instanceof Sign sign) {
            SignData data = new SignData(sign);
            if (data.matches(link)) return data;
        }
        plugin.index.remove(link);
        return null;
    }

    void learn(Link link, Inventory inv) {
        if (inv == null || link.source()) return;
        Set<String> remembered = null;
        for (ItemStack stack : inv.getStorageContents()) {
            if (stack == null || stack.isEmpty() || link.memory().contains(stack.getType().name())) continue;
            if (remembered == null) remembered = new HashSet<>(link.memory());
            remembered.add(stack.getType().name());
        }
        if (remembered != null) plugin.index.remember(link,remembered);
    }

    boolean transfer(Link source) {
        Block sign = plugin.tasks.block(source.pos());
        if (check(source,sign) == null) return false;
        Block origin = attached(sign);
        Inventory from = inventory(origin);
        if (from == null || from.isEmpty()) return false;
        Pos start = Pos.of(origin);
        ItemStack[] items = from.getStorageContents();
        Set<Inventory> visited = new HashSet<>();
        visited.add(from);
        for (Link target : plugin.index.group(source)) {
            if (target.source() || plugin.index.get(target.pos()) != target || !start.near(target.pos(),cross,distance > 0 && distance<Integer.MAX_VALUE ? distance+1 : distance)) continue;
            Block marker = plugin.tasks.block(target.pos());
            SignData data = check(target,marker);
            if (data == null) continue;
            Block root = attached(marker);
            if (root == null || !(root.getState(false) instanceof Container)) continue;
            Set<Block> seen = new HashSet<>();
            Deque<Block> todo = new ArrayDeque<>();
            todo.add(root); seen.add(root);
            while (!todo.isEmpty()) {
                Block b = todo.removeFirst();
                if (multi && data.multi) {
                    for (BlockFace side : SIDES) {
                        if (seen.size() >= limit) break;
                        Block next = adjacent(b,side);
                        if (next != null && next.getType() == root.getType() && seen.add(next)) todo.addLast(next);
                    }
                }
                if (!start.near(Pos.of(b),cross,distance)) continue;
                Inventory to = inventory(b);
                if (to == null || Objects.equals(from.getLocation(),to.getLocation()) || !visited.add(to)) continue;
                Set<Material> types = EnumSet.noneOf(Material.class);
                for (ItemStack stack : to.getStorageContents()) {
                    if (stack != null && !stack.isEmpty()) types.add(stack.getType());
                }
                if (data.persistent && b.equals(root)) learn(target,to);
                for (int i=0;i<items.length;i++) {
                    ItemStack item = items[i];
                    if (item == null || item.isEmpty()) continue;
                    if (!types.contains(item.getType()) && !(data.persistent && target.memory().contains(item.getType().name()))) continue;
                    if (b.getState(false) instanceof ShulkerBox && Tag.SHULKER_BOXES.isTagged(item.getType())) continue;
                    if (plugin.index.get(source.pos()) != source) return false;
                    Link current = plugin.index.get(target.pos());
                    if (current == null || !current.group().equals(source.group()) || current.source()) break;
                    if (move(from,i,to,single)) return true;
                }
            }
        }
        return false;
    }

    // 在同一区域的一次回调内完成，入箱参数和原格分离，仅扣除实际收到的数量。
    static boolean move(Inventory from,int slot,Inventory to,boolean single) {
        if (from == to || from.equals(to)) return false;
        ItemStack original = from.getItem(slot);
        if (original == null || original.isEmpty()) return false;
        int count = original.getAmount();
        int ask = single ? 1 : count;
        ItemStack offer = original.clone();
        offer.setAmount(ask);
        ItemStack leftover = to.addItem(offer).get(0);
        int sent = ask - (leftover == null ? 0 : leftover.getAmount());
        if (sent <= 0) return false;
        ItemStack rest = original.clone();
        rest.setAmount(count-sent);
        from.setItem(slot,sent == count ? null : rest);
        return true;
    }
}
