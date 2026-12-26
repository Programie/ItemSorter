package com.selfcoders.itemsorter;

import java.util.*;
import org.bukkit.block.*;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;

final class EventListener implements Listener {
    private final ItemSorter plugin;
    private final int maxNames,maxSigns;
    EventListener(ItemSorter plugin) {
        this.plugin = plugin;
        maxNames = plugin.getConfig().getInt("max-names-per-player",32);
        maxSigns = plugin.getConfig().getInt("max-signs-per-name",64);
    }

    private void reject(SignChangeEvent event,String why) {
        event.setCancelled(true);
        event.getPlayer().sendMessage("§c分拣牌设置失败 · " + why);
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void write(SignChangeEvent e) {
        SignData d = new SignData(e.getLines());
        if (plugin.index.get(Pos.of(e.getBlock())) != null) { reject(e,"请先拆除旧牌"); return; }
        if (!d.source && !d.target) return;
        Player p = e.getPlayer();
        if (!p.hasPermission("itemsorter.create") || (d.persistent && !p.hasPermission("itemsorter.persistent"))) {
            reject(e,"没有创建此分拣牌的权限"); return;
        }
        if (e.getSide()!=Side.FRONT || plugin.inventory.inventory(plugin.inventory.attached(e.getBlock()))==null) {
            reject(e,"请把普通墙牌贴在容器侧面，在正面填写"); return;
        }
        if (d.name.isBlank()) { reject(e,"请在第二行填写分组名"); return; }
        e.setLine(0,d.source ? "§3[投料箱]" : "§2[储存箱]");
        e.setLine(1,d.name);
        e.setLine(2,p.getName());
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void register(SignChangeEvent e) {
        SignData d = new SignData(e.getLines());
        if (!d.source && !d.target) return;
        Player p = e.getPlayer();
        Link link = new Link(Pos.of(e.getBlock()),p.getUniqueId(),p.getName(),d.name,d.source,d.order,Set.of());
        String error = plugin.index.create(link,maxNames,maxSigns);
        if (error != null) { p.sendMessage("§c未绑定 · "+error+"，请拆牌后重试"); return; }
        if (d.persistent) plugin.inventory.learn(link,plugin.inventory.inventory(plugin.inventory.attached(e.getBlock())));
        p.sendMessage("§b啾啾分拣 §8· §f"+d.name+" §a已绑定"+(d.source?"投料箱":"储存箱")+" §7共 "+plugin.index.group(link).size()+" 张牌");
    }

    private List<Link> affected(Block b) {
        List<Link> result = new ArrayList<>();
        Link direct = plugin.index.get(Pos.of(b));
        if (direct != null) result.add(direct);
        if (plugin.index.size()==0 || !b.getType().isBlock()) return result;
        for (BlockFace side : InventoryHelper.SIDES) {
            if (side.getModY()!=0) continue;
            Pos pos = new Pos(b.getWorld().getName(),b.getX()+side.getModX(),b.getY(),b.getZ()+side.getModZ());
            Link l = plugin.index.get(pos);
            if (l == null) continue;
            Block marker = plugin.tasks.block(pos);
            if (marker != null && b.equals(plugin.inventory.attached(marker))) result.add(l);
        }
        return result;
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void protect(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (p.hasPermission("itemsorter.destroyAny")) return;
        for (Link l : affected(e.getBlock())) {
            if (!l.owner().equals(p.getUniqueId()) || !p.hasPermission("itemsorter.create")) {
                e.setCancelled(true);
                p.sendMessage("§c你没有权限拆除这组分拣牌或容器");
                return;
            }
        }
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void broken(BlockBreakEvent e) { affected(e.getBlock()).forEach(plugin.index::remove); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void explode(EntityExplodeEvent e) { for (Block b : e.blockList()) affected(b).forEach(plugin.index::remove); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void explode(BlockExplodeEvent e) { for (Block b : e.blockList()) affected(b).forEach(plugin.index::remove); }

    @EventHandler
    public void info(PlayerInteractEvent e) {
        if (e.getHand()!=EquipmentSlot.HAND || e.getClickedBlock()==null) return;
        Link l = plugin.index.get(Pos.of(e.getClickedBlock()));
        if (l == null) return;
        if (e.getAction()==Action.RIGHT_CLICK_BLOCK) e.setUseInteractedBlock(Event.Result.DENY);
        var group = plugin.index.group(l);
        long sources = group.stream().filter(Link::source).count();
        e.getPlayer().sendMessage("§b啾啾分拣 §8· §f"+l.name()+" §7归属 "+l.player()+"\n§6投料箱 "+sources+
            " §a储存箱 "+(group.size()-sources)+" §7顺序 "+l.order()+" §7仅处理已加载的可达容器");
        if (!l.memory().isEmpty() && CommandHandler.owner(e.getPlayer(),l)) CommandHandler.show(e.getPlayer(),l);
    }

    @EventHandler
    public void close(InventoryCloseEvent e) {
        if (plugin.index.size()==0 || e.getInventory().getLocation()==null) return;
        InventoryHolder h = e.getInventory().getHolder(false);
        if (h instanceof DoubleChest doubleChest) {
            learn(doubleChest.getLeftSide(false)); learn(doubleChest.getRightSide(false));
        } else learn(h);
    }
    private void learn(InventoryHolder holder) {
        if (!(holder instanceof Container c)) return;
        Block b = c.getBlock();
        if (!plugin.tasks.owned(b.getWorld(),b.getX(),b.getZ())) return;
        for (Link l : affected(b)) {
            Block sign = plugin.tasks.block(l.pos());
            if (!l.source() && sign!=null && sign.getState(false) instanceof Sign s && new SignData(s).persistent)
                plugin.inventory.learn(l,plugin.inventory.inventory(b));
        }
    }
}
