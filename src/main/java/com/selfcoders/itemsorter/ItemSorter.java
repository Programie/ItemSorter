package com.selfcoders.itemsorter;

import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.event.HandlerList;
import java.util.Objects;

public final class ItemSorter extends JavaPlugin {
    Index index;
    ItemTransferTask tasks;
    InventoryHelper inventory;
    private Database db;

    @Override public void onEnable() {
        saveDefaultConfig();
        try {
            db = new Database(getDataFolder().toPath().resolve("database.db"),getLogger());
            index = new Index(db,db.read());
            tasks = new ItemTransferTask(this);
            inventory = new InventoryHelper(this);
            getServer().getPluginManager().registerEvents(new EventListener(this),this);
            var cmd = Objects.requireNonNull(getCommand("jiujiuitem"));
            CommandHandler handler = new CommandHandler(this);
            cmd.setExecutor(handler);
            cmd.setTabCompleter(handler);
            tasks.start();
            getLogger().info("啾啾分拣已启动，已载入 " + index.size() + " 张分拣牌，区域调度：" + tasks.folia);
        } catch (Exception e) {
            getLogger().log(java.util.logging.Level.SEVERE,"初始化分拣系统失败",e);
            getServer().getPluginManager().disablePlugin(this);
        }
    }
    @Override public void onDisable() {
        HandlerList.unregisterAll(this);
        if (tasks != null) tasks.stop();
        if (index != null) index.stop();
        if (db != null) db.close();
    }
}
