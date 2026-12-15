import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * ALAPI「每日早报」的 {@code data} 字段。
 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class DailyNewsData {

    /** 早报日期，格式 yyyy-MM-dd。 */
    private String date;

    /**
     * 新闻列表。
     *
     * <p>OpenAPI 把字段标注为 string，但实际接口当前返回 string[]，两种形态都兼容。
     * 使用 {@link JsonNode} 接收，再由 {@link #newsList()} 统一转成列表。</p>
     */
    private JsonNode news;

    /** 每日微语。 */
    private String weiyu;

    /** 今日签语（接口实际返回的可选字段）。 */
    @JsonProperty("head_title")
    private String headTitle;

    /**
     * 把 {@link #news} 规整为文本列表。
     *
     * <p>数组形式直接逐个取文本；字符串形式按行拆分（文档只保证它是 string）。
     * 空白项会被过滤。</p>
     *
     * @return 新闻文本列表，不会为 {@code null}
     */
    public List<String> newsList() {
        List<String> items = new ArrayList<>();
        if (news == null || news.isNull() || news.isMissingNode()) {
            return items;
        }
        if (news.isArray()) {
            for (JsonNode item : news) {
                if (item != null && !item.isNull()) {
                    addIfNotBlank(items, item.asText());
                }
            }
            return items;
        }
        String text = news.asText();
        if (text == null || text.isBlank()) {
            return items;
        }
        for (String line : text.split("\\R")) {
            addIfNotBlank(items, line);
        }
        if (items.isEmpty()) {
            addIfNotBlank(items, text);
        }
        return items;
    }

    private static void addIfNotBlank(List<String> target, String value) {
        if (value != null && !value.isBlank()) {
            target.add(value.strip());
        }
    }
}
