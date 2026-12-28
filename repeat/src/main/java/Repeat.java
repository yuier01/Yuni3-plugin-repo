import com.yuier.yuni.core.event.YuniMessageEvent;
import com.yuier.yuni.core.model.message.MessageChain;
import com.yuier.yuni.core.model.message.MessageSegment;
import com.yuier.yuni.core.model.message.segment.TextSegment;
import com.yuier.yuni.plugin.api.PluginDeclaration;
import com.yuier.yuni.plugin.api.YuniContext;
import com.yuier.yuni.plugin.api.YuniPlugin;

/**
 * 群复读机：同一群连续出现相同文本消息并达到阈值时，复读该消息并重置计数。
 *
 * <p>阈值来自插件资源目录下的 {@code repeat.json}。按消息中的文本内容比较，
 * 触发后发送一条相同文本的群消息；不含文本的消息不参与检测。机器人自身发送的
 * 消息不会进入缓存，既不会增加计数，也不会打断其他群友的连续消息。</p>
 */
public final class Repeat implements YuniPlugin {

    /** 复读阈值配置文件（位于插件资源目录）。 */
    static final String CONFIG_FILE = "repeat.json";

    @Override
    public PluginDeclaration getDeclaration() {
        return PluginDeclaration.of("Repeat").build();
    }

    @Override
    public void apply(YuniContext ctx) {
        RepeatConfig config = ctx.getConfigLoader().load(CONFIG_FILE, RepeatConfig.class);
        int threshold = config.requireValidThreshold();
        RepeatCache cache = ctx.state(RepeatCache.class);
        String botId = ctx.getBot().getBotId();

        ctx.onMessage(
                // 只检测群内其他账号发送的消息；机器人自身消息不参与计数和重置
                event -> isCandidate(event, botId),
                (event, reply) -> {
                    String message = extractRepeatText(event.getChain());
                    if (message == null) {
                        // 空消息、没有文本段的消息或空白文本不参与复读
                        return;
                    }
                    if (cache.record(event.getGroupId(), message, threshold)) {
                        // record 已原子地重置该群缓存，再进行网络发送，避免阻塞其他消息
                        reply.text(message).send();
                    }
                });
    }

    /**
     * 提取可复读的文本。
     *
     * <p>拼接全部文本段并忽略图片、@、回复等非文本段；复读时只发送文本内容。
     * 没有任何文本（或只有空白文本）的消息不参与检测。</p>
     *
     * @param chain 消息链
     * @return 拼接后的原始文本；不符合条件时返回 {@code null}
     */
    static String extractRepeatText(MessageChain chain) {
        if (chain == null || chain.getContent() == null || chain.getContent().isEmpty()) {
            return null;
        }

        StringBuilder message = new StringBuilder();
        for (MessageSegment segment : chain.getContent()) {
            if (segment instanceof TextSegment textSegment) {
                String text = textSegment.getText();
                if (text != null) {
                    message.append(text);
                }
            }
        }
        return message.length() == 0 || message.toString().isBlank() ? null : message.toString();
    }

    /**
     * 判断消息是否应进入复读检测。
     *
     * <p>除群消息外，还会分别用事件携带的 {@code selfId} 和机器人当前账号
     * 过滤本机发送的消息，避免上游把自发消息回显为普通消息事件时误触发复读。</p>
     */
    static boolean isCandidate(YuniMessageEvent event, String botId) {
        if (event == null || !Boolean.TRUE.equals(event.isGroup()) || event.getGroupId() == null) {
            return false;
        }
        Long userId = event.getUserId();
        if (userId == null) {
            return false;
        }
        if (userId.equals(event.getSelfId())) {
            return false;
        }
        return botId == null || !botId.equals(String.valueOf(userId));
    }
}
