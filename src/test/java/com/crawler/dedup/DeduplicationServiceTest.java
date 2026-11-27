package com.crawler.dedup;
import com.crawler.util.UrlNormalizer;import org.junit.jupiter.api.Test;import java.util.concurrent.*;import java.util.List;import static org.junit.jupiter.api.Assertions.*;
class DeduplicationServiceTest {
 @Test void reservesOnlyOnce(){var d=new DeduplicationService(1000,.01);var u=UrlNormalizer.normalize("https://example.com");assertTrue(d.reserve(u));assertFalse(d.reserve(u));assertEquals(1,d.uniqueCount());assertEquals(1,d.duplicateCount());}
 @Test void concurrentReservationAtomic()throws Exception{var d=new DeduplicationService(100,.01);var u=UrlNormalizer.normalize("https://example.com/x");var pool=Executors.newFixedThreadPool(8);try{var gate=new CountDownLatch(1);List<Future<Boolean>> f=new java.util.ArrayList<>();for(int i=0;i<40;i++)f.add(pool.submit(()->{gate.await();return d.reserve(u);}));gate.countDown();int n=0;for(var x:f)if(x.get())n++;assertEquals(1,n);}finally{pool.shutdownNow();}}
 @Test void bloomDoesNotDropUniqueUrls(){var d=new DeduplicationService(1,.5);assertTrue(d.reserve(UrlNormalizer.normalize("https://a.example")));assertTrue(d.reserve(UrlNormalizer.normalize("https://b.example")));}
}
