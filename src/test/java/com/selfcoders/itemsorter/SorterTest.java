package com.selfcoders.itemsorter;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.bukkit.inventory.*;
import java.util.*;
import java.nio.file.Path;
import java.util.logging.Logger;
import java.util.concurrent.*;

class SorterTest {
    @TempDir Path folder;
    final UUID id = UUID.randomUUID();
    Link sample(int x, boolean source) {
        return new Link(new Pos("world",x,60,0),id,"Alex","矿石",source,x,Set.of());
    }
    Database open() throws Exception { return new Database(folder.resolve("database.db"),Logger.getAnonymousLogger()); }

    @Test void tags() {
        var cn = new SignData(new String[]{"[储存箱]","矿石","Alex","记忆，连箱,顺序：3"});
        var en = new SignData(new String[]{"[ItemTarget]","矿石","Alex","p,mc,o:3"});
        for (SignData data : List.of(cn,en)) {
            assertTrue(data.target && data.persistent && data.multi && data.matches(sample(3,false)));
            assertEquals(3,data.order);
        }
        assertTrue(new SignData(new String[]{"[ItemSource]","矿石","Alex",""}).matches(sample(0,true)));
    }

    @Test void limits() {
        Pos a = sample(-3,true).pos();
        assertTrue(a.near(sample(2,false).pos(),false,5));
        assertFalse(a.near(sample(3,false).pos(),false,5));
        assertFalse(a.near(new Pos("other",0,0,0),false,0));
        assertTrue(a.near(new Pos("other",0,0,0),true,0));
    }

    @Test void reload() throws Exception {
        Link s=sample(0,true), t=sample(1,false);
        try (Database db=open()) {
            Index i=new Index(db,db.read());
            assertNull(i.create(t,1,2)); assertNull(i.create(s,1,2));
            assertNotNull(i.create(sample(2,false),1,2));
            assertEquals(s,i.group(t).getFirst());
            assertTrue(i.remember(t,Set.of("IRON_INGOT")));
            assertFalse(i.remember(t,Set.of("DIRT")));
            i.delay(s,500); assertFalse(i.ready(s.pos(),30));
            i.remove(s); i.delay(s,600);
            assertTrue(i.ready(s.pos(),30)); assertNull(i.next());
            i.stop();
        }
        try (Database db=open()) {
            Index i=new Index(db,db.read());
            assertEquals(Set.of("IRON_INGOT"),i.get(t.pos()).memory());
            assertEquals(1,i.unlink("alex","矿石"));
        }
        try (Database db=open()) { assertTrue(db.read().isEmpty()); }
    }

    @Test void concurrentChurn() throws Exception {
        try (Database db=open()) {
            Index i=new Index(db,List.of());
            try (var pool=Executors.newFixedThreadPool(8)) {
                List<Future<?>> tasks=new ArrayList<>();
                for (int n=0;n<8;n++) {
                    Link s=sample(n,true);
                    tasks.add(pool.submit(() -> {
                        for (int t=0;t<2000;t++) {
                            assertNull(i.create(s,0,0)); i.next(); i.delay(s,900); i.remove(s);
                        }
                    }));
                }
                for (var task : tasks) task.get(15,TimeUnit.SECONDS);
            }
            assertEquals(0,i.size()); assertEquals(0,i.sources()); assertTrue(db.backlog()<=8);
        }
        try (Database db=open()) { assertTrue(db.read().isEmpty()); }
    }

    @ParameterizedTest @CsvSource({"64,false,61","64,false,64","64,false,0","64,true,0","1,true,1","1,true,0"})
    void transfer(int count,boolean single,int leftover) {
        Inventory src=mock(Inventory.class), dst=mock(Inventory.class);
        ItemStack original=mock(ItemStack.class), offer=mock(ItemStack.class), rest=mock(ItemStack.class);
        when(src.getItem(5)).thenReturn(original);
        when(original.getAmount()).thenReturn(count);
        when(original.clone()).thenReturn(offer,rest);
        HashMap<Integer,ItemStack> refused=new HashMap<>();
        if (leftover>0) { refused.put(0,offer); when(offer.getAmount()).thenReturn(leftover); }
        when(dst.addItem(offer)).thenReturn(refused);
        int sent=(single?1:count)-leftover;
        assertEquals(sent>0,InventoryHelper.move(src,5,dst,single));
        verify(offer).setAmount(single?1:count);
        if (sent==0) verify(src,never()).setItem(anyInt(),any());
        else if (sent==count) verify(src).setItem(5,null);
        else { verify(rest).setAmount(count-sent); verify(src).setItem(5,rest); }
    }

    @Test void noLoop() {
        Inventory box=mock(Inventory.class);
        assertFalse(InventoryHelper.move(box,0,box,true));
        verifyNoInteractions(box);
    }
}
