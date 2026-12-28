import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RepeatCacheTest {

    private static final long GROUP = 10001L;
    private static final int THRESHOLD = 3;

    @Test
    void triggersAtThresholdAndResetsCache() {
        RepeatCache cache = new RepeatCache();

        assertFalse(cache.record(GROUP, "same", THRESHOLD));
        assertFalse(cache.record(GROUP, "same", THRESHOLD));
        assertTrue(cache.record(GROUP, "same", THRESHOLD));

        // 触发时已重置：同样的消息需要再出现 threshold 次才会再次触发
        assertFalse(cache.record(GROUP, "same", THRESHOLD));
        assertFalse(cache.record(GROUP, "same", THRESHOLD));
        assertTrue(cache.record(GROUP, "same", THRESHOLD));
    }

    @Test
    void differentMessageRestartsCount() {
        RepeatCache cache = new RepeatCache();

        assertFalse(cache.record(GROUP, "A", THRESHOLD));
        assertFalse(cache.record(GROUP, "A", THRESHOLD));
        assertFalse(cache.record(GROUP, "B", THRESHOLD));
        assertFalse(cache.record(GROUP, "A", THRESHOLD));
        assertFalse(cache.record(GROUP, "A", THRESHOLD));
        assertTrue(cache.record(GROUP, "A", THRESHOLD));
    }

    @Test
    void keepsGroupsIndependent() {
        RepeatCache cache = new RepeatCache();
        long otherGroup = 20002L;

        assertFalse(cache.record(GROUP, "A", THRESHOLD));
        assertFalse(cache.record(GROUP, "A", THRESHOLD));
        assertFalse(cache.record(otherGroup, "A", THRESHOLD));
        assertFalse(cache.record(otherGroup, "A", THRESHOLD));

        assertTrue(cache.record(GROUP, "A", THRESHOLD));
        assertTrue(cache.record(otherGroup, "A", THRESHOLD));

        // 一个群触发并重置，不影响另一个群后续的计数
        assertFalse(cache.record(GROUP, "A", THRESHOLD));
        assertFalse(cache.record(otherGroup, "A", THRESHOLD));
        assertFalse(cache.record(GROUP, "A", THRESHOLD));
        assertFalse(cache.record(otherGroup, "A", THRESHOLD));
        assertTrue(cache.record(GROUP, "A", THRESHOLD));
        assertTrue(cache.record(otherGroup, "A", THRESHOLD));
    }

    @Test
    void concurrentMessagesTriggerExactlyOncePerFullBatch() throws Exception {
        RepeatCache cache = new RepeatCache();
        int threads = 8;
        int messagesPerThread = 30;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);

        try {
            List<Future<Integer>> results = new java.util.ArrayList<>();
            for (int i = 0; i < threads; i++) {
                results.add(executor.submit(() -> {
                    start.await();
                    int triggered = 0;
                    for (int j = 0; j < messagesPerThread; j++) {
                        if (cache.record(GROUP, "same", THRESHOLD)) {
                            triggered++;
                        }
                    }
                    return triggered;
                }));
            }
            start.countDown();

            int totalTriggered = 0;
            for (Future<Integer> result : results) {
                totalTriggered += result.get(10, TimeUnit.SECONDS);
            }
            assertEquals(threads * messagesPerThread / THRESHOLD, totalTriggered);
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }

        // 总条数刚好整除阈值，因此结束时缓存应已重置
        assertFalse(cache.record(GROUP, "same", THRESHOLD));
        assertFalse(cache.record(GROUP, "same", THRESHOLD));
        assertTrue(cache.record(GROUP, "same", THRESHOLD));
    }

    @Test
    void rejectsInvalidInput() {
        RepeatCache cache = new RepeatCache();

        assertThrows(IllegalArgumentException.class, () -> cache.record(GROUP, "same", 0));
        assertThrows(IllegalArgumentException.class, () -> cache.record(GROUP, "same", -1));
        assertThrows(IllegalArgumentException.class, () -> cache.record(GROUP, null, THRESHOLD));
    }

}
