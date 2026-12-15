import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 每日早报插件配置，对应插件资源目录下的 {@code daily_news_config.json}。
 */
@Data
@NoArgsConstructor
public class DailyNewsConfig {

    /** 发送策略：blacklist（黑名单）或 whitelist（白名单）。 */
    private String strategy;

    /** 在 https://www.alapi.cn/dashboard/data/token 创建的 ALAPI Token。 */
    private String token;
}
