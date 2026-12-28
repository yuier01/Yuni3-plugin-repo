/**
 * 复读插件的配置模型。
 *
 * <p>对应插件资源目录中的 {@code repeat.json}。配置在插件加载时读取，
 * 修改后重载插件即可生效。</p>
 */
public final class RepeatConfig {

    /** 同一群连续收到多少条相同消息后触发复读。 */
    private Integer threshold;

    public Integer getThreshold() {
        return threshold;
    }

    public void setThreshold(Integer threshold) {
        this.threshold = threshold;
    }

    /**
     * 校验并返回复读阈值。
     *
     * @return 大于 0 的阈值
     * @throws IllegalArgumentException 未配置阈值或阈值不是正整数
     */
    public int requireValidThreshold() {
        if (threshold == null) {
            throw new IllegalArgumentException("复读阈值未配置：请在 repeat.json 中设置 threshold");
        }
        if (threshold < 1) {
            throw new IllegalArgumentException("复读阈值必须为正整数，当前为 " + threshold);
        }
        return threshold;
    }
}
