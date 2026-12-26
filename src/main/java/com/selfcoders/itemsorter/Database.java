package com.selfcoders.itemsorter;

import java.nio.file.Path;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Logger;

// 仅启动时读库。运行中按坐标合并变更，单一写线程按批提交。
final class Database implements AutoCloseable {
    private final Connection db;
    private final Logger log;
    private final ScheduledExecutorService writer = Executors.newSingleThreadScheduledExecutor(
        Thread.ofPlatform().daemon().name("JiuJiuItem-SQLite").factory());
    private final ConcurrentMap<Pos, Optional<Link>> pending = new ConcurrentHashMap<>();

    Database(Path file, Logger log) throws Exception {
        this.log = log;
        Class.forName("org.sqlite.JDBC");
        db = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (Statement s = db.createStatement()) {
            s.execute("PRAGMA busy_timeout=1500");
            try (ResultSet r = s.executeQuery("PRAGMA user_version")) {
                if (r.next() && r.getInt(1) > 6) throw new SQLException("数据库版本过高");
            }
            s.execute("CREATE TABLE IF NOT EXISTS links(id INTEGER PRIMARY KEY AUTOINCREMENT,uuid TEXT,player TEXT COLLATE NOCASE,name TEXT COLLATE NOCASE,type TEXT COLLATE NOCASE,`order` INTEGER,world TEXT,x INTEGER,y INTEGER,z INTEGER)");
            s.execute("CREATE UNIQUE INDEX IF NOT EXISTS location ON links(world,x,y,z)");
            s.execute("CREATE TABLE IF NOT EXISTS persistent_items(world TEXT,x INTEGER,y INTEGER,z INTEGER,material TEXT,PRIMARY KEY(world,x,y,z,material))");
            s.execute("PRAGMA user_version=6");
        } catch (SQLException e) { db.close(); throw e; }
        writer.scheduleWithFixedDelay(this::flush, 250, 250, TimeUnit.MILLISECONDS);
    }

    private static Pos key(ResultSet r) throws SQLException {
        return new Pos(r.getString("world"),r.getInt("x"),r.getInt("y"),r.getInt("z"));
    }

    List<Link> read() throws SQLException {
        Map<Pos, Set<String>> memory = new HashMap<>();
        List<Link> result = new ArrayList<>();
        try (Statement s = db.createStatement()) {
            try (ResultSet r = s.executeQuery("SELECT * FROM persistent_items")) {
                while (r.next()) memory.computeIfAbsent(key(r), k -> new HashSet<>()).add(r.getString("material"));
            }
            try (ResultSet r = s.executeQuery("SELECT * FROM links ORDER BY id")) {
                while (r.next()) {
                    Pos p = key(r);
                    result.add(new Link(p, UUID.fromString(r.getString("uuid")), r.getString("player"),
                        r.getString("name"), "source".equalsIgnoreCase(r.getString("type")), r.getInt("order"),
                        memory.getOrDefault(p,Set.of())));
                }
            }
        }
        return result;
    }

    void mark(Pos pos, Link link) { pending.put(pos, Optional.ofNullable(link)); }
    int backlog() { return pending.size(); }
    private static void bind(PreparedStatement s, Pos p) throws SQLException {
        s.setString(1,p.world()); s.setInt(2,p.x()); s.setInt(3,p.y()); s.setInt(4,p.z());
    }

    boolean flush() {
        if (pending.isEmpty()) return true;
        Map<Pos,Optional<Link>> batch = new HashMap<>();
        for (var e : pending.entrySet()) {
            batch.put(e.getKey(),e.getValue());
            if (batch.size() == 256) break;
        }
        try {
            db.setAutoCommit(false);
            try (var del = db.prepareStatement("DELETE FROM links WHERE world=? AND x=? AND y=? AND z=?");
                 var clear = db.prepareStatement("DELETE FROM persistent_items WHERE world=? AND x=? AND y=? AND z=?");
                 var add = db.prepareStatement("INSERT INTO links(world,x,y,z,uuid,player,name,type,`order`) VALUES(?,?,?,?,?,?,?,?,?)");
                 var save = db.prepareStatement("INSERT INTO persistent_items(world,x,y,z,material) VALUES(?,?,?,?,?)")) {
                for (var entry : batch.entrySet()) {
                    Pos p = entry.getKey();
                    bind(del,p); del.executeUpdate();
                    bind(clear,p); clear.executeUpdate();
                    Link l = entry.getValue().orElse(null);
                    if (l == null) continue;
                    bind(add,p);
                    add.setString(5,l.owner().toString()); add.setString(6,l.player()); add.setString(7,l.name());
                    add.setString(8,l.source() ? "source" : "target"); add.setInt(9,l.order()); add.executeUpdate();
                    for (String m : l.memory()) {
                        bind(save,p); save.setString(5,m); save.executeUpdate();
                    }
                }
                db.commit();
            } catch (SQLException e) { db.rollback(); throw e; }
            finally { db.setAutoCommit(true); }
            batch.forEach((pos,value) -> pending.remove(pos,value));
            return true;
        } catch (SQLException e) {
            log.severe("保存分拣记录失败，将重试：" + e.getMessage());
            return false;
        }
    }

    public void close() {
        writer.execute(() -> {
            try (db) {
                while (!pending.isEmpty() && flush()) { }
                if (!pending.isEmpty()) log.severe("尚未写入的分拣记录：" + pending.size());
            } catch (SQLException e) { log.severe("关闭数据库失败：" + e.getMessage()); }
        });
        writer.shutdown();
        try {
            if (!writer.awaitTermination(8, TimeUnit.SECONDS)) log.severe("等待数据库关闭超时");
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
