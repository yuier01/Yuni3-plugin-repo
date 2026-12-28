import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 复读检测的群级缓存。
 *
 * <p>每个群单独保存 {@code lastMessage} 与 {@code sameMessageCount}。
 * 计数与重置在同一把群级锁内完成，发送动作则由调用方在锁外执行。</p>
 */
public final class RepeatCache {

    /** 群号 → 该群的连续相同消息缓存。 */
    private final ConcurrentMap<Long, GroupCache> groups = new ConcurrentHashMap<>();

    /**
     * 记录一条群消息，并判断是否触发复读。
     *
     * <p>达到阈值时同时清空该群的 {@code lastMessage} 与 {@code sameMessageCount}，
     * 因此触发后的下一条相同消息会从 1 重新计数。</p>
     *
     * @param groupId   群号
     * @param message   消息文本，调用方保证非空
     * @param threshold 触发阈值，必须大于 0
     * @return 达到阈值返回 {@code true}（缓存已重置），否则返回 {@code false}
     */
    public boolean record(long groupId, String message, int threshold) {
        if (message == null) {
            throw new IllegalArgumentException("消息不能为 null");
        }
        if (threshold < 1) {
            throw new IllegalArgumentException("复读阈值必须为正整数，当前为 " + threshold);
        }

        GroupCache group = groups.computeIfAbsent(groupId, ignored -> new GroupCache());
        synchronized (group) {
            if (message.equals(group.lastMessage)) {
                group.sameMessageCount++;
            } else {
                group.lastMessage = message;
                group.sameMessageCount = 1;
            }

            if (group.sameMessageCount >= threshold) {
                group.lastMessage = null;
                group.sameMessageCount = 0;
                return true;
            }
            return false;
        }
    }

    /**
     * 单个群的连续消息缓存，只在持有该对象的锁时读写。
     */
    private static final class GroupCache {

        /** 上一条消息的文本。 */
        private String lastMessage;

        /** 与 {@code lastMessage} 连续相同的消息数量。 */
        private int sameMessageCount;
    }
}
