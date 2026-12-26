package com.selfcoders.itemsorter;

import java.util.*;
import org.bukkit.Material;
import org.bukkit.block.Sign;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import net.kyori.adventure.text.Component;

final class CommandHandler implements TabExecutor {
    private final ItemSorter plugin;
    CommandHandler(ItemSorter plugin) { this.plugin = plugin; }

    static boolean owner(Player p, Link l) {
        return p.getUniqueId().equals(l.owner()) || p.hasPermission("itemsorter.destroyAny");
    }
    static void show(Player p, Link l) {
        Component text = Component.text("已记住 "+l.memory().size()+" 种物品");
        for (String key : new TreeSet<>(l.memory())) {
            Material m = Material.getMaterial(key);
            text = text.append(Component.text(" · ")).append(m==null ? Component.text(key) : Component.translatable(m.translationKey()));
        }
        p.sendMessage(text);
    }

    @Override public boolean onCommand(CommandSender s,Command cmd,String label,String[] a) {
        String verb = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        switch (verb) {
            case "自检" -> {
                if (!s.hasPermission("itemsorter.command")) { s.sendMessage("§c需要管理员权限"); return true; }
                // 仅使用临时背包，不接触玩家或世界中的容器。
                var from = org.bukkit.Bukkit.createInventory(null,9);
                var to = org.bukkit.Bukkit.createInventory(null,9);
                from.setItem(2,new org.bukkit.inventory.ItemStack(Material.IRON_INGOT,64));
                for (int i=0;i<9;i++) to.setItem(i,new org.bukkit.inventory.ItemStack(Material.IRON_INGOT,i==8?61:64));
                boolean ok = InventoryHelper.move(from,2,to,false) && from.getItem(2).getAmount()==61
                    && to.getItem(8).getAmount()==64 && !InventoryHelper.move(from,2,to,false);
                to.setItem(0,null);
                ok &= InventoryHelper.move(from,2,to,true) && from.getItem(2).getAmount()==60 && to.getItem(0).getAmount()==1;
                s.sendMessage("啾啾分拣 · 半满箱、满箱及单件搬运自检"+(ok?"通过":"失败")+"，区域调度："+plugin.tasks.folia);
            }
            case "解绑","remove-signs" -> {
                if (!s.hasPermission("itemsorter.command")) s.sendMessage("§c只有管理员可以解绑分组");
                else if (a.length < 3) s.sendMessage("§e用法 /jjitem 解绑 玩家 分组名");
                else s.sendMessage("§a已解除 "+plugin.index.unlink(a[1],String.join(" ",Arrays.copyOfRange(a,2,a.length)))+" 张牌的绑定，箱内物品保持不变");
            }
            case "记忆","persistent" -> memory(s,a);
            default -> {
                s.sendMessage("§b啾啾分拣 §8· §f使用说明\n§7在容器侧面贴牌，第一行写 §e[投料箱] §7或 §a[储存箱]"+
                    "\n§7第二行填写相同分组名，第三行留空。储存箱先放样品。\n§7第四行可选 §f记忆,连箱,顺序:1 §7数字小的优先"+
                    "\n§b/jjitem 记忆 列表｜添加｜移除｜清空 §7增删时附物品编号");
                if (s.hasPermission("itemsorter.command")) s.sendMessage("§e/jjitem 解绑 玩家 分组名 §7当前共 "+plugin.index.size()+" 张牌");
            }
        }
        return true;
    }

    private void memory(CommandSender s,String[] a) {
        if (!(s instanceof Player p)) { s.sendMessage("请在游戏中对准储存牌操作"); return; }
        if (!p.hasPermission("itemsorter.persistent")) { p.sendMessage("§c没有管理记忆的权限"); return; }
        var b = p.getTargetBlockExact(5);
        Link l = b==null ? null : plugin.index.get(Pos.of(b));
        if (l==null || l.source() || !(b.getState(false) instanceof Sign sign) || !new SignData(sign).persistent) {
            p.sendMessage("§e请对准五格内第四行写有“记忆”的储存牌"); return;
        }
        if (!owner(p,l)) { p.sendMessage("§c只能管理自己的分拣牌"); return; }
        String sub = a.length>1 ? a[1].toLowerCase(Locale.ROOT) : "列表";
        Set<String> set = new HashSet<>(l.memory());
        switch (sub) {
            case "列表","list" -> { show(p,l); return; }
            case "清空","clear" -> set.clear();
            case "添加","add","移除","remove" -> {
                Material m = a.length==3 ? Material.matchMaterial(a[2]) : null;
                if (m==null || !m.isItem() || m.isAir()) { p.sendMessage("§e请填写有效物品编号，例如 minecraft:iron_ingot"); return; }
                if (sub.equals("添加") || sub.equals("add")) set.add(m.name()); else set.remove(m.name());
            }
            default -> { p.sendMessage("§e可用操作为列表、添加、移除、清空"); return; }
        }
        if (plugin.index.remember(l,set)) p.sendMessage("§a记忆已更新，共 "+set.size()+" 种。箱中现有物品会再次被记住。");
        else p.sendMessage("§c记录已变化或正在保存，请重试");
    }

    @Override public List<String> onTabComplete(CommandSender s,Command cmd,String label,String[] a) {
        if (a.length==0) return List.of();
        List<String> choices = new ArrayList<>();
        if (a.length==1) {
            choices.addAll(List.of("帮助","记忆"));
            if (s.hasPermission("itemsorter.command")) choices.addAll(List.of("解绑","自检"));
        } else if (a[0].equals("记忆") || a[0].equalsIgnoreCase("persistent")) {
            if (a.length==2) choices.addAll(List.of("列表","添加","移除","清空"));
            if (a.length==3) for (Material m : Material.values())
                if (!m.isLegacy() && m.isItem() && !m.isAir()) choices.add(m.name().toLowerCase(Locale.ROOT));
        }
        String prefix = a[a.length-1].toLowerCase(Locale.ROOT);
        return choices.stream().filter(x -> x.startsWith(prefix)).limit(80).toList();
    }
}
