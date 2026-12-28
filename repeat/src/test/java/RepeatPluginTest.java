import com.yuier.yuni.core.bot.YuniBot;
import com.yuier.yuni.core.event.YuniMessageEvent;
import com.yuier.yuni.core.model.message.MessageChain;
import com.yuier.yuni.core.model.message.segment.ImageSegment;
import com.yuier.yuni.plugin.api.Reply;
import com.yuier.yuni.plugin.api.YuniContext;
import com.yuier.yuni.plugin.api.handler.MessageHandler;
import com.yuier.yuni.plugin.api.service.ConfigLoader;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RepeatPluginTest {

    private static final long GROUP = 10001L;
    private static final long OTHER_GROUP = 20002L;
    private static final long BOT_ID = 3557522925L;
    private static final long USER_ID = 2937818202L;
    private static final String HELLO = "早安";

    @Test
    void readsThresholdFromConfigAndRepeatsOncePerThresholdThenResets() throws Exception {
        Fixture fixture = install(3);
        MessageChain chain = chain(HELLO);
        YuniMessageEvent event = event(GROUP, USER_ID, BOT_ID, chain);

        fixture.handler.handle(event, fixture.reply);
        fixture.handler.handle(event, fixture.reply);
        verify(fixture.reply, never()).send();

        fixture.handler.handle(event, fixture.reply);
        verify(fixture.reply).text(HELLO);
        verify(fixture.reply, times(1)).send();

        // 缓存已重置：下一条相同消息从 1 开始计数，不会立即再次复读
        fixture.handler.handle(event, fixture.reply);
        fixture.handler.handle(event, fixture.reply);
        verify(fixture.reply, times(1)).send();

        fixture.handler.handle(event, fixture.reply);
        verify(fixture.reply, times(2)).send();
        verify(fixture.configLoader).load("repeat.json", RepeatConfig.class);
    }

    @Test
    void botMessagesAreFilteredAndDoNotBreakAnotherUsersStreak() throws Exception {
        Fixture fixture = install(3);
        MessageChain chain = chain(HELLO);
        YuniMessageEvent userEvent = event(GROUP, USER_ID, BOT_ID, chain);
        YuniMessageEvent selfByEventId = event(GROUP, BOT_ID, BOT_ID, chain);
        YuniMessageEvent selfByIdFallback = event(GROUP, BOT_ID, null, chain);
        YuniMessageEvent privateEvent = event(GROUP, USER_ID, BOT_ID, chain);
        privateEvent.setMessageType("private");

        assertTrue(fixture.predicate.test(userEvent));
        assertFalse(fixture.predicate.test(selfByEventId));
        assertFalse(fixture.predicate.test(selfByIdFallback));
        assertFalse(fixture.predicate.test(privateEvent));

        // 两位群友先后发送两条相同消息，期间上游回显的本机消息被谓词过滤
        fixture.handler.handle(userEvent, fixture.reply);
        fixture.handler.handle(userEvent, fixture.reply);
        // 若本机消息被当作普通消息，会打断这里的连续相同消息计数
        assertFalse(fixture.predicate.test(event(GROUP, BOT_ID, BOT_ID, chain)));
        fixture.handler.handle(userEvent, fixture.reply);

        verify(fixture.reply, times(1)).send();
    }

    @Test
    void emptyMessagesNeverTrigger() throws Exception {
        Fixture fixture = install(1);
        MessageChain empty = new MessageChain();

        fixture.handler.handle(event(GROUP, USER_ID, BOT_ID, empty), fixture.reply);

        verify(fixture.reply, never()).text(anyString());
        verify(fixture.reply, never()).send();
    }

    @Test
    void messagesWithoutTextNeverTrigger() throws Exception {
        Fixture fixture = install(1);
        MessageChain imageOnly = new MessageChain(new ImageSegment().setFile("a.png"));

        fixture.handler.handle(event(GROUP, USER_ID, BOT_ID, imageOnly), fixture.reply);

        verify(fixture.reply, never()).text(anyString());
        verify(fixture.reply, never()).send();
    }

    @Test
    void mixedMessageRepeatsOnlyItsText() throws Exception {
        Fixture fixture = install(2);
        MessageChain textOnly = chain(HELLO);
        MessageChain mixed = new MessageChain()
                .addTextSegment(HELLO)
                .addSegment(new ImageSegment().setFile("a.png"));

        fixture.handler.handle(event(GROUP, USER_ID, BOT_ID, textOnly), fixture.reply);
        fixture.handler.handle(event(GROUP, USER_ID, BOT_ID, mixed), fixture.reply);

        verify(fixture.reply).text(HELLO);
        verify(fixture.reply, times(1)).send();
    }

    @Test
    void concatenatesTextSegmentsForComparisonAndRepeating() throws Exception {
        Fixture fixture = install(2);
        MessageChain splitText = new MessageChain().addTextSegment("早").addTextSegment("安");
        YuniMessageEvent event = event(GROUP, USER_ID, BOT_ID, splitText);

        fixture.handler.handle(event, fixture.reply);
        verify(fixture.reply, never()).send();
        fixture.handler.handle(event, fixture.reply);

        verify(fixture.reply).text(HELLO);
        verify(fixture.reply, times(1)).send();
    }

    @Test
    void thresholdIsPerGroup() throws Exception {
        Fixture fixture = install(2);
        MessageChain chain = chain(HELLO);
        YuniMessageEvent inFirstGroup = event(GROUP, USER_ID, BOT_ID, chain);
        YuniMessageEvent inSecondGroup = event(OTHER_GROUP, USER_ID, BOT_ID, chain);

        fixture.handler.handle(inFirstGroup, fixture.reply);
        fixture.handler.handle(inSecondGroup, fixture.reply);
        verify(fixture.reply, never()).send();

        fixture.handler.handle(inFirstGroup, fixture.reply);
        verify(fixture.reply, times(1)).send();
        fixture.handler.handle(inSecondGroup, fixture.reply);
        verify(fixture.reply, times(2)).send();
    }

    @Test
    void rejectsNonPositiveThresholdBeforeRegisteringHandler() {
        YuniContext ctx = mock(YuniContext.class);
        ConfigLoader configLoader = mock(ConfigLoader.class);
        when(ctx.getConfigLoader()).thenReturn(configLoader);
        RepeatConfig config = new RepeatConfig();
        config.setThreshold(0);
        when(configLoader.load("repeat.json", RepeatConfig.class)).thenReturn(config);

        assertThrows(IllegalArgumentException.class, () -> new Repeat().apply(ctx));
        verify(ctx, never()).onMessage(any(), any());
    }

    @Test
    void rejectsMissingThreshold() {
        RepeatConfig config = new RepeatConfig();
        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class, config::requireValidThreshold);
        assertTrue(error.getMessage().contains("threshold"));

        config.setThreshold(3);
        assertEquals(3, config.requireValidThreshold());
    }

    @SuppressWarnings("unchecked")
    private static Fixture install(int threshold) {
        YuniContext ctx = mock(YuniContext.class);
        ConfigLoader configLoader = mock(ConfigLoader.class);
        YuniBot bot = mock(YuniBot.class);
        RepeatConfig config = new RepeatConfig();
        config.setThreshold(threshold);
        when(ctx.getConfigLoader()).thenReturn(configLoader);
        when(configLoader.load("repeat.json", RepeatConfig.class)).thenReturn(config);
        when(ctx.getBot()).thenReturn(bot);
        when(bot.getBotId()).thenReturn(String.valueOf(BOT_ID));
        when(ctx.state(RepeatCache.class)).thenReturn(new RepeatCache());

        new Repeat().apply(ctx);

        ArgumentCaptor<Predicate<YuniMessageEvent>> predicateCaptor =
                ArgumentCaptor.forClass(Predicate.class);
        ArgumentCaptor<MessageHandler> handlerCaptor = ArgumentCaptor.forClass(MessageHandler.class);
        verify(ctx).onMessage(predicateCaptor.capture(), handlerCaptor.capture());

        Reply reply = mock(Reply.class);
        when(reply.text(anyString())).thenReturn(reply);
        return new Fixture(configLoader, predicateCaptor.getValue(), handlerCaptor.getValue(), reply);
    }

    private static YuniMessageEvent event(long groupId, long userId, Long selfId,
                                          MessageChain chain) {
        YuniMessageEvent event = new YuniMessageEvent();
        event.setMessageType("group");
        event.setGroupId(groupId);
        event.setUserId(userId);
        event.setSelfId(selfId);
        event.setMessageChain(chain);
        return event;
    }

    private static MessageChain chain(String text) {
        return new MessageChain(text);
    }

    private record Fixture(ConfigLoader configLoader,
                           Predicate<YuniMessageEvent> predicate,
                           MessageHandler handler,
                           Reply reply) {
    }
}
