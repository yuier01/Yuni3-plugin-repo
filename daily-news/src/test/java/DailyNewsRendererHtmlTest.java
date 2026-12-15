import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DailyNewsRendererHtmlTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String TEMPLATE = readTemplate();

    private static String readTemplate() {
        try {
            return Files.readString(Path.of("src/main/resources/templates/daily-news.html"));
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static DailyNewsData data(String json) throws Exception {
        return MAPPER.readValue(json, DailyNewsData.class);
    }

    @Test
    void rendersDateNewsWeiyuAndHeadline() throws Exception {
        DailyNewsData data = data("""
                {"date":"2026-12-15","news":["1、第一条","2、第二条"],
                 "weiyu":"【微语】今日微语","head_title":"完成比完美更重要。"}
                """);

        String html = DailyNewsRenderer.buildHtml(TEMPLATE, data);

        assertTrue(html.contains("2026年12月15日"));
        assertTrue(html.contains("星期二"));
        assertTrue(html.contains("1、第一条"));
        assertTrue(html.contains("2、第二条"));
        assertTrue(html.contains("共 2 条"));
        assertTrue(html.contains("完成比完美更重要。"));
        assertTrue(html.contains(">今日微语<"));
        assertFalse(html.contains("【微语】今日微语"));
    }

    @Test
    void escapesApiTextAndOmitsEmptyOptionalBlocks() throws Exception {
        DailyNewsData data = data("""
                {"date":"2026-12-15","news":["<script>alert(1)</script>"],"weiyu":""}
                """);

        String html = DailyNewsRenderer.buildHtml(TEMPLATE, data);

        assertFalse(html.contains("<script>alert(1)</script>"));
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertFalse(html.contains("class=\"hero-headline\""));
        assertFalse(html.contains("class=\"quote-section\""));
    }

    @Test
    void rendersNewsFromDocumentedStringForm() throws Exception {
        DailyNewsData data = data("""
                {"date":"2026-12-15","news":"1、第一条\\n2、第二条\\n","weiyu":"今日微语"}
                """);

        String html = DailyNewsRenderer.buildHtml(TEMPLATE, data);

        assertTrue(html.contains("1、第一条"));
        assertTrue(html.contains("2、第二条"));
        assertTrue(html.contains("共 2 条"));
    }
}
