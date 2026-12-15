import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.yuier.yuni.plugin.api.YuniContext;
import lombok.extern.slf4j.Slf4j;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.templateresolver.StringTemplateResolver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * 把 ALAPI 返回的文字早报渲染为图片。
 *
 * <p>流程与 {@code plugin-manage} 一致：读取插件资源目录中的 Thymeleaf 模板 →
 * 生成 HTML → 用 Playwright 无头 Chromium 截取 {@code #daily-news-card} 元素 →
 * 输出 {@code base64://...} 形式的图片引用。</p>
 */
@Slf4j
public class DailyNewsRenderer {

    /** 早报 HTML 模板，相对插件资源目录。 */
    private static final String TEMPLATE_FILE = "templates/daily-news.html";

    /** 截屏目标的元素 ID。 */
    private static final String SCREENSHOT_ELEMENT_ID = "daily-news-card";

    /** 展示用日期格式。 */
    private static final DateTimeFormatter DATE_DISPLAY_FORMAT =
            DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.SIMPLIFIED_CHINESE);

    /** 微语前缀，展示时会去掉它并换成模板里的固定标题。 */
    private static final String WEIYU_PREFIX = "【微语】";

    /** 插件上下文，用于读取模板资源。 */
    private final YuniContext ctx;

    /**
     * 构造渲染器。
     *
     * @param ctx 插件上下文
     */
    public DailyNewsRenderer(YuniContext ctx) {
        this.ctx = ctx;
    }

    /**
     * 把早报数据渲染为图片引用。
     *
     * @param data 接口返回的早报数据
     * @return 形如 {@code base64://...} 的图片引用；失败时返回 {@code null}
     */
    public String render(DailyNewsData data) {
        try {
            String template = ctx.getConfigLoader().loadText(TEMPLATE_FILE);
            String html = buildHtml(template, data);
            String base64 = screenshotToBase64(html);
            return base64 == null ? null : "base64://" + base64;
        } catch (RuntimeException e) {
            log.error("[每日早报] 渲染早报图片失败", e);
            return null;
        }
    }

    /**
     * 用模板和早报数据生成完整 HTML。
     *
     * @param template Thymeleaf 模板字符串
     * @param data     早报数据
     * @return 渲染后的 HTML
     */
    static String buildHtml(String template, DailyNewsData data) {
        Context context = new Context(Locale.SIMPLIFIED_CHINESE);
        context.setVariable("date", formatDate(data.getDate()));
        context.setVariable("news", data.newsList());
        context.setVariable("weiyu", stripWeiyuPrefix(data.getWeiyu()));
        context.setVariable("headTitle", data.getHeadTitle() == null ? "" : data.getHeadTitle().strip());
        TemplateEngine engine = new TemplateEngine();
        engine.setTemplateResolver(new StringTemplateResolver());
        return engine.process(template, context);
    }

    /**
     * 把接口日期格式化为中文展示格式；解析失败时原样返回。
     *
     * @param date yyyy-MM-dd 日期
     * @return 展示用日期
     */
    private static String formatDate(String date) {
        if (date == null || date.isBlank()) {
            return "";
        }
        String trimmed = date.strip();
        try {
            return LocalDate.parse(trimmed).format(DATE_DISPLAY_FORMAT);
        } catch (DateTimeParseException e) {
            return trimmed;
        }
    }

    /**
     * 去掉接口微语文本里的 {@code 【微语】} 前缀。
     *
     * @param weiyu 接口返回的微语
     * @return 去掉前缀后的微语；为空时返回空串
     */
    private static String stripWeiyuPrefix(String weiyu) {
        if (weiyu == null || weiyu.isBlank()) {
            return "";
        }
        String trimmed = weiyu.strip();
        if (trimmed.startsWith(WEIYU_PREFIX)) {
            return trimmed.substring(WEIYU_PREFIX.length()).strip();
        }
        return trimmed;
    }

    /**
     * 用无头浏览器把 HTML 截屏为 Base64 PNG。
     *
     * @param html HTML 字符串
     * @return Base64 图片数据；失败时返回 {@code null}
     */
    static String screenshotToBase64(String html) {
        try (Playwright playwright = Playwright.create()) {
            try (Browser browser = playwright.chromium().launch(browserLaunchOptions())) {
                Browser.NewContextOptions contextOptions = new Browser.NewContextOptions()
                        .setViewportSize(920, 1200)
                        .setDeviceScaleFactor(1.5)
                        .setLocale("zh-CN");
                try (BrowserContext browserContext = browser.newContext(contextOptions);
                     Page page = browserContext.newPage()) {
                    page.setDefaultTimeout(15000);
                    page.setContent(html);
                    // 等字体就绪，避免截图时中文还在回退字体
                    page.evaluate("() => document.fonts.ready.then(() => true)");
                    Locator element = page.locator("#" + SCREENSHOT_ELEMENT_ID);
                    element.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
                    byte[] bytes = element.screenshot();
                    return Base64.getEncoder().encodeToString(bytes);
                }
            }
        } catch (Exception e) {
            log.error("[每日早报] HTML 截屏失败", e);
            return null;
        }
    }

    /**
     * 浏览器启动参数。
     *
     * <p>生产镜像使用 Alpine 的系统 Chromium，并设置
     * {@code YUNI_CHROMIUM_EXECUTABLE_PATH}；容器内通常以 root 运行，
     * 因此显式关闭 Chromium sandbox。未配置时回退到 Playwright 自带的浏览器。</p>
     *
     * @return 启动参数
     */
    private static BrowserType.LaunchOptions browserLaunchOptions() {
        BrowserType.LaunchOptions options = new BrowserType.LaunchOptions().setHeadless(true);
        String[] candidates = {
                System.getenv("YUNI_CHROMIUM_EXECUTABLE_PATH"),
                "/usr/bin/chromium-browser",
                "/usr/bin/chromium"
        };
        for (String candidate : candidates) {
            if (candidate == null || candidate.isBlank()) {
                continue;
            }
            Path executable = Paths.get(candidate);
            if (Files.isExecutable(executable)) {
                options.setExecutablePath(executable);
                options.setArgs(List.of("--no-sandbox"));
                return options;
            }
        }
        return options;
    }
}
