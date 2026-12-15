import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DailyNewsResponseTest {

    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);

    @Test
    void parsesTypicalArrayNewsResponse() throws Exception {
        String json = """
                {"request_id":"req-1","success":true,"message":"success","code":200,
                 "data":{"date":"2026-12-15","news":["1、第一条","2、第二条"],
                         "weiyu":"【微语】今日微语","head_title":"完成比完美更重要。",
                         "image":"https://example.com/poster.png","head_image":"",
                         "audio":"https://example.com/audio.mp3"},
                 "time":1797326904,"usage":0}
                """;

        DailyNewsResponse response = mapper.readValue(json, DailyNewsResponse.class);

        assertTrue(response.isSuccessful());
        assertEquals("req-1", response.getRequestId());
        assertEquals("success", response.getMessage());
        DailyNewsData data = response.data();
        assertEquals("2026-12-15", data.getDate());
        assertEquals(List.of("1、第一条", "2、第二条"), data.newsList());
        assertEquals("【微语】今日微语", data.getWeiyu());
        assertEquals("完成比完美更重要。", data.getHeadTitle());
    }

    @Test
    void acceptsStringNewsAndSplitsLines() throws Exception {
        String json = """
                {"code":200,"msg":"success",
                 "data":{"date":"2026-12-15","news":"1、第一条\\n2、第二条\\n","weiyu":""}}
                """;

        DailyNewsResponse response = mapper.readValue(json, DailyNewsResponse.class);

        assertTrue(response.isSuccessful());
        assertEquals("success", response.getMessage());
        assertEquals(List.of("1、第一条", "2、第二条"), response.data().newsList());
    }

    @Test
    void keepsSingleStringNewsAsOneItem() throws Exception {
        String json = """
                {"code":200,"data":{"date":"2026-12-15","news":" 只有一条新闻 "}}
                """;

        DailyNewsResponse response = mapper.readValue(json, DailyNewsResponse.class);

        assertEquals(List.of("只有一条新闻"), response.data().newsList());
    }

    @Test
    void parsesFailureResponseWhoseDataIsText() throws Exception {
        String json = """
                {"code":400,"msg":"token 无效","success":false,"data":"","request_id":"req-2"}
                """;

        DailyNewsResponse response = mapper.readValue(json, DailyNewsResponse.class);

        assertFalse(response.isSuccessful());
        assertEquals("token 无效", response.getMessage());
        assertEquals("req-2", response.getRequestId());
        assertNull(response.data());
    }

    @Test
    void treatsMissingSuccessFieldWithCode200AsSuccess() throws Exception {
        String json = """
                {"code":200,"msg":"success","data":{"date":"2026-12-15","news":[]}}
                """;

        DailyNewsResponse response = mapper.readValue(json, DailyNewsResponse.class);

        assertTrue(response.isSuccessful());
        assertTrue(response.data().newsList().isEmpty());
    }
}
