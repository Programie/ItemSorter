package com.selfcoders.itemsorter;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

final class ItemTransferTask {
    private final ItemSorter plugin;
    private final int interval, budget;
    final boolean folia;
    private final Map<Pos,ScheduledTask> running = new ConcurrentHashMap<>();

    private volatile long tick;
    private volatile boolean closed;
    private ScheduledTask timer;

    ItemTransferTask(ItemSorter plugin) {
        this.plugin = plugin;
        boolean detected;
        try { Class.forName("io.papermc.paper.threadedregions.RegionizedServer"); detected = true; }
        catch (ClassNotFoundException e) { detected = false; }
        folia = detected;
        interval = Math.max(1,plugin.getConfig().getInt("transfer-interval",10));
        budget = Math.clamp(plugin.getConfig().getInt("sources-per-tick",8),1,64);
    }

    void start() {
        timer = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin,t -> pulse(),1,1);
    }
    private void pulse() {
        tick++;
        int total = plugin.index.sources();
        int count = Math.min(budget,total);
        for (int i=0;i<count && !closed && running.size()<256;i++) {
            Link l = plugin.index.next();
            if (l == null || !plugin.index.ready(l.pos(),tick)) continue;
            schedule(l);
        }
    }
    boolean owned(World world, int x, int z) {
        return (folia ? Bukkit.isOwnedByCurrentRegion(world,x>>4,z>>4) : Bukkit.isPrimaryThread())
            && world.isChunkLoaded(x>>4,z>>4);
    }
    Block block(Pos p) {
        World w = Bukkit.getWorld(p.world());
        if (w == null || !owned(w,p.x(),p.z()) || p.y()<w.getMinHeight() || p.y()>=w.getMaxHeight()) return null;
        return w.getBlockAt(p.x(),p.y(),p.z());
    }
    private void schedule(Link link) {
        Pos p = link.pos();
        World w = Bukkit.getWorld(p.world());
        if (w == null || !w.isChunkLoaded(p.x()>>4,p.z()>>4)) {
            plugin.index.delay(link,tick+100);
            return;
        }
        running.computeIfAbsent(p,k -> Bukkit.getRegionScheduler().runDelayed(plugin,w,p.x()>>4,p.z()>>4,t -> {
            try {
                if (!closed && plugin.index.get(k) == link) {
                    boolean moved = plugin.inventory.transfer(link);
                    plugin.index.delay(link,tick + (moved ? interval : Math.max(interval,40)) - 1);
                }
            } finally { running.remove(k,t); }
        },1));
    }

    void stop() {
        closed = true;
        if (timer != null) timer.cancel();
        running.values().forEach(ScheduledTask::cancel);
        running.clear();
    }
}
