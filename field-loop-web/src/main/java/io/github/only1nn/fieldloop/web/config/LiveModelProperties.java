package io.github.only1nn.fieldloop.web.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 描述：Web 真实模型配置绑定（field-loop.live.*）；Key 只来自环境变量或未跟踪本地配置，不打印、不入库。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
@ConfigurationProperties(prefix = "field-loop.live")
public class LiveModelProperties {

    public static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";
    public static final String DEFAULT_MODEL = "gpt-4o-mini";

    /**
     * 描述：模型服务 API Key（必填才能调用 live；默认空）。
     */
    private String apiKey = "";

    /**
     * 描述：OpenAI 兼容 API 地址（含 /v1）。
     */
    private String baseUrl = DEFAULT_BASE_URL;

    /**
     * 描述：模型名称。
     */
    private String model = DEFAULT_MODEL;

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }
}
