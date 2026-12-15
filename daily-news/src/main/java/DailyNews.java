import com.yuier.yuni.core.bot.BotGroupInfo;
import com.yuier.yuni.core.util.CronExpressionBuilder;
import com.yuier.yuni.plugin.api.ScopeQuery;
import com.yuier.yuni.plugin.api.YuniContext;
import com.yuier.yuni.plugin.api.YuniPlugin;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * 每日早报——每天 08:30 从 ALAPI 拉取当天的文字早报，渲染成图片后发到已启用本插件的群。
 *
 */
@Slf4j
public class DailyNews implements YuniPlugin {

    /** ALAPI 每日早报接口地址。 */
    private static final String API_ZAOBAO = "https://v3.alapi.cn/api/zaobao";

    /** 存放 strategy 与 ALAPI token 的统一配置文件（相对插件资源目录）。 */
    private static final String CONFIG_FILE = "daily_news_config.json";

    /** 接口请求超时。早报接口偶尔较慢，比框架默认的 5 秒放宽一些。 */
    private static final Duration API_TIMEOUT = Duration.ofSeconds(15);

    /** 日期格式，与接口返回的 {@code data.date} 对齐。 */
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");


    @Override
    public void apply(YuniContext ctx) {
        String cron = CronExpressionBuilder.create().dailyAt(8, 30).build();
        DailyNewsRenderer renderer = new DailyNewsRenderer(ctx);
        ctx.schedule(cron, () -> sendTodayNews(ctx, renderer));
    }

    /**
     * 抓取并广播当日早报。
     *
     * @param ctx      插件上下文
     * @param renderer 早报图片渲染器
     */
    private void sendTodayNews(YuniContext ctx, DailyNewsRenderer renderer) {
        String token = resolveToken(ctx);
        if (token == null) {
            return;
        }

        DailyNewsResponse response;
        try {
            response = ctx.getHttp()
                    .post(API_ZAOBAO)
                    .header("token", token)
                    .jsonBody(Map.of("format", "json"))
                    .timeout(API_TIMEOUT)
                    .execute(DailyNewsResponse.class);
        } catch (RuntimeException e) {
            // 外部接口失败不应打挂定时任务——下一轮（明天）再试
            log.warn("[每日早报] 接口调用失败: {}", e.getMessage());
            return;
        }
        if (response == null) {
            log.warn("[每日早报] 接口返回空响应");
            return;
        }
        if (!response.isSuccessful()) {
            log.warn("[每日早报] 接口返回失败, code={}, message={}, requestId={}",
                    response.getCode(), response.getMessage(), response.getRequestId());
            return;
        }
        DailyNewsData data = response.data();
        if (data == null) {
            log.warn("[每日早报] 接口未返回早报数据, requestId={}", response.getRequestId());
            return;
        }

        // 接口在当天日报尚未生成时会返回前一天的内容，此时不发送
        String today = LocalDate.now().format(DATE_FORMAT);
        if (!today.equals(data.getDate())) {
            log.info("[每日早报] 接口响应日期为 {}, 非本日日报，不发送", data.getDate());
            return;
        }
        if (data.newsList().isEmpty()) {
            log.warn("[每日早报] 接口未返回新闻内容, date={}", data.getDate());
            return;
        }

        String image = renderer.render(data);
        if (image == null) {
            log.warn("[每日早报] 渲染早报图片失败，本轮不发送");
            return;
        }

        List<BotGroupInfo> groups = ctx.getBot().getGroupList().orElse(List.of());
        ScopeQuery scope = ctx.getScope();
        int sent = 0;
        for (BotGroupInfo group : groups) {
            long groupId = group.getGroupId();
            if (!scope.isEnabledIn(groupId)) {
                continue;
            }
            try {
                ctx.getSender().group(groupId).image(image).send();
                sent++;
            } catch (RuntimeException e) {
                // 单个群发送失败不应影响其他群
                log.warn("[每日早报] 向群 {} 发送早报失败: {}", groupId, e.getMessage());
            }
        }
        log.info("[每日早报] 已向 {} 个群发送 {}", sent, today);
    }

    /**
     * 解析 ALAPI token：优先读取插件目录下的配置文件，其次读取环境变量 {@code ALAPI_TOKEN}。
     *
     * @param ctx 插件上下文
     * @return token；未配置时返回 {@code null}
     */
    private String resolveToken(YuniContext ctx) {
        try {
            DailyNewsConfig config = ctx.getConfigLoader().load(CONFIG_FILE, DailyNewsConfig.class);
            if (config != null && config.getToken() != null && !config.getToken().isBlank()) {
                return config.getToken().trim();
            }
        } catch (RuntimeException e) {
            log.warn("[每日早报] 读取 {} 失败: {}", CONFIG_FILE, e.getMessage());
        }
        String envToken = System.getenv("ALAPI_TOKEN");
        if (envToken != null && !envToken.isBlank()) {
            return envToken.trim();
        }
        log.warn("[每日早报] 未配置 ALAPI token：请在插件目录的 {} 中配置，或设置环境变量 ALAPI_TOKEN",
                CONFIG_FILE);
        return null;
    }
}
