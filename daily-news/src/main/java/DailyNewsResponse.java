import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * ALAPI「每日早报」接口响应。
 *
 * <p>接口地址：{@code POST https://v3.alapi.cn/api/zaobao}；token 放在请求头 {@code token}，
 * 请求体传 {@code {"format":"json"}}。</p>
 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class DailyNewsResponse {

    /** 仅用于把成功响应里的 data 节点转成 {@link DailyNewsData}。 */
    private static final ObjectMapper DATA_MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);

    /** 业务状态码，成功为 200。 */
    private Integer code;

    /** 提示信息，成功为 success；旧版文档里也叫 msg。 */
    @JsonAlias("msg")
    private String message;

    /** 部分响应会带这个布尔字段，与 code=200 含义一致。 */
    private Boolean success;

    /** 平台请求 ID，接口失败时用于排查。 */
    @JsonProperty("request_id")
    private String requestId;

    /**
     * 早报数据。
     *
     * <p>失败响应里的 {@code data} 可能是字符串而非对象，所以先用 {@link JsonNode}
     * 接收，成功时再通过 {@link #data()} 转换，避免错误响应导致反序列化异常。</p>
     */
    @JsonProperty("data")
    private JsonNode rawData;

    /**
     * 本响应是否表示调用成功。
     *
     * @return 成功返回 {@code true}
     */
    public boolean isSuccessful() {
        if (Boolean.FALSE.equals(success)) {
            return false;
        }
        if (code != null) {
            return code == 200;
        }
        return Boolean.TRUE.equals(success);
    }

    /**
     * 取早报数据。
     *
     * @return 早报数据；响应不含对象形式的 data 时返回 {@code null}
     */
    public DailyNewsData data() {
        if (rawData == null || rawData.isNull() || !rawData.isObject()) {
            return null;
        }
        try {
            return DATA_MAPPER.treeToValue(rawData, DailyNewsData.class);
        } catch (Exception e) {
            return null;
        }
    }
}
