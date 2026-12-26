package com.selfcoders.itemsorter;

import java.util.*;

// 锁仅保护内存索引，绝不在锁内读写世界或等待磁盘。
final class Index {
    private final Map<Pos,Link> links = new HashMap<>();
    private final Map<Group,List<Link>> groups = new HashMap<>();
    private final Map<UUID,Integer> names = new HashMap<>();
    private final LinkedHashSet<Pos> rotation = new LinkedHashSet<>();
    private final Map<Pos,Long> due = new HashMap<>();
    synchronized boolean ready(Pos p,long now) { return now >= due.getOrDefault(p,0L); }
    synchronized void delay(Link l,long until) { if (links.get(l.pos()) == l) due.put(l.pos(),until); }
    private final Database db;
    private boolean stopped;

    Index(Database db, List<Link> initial) {
        this.db = db;
        for (Link l : initial) insert(l);
    }
    private void insert(Link l) {
        links.put(l.pos(),l);
        var group = groups.computeIfAbsent(l.group(), k -> {
            names.merge(l.owner(),1,Integer::sum);
            return new ArrayList<>();
        });
        int i = group.size();
        while (i > 0 && group.get(i-1).order() > l.order()) i--;
        group.add(i,l);
        if (l.source()) rotation.add(l.pos());
    }

    synchronized String create(Link l, int maxNames, int maxSigns) {
        if (stopped || db.backlog() >= 4096) return "保存队列繁忙，请稍后重试";
        if (links.containsKey(l.pos())) return "这里已有分拣牌，请先拆除旧牌";
        List<Link> group = groups.get(l.group());
        if (group == null && maxNames > 0 && names.getOrDefault(l.owner(),0) >= maxNames) return "分组数量已达上限";
        if (group != null && maxSigns > 0 && group.size() >= maxSigns) return "本组分拣牌数量已达上限";
        insert(l);
        db.mark(l.pos(),l);
        return null;
    }

    synchronized Link get(Pos p) { return links.get(p); }
    synchronized List<Link> group(Link l) { return List.copyOf(groups.getOrDefault(l.group(),List.of())); }
    synchronized int size() { return links.size(); }
    synchronized int sources() { return rotation.size(); }
    synchronized Link next() {
        if (rotation.isEmpty()) return null;
        Pos p = rotation.removeFirst();
        rotation.addLast(p);
        return links.get(p);
    }

    synchronized boolean remember(Link l, Set<String> items) {
        if (stopped || links.get(l.pos()) != l || db.backlog() >= 4096) return false;
        if (l.memory().equals(items)) return true;
        Link updated = l.withMemory(items);
        var group = groups.get(l.group());
        group.set(group.indexOf(l),updated);
        links.put(l.pos(),updated);
        db.mark(l.pos(),updated);
        return true;
    }

    synchronized void remove(Link l) {
        if (stopped || !links.remove(l.pos(),l)) return;
        rotation.remove(l.pos()); due.remove(l.pos());
        var group = groups.get(l.group());
        group.remove(l);
        if (group.isEmpty()) {
            groups.remove(l.group());
            names.compute(l.owner(),(k,n) -> n == 1 ? null : n-1);
        }
        db.mark(l.pos(),null);
    }

    synchronized int unlink(String who, String name) {
        var found = links.values().stream().filter(l -> l.player().equalsIgnoreCase(who)
            && l.name().equalsIgnoreCase(name)).toList();
        found.forEach(this::remove);
        return found.size();
    }
    synchronized void stop() {
        stopped = true;
        links.clear(); groups.clear(); names.clear(); rotation.clear(); due.clear();
    }
}
