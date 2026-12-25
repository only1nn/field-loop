package io.github.only1nn.fieldloop.web.extraction;

import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.client.okhttp.OpenAIOkHttpClientAsync;
import io.github.only1nn.fieldloop.core.spi.StructuredExtractor;
import io.github.only1nn.fieldloop.springai.SpringAiStructuredExtractor;
import io.github.only1nn.fieldloop.web.config.LiveModelProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;

/**
 * 描述：Web/CLI 共用的 live 抽取器构造；Web 走 application-local.yml/环境变量绑定，CLI 继续读取环境变量；凭据绝不打印或落库。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class WebExtractors {

    public static final String API_KEY_ENV = "FIELD_LOOP_LIVE_API_KEY";
    public static final String BASE_URL_ENV = "FIELD_LOOP_LIVE_BASE_URL";
    public static final String MODEL_ENV = "FIELD_LOOP_LIVE_MODEL";
    public static final String API_KEY_PROPERTY = "field-loop.live.api-key";
    private static final String DEFAULT_BASE_URL = LiveModelProperties.DEFAULT_BASE_URL;
    private static final String DEFAULT_MODEL = LiveModelProperties.DEFAULT_MODEL;
    private static final Logger log = LoggerFactory.getLogger(WebExtractors.class);

    private WebExtractors() {
    }

    /**
     * 描述：按环境变量构造 Spring AI OpenAI 兼容客户端（CLI 与向后兼容入口）。
     */
    public static StructuredExtractor liveFromEnv() {
        return live(System.getenv(API_KEY_ENV), System.getenv(BASE_URL_ENV), System.getenv(MODEL_ENV));
    }

    /**
     * 描述：按显式配置构造 Spring AI OpenAI 兼容客户端；缺少 Key 时抛出明确错误（不回显任何凭据），地址/模型为空时回退默认值。
     */
    public static StructuredExtractor live(String apiKey, String baseUrl, String model) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("live 模式未配置模型 API Key：请设置 " + API_KEY_PROPERTY
                    + "（application-local.yml）或环境变量 " + API_KEY_ENV
                    + "，已拒绝调用模型；离线演示请使用 replay 模式");
        }
        String actualBaseUrl = valueOrDefault(baseUrl, DEFAULT_BASE_URL);
        String actualModel = valueOrDefault(model, DEFAULT_MODEL);
        log.info("初始化 live 抽取器：baseUrl={}, model={}, apiKey=<已配置>", actualBaseUrl, actualModel);
        OpenAIClient openAiClient = OpenAIOkHttpClient.builder()
                .baseUrl(actualBaseUrl)
                .apiKey(apiKey.trim())
                .build();
        // Spring AI 2.1 的 OpenAiChatModel.build() 会同时准备同步/异步客户端；只传同步客户端时异步侧仍会按 options 建客户端并要求凭据。
        OpenAIOkHttpClientAsync.Builder asyncClientBuilder = OpenAIOkHttpClientAsync.builder()
                .baseUrl(actualBaseUrl)
                .apiKey(apiKey.trim());
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(actualModel)
                .temperature(0.0)
                .build();
        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .openAiClient(openAiClient)
                .openAiClientAsync(asyncClientBuilder.build())
                .options(options)
                .build();
        return new SpringAiStructuredExtractor(ChatClient.builder(chatModel).build());
    }

    private static String valueOrDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
