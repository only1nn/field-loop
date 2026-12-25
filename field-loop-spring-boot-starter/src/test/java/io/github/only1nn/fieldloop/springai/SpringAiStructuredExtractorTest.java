package io.github.only1nn.fieldloop.springai;

import io.github.only1nn.fieldloop.core.model.DocumentInput;
import io.github.only1nn.fieldloop.core.model.ExtractedField;
import io.github.only1nn.fieldloop.core.model.ExtractionOutput;
import io.github.only1nn.fieldloop.core.model.ExtractionRequest;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.FieldDefinition;
import io.github.only1nn.fieldloop.core.model.Issue;
import io.github.only1nn.fieldloop.core.model.RepairRequest;
import io.github.only1nn.fieldloop.core.model.Severity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.template.NoOpTemplateRenderer;
import org.springframework.ai.template.TemplateRenderer;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 描述：Spring AI 适配器单测：提示词构造、JSON 信封解析、自然数转换、定向修复过滤与错误输入。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
class SpringAiStructuredExtractorTest {

    private ChatClient chatClient;
    private ChatClient.ChatClientRequestSpec spec;
    private ChatClient.CallResponseSpec callSpec;
    private SpringAiStructuredExtractor extractor;

    @BeforeEach
    void setUp() {
        chatClient = mock(ChatClient.class);
        spec = mock(ChatClient.ChatClientRequestSpec.class);
        callSpec = mock(ChatClient.CallResponseSpec.class);
        when(chatClient.prompt()).thenReturn(spec);
        when(spec.system(anyString())).thenReturn(spec);
        when(spec.user(anyString())).thenReturn(spec);
        when(spec.templateRenderer(any(TemplateRenderer.class))).thenReturn(spec);
        when(spec.call()).thenReturn(callSpec);
        extractor = new SpringAiStructuredExtractor(chatClient);
    }

    private ExtractionSchema schema() {
        return new ExtractionSchema("bank", "1.0", "{}", List.of(
                FieldDefinition.string("bankName", true, "银行名称"),
                FieldDefinition.decimal("openingBalance", true, "期初余额", 2)));
    }

    private DocumentInput document() {
        return new DocumentInput("doc-1", "doc-1.txt", "text/plain", "招商银行 期初余额 1000.00");
    }

    private void respond(String content, String model) {
        ChatResponse response = ChatResponse.builder()
                .generations(List.of(new Generation(new AssistantMessage(content))))
                .metadata(ChatResponseMetadata.builder()
                        .model(model)
                        .usage(new DefaultUsage(120, 30, 150))
                        .build())
                .build();
        when(callSpec.chatResponse()).thenReturn(response);
    }

    @Test
    void extract_parsesEnvelopeAndMetadata() {
        respond("""
                ```json
                {"fields":{
                  "bankName":{"value":"招商银行","provenance":"招商银行","confidence":0.98},
                  "openingBalance":{"value":"1000.00","provenance":"1000.00","confidence":1}
                }}
                ```
                """, "deepseek-chat");

        ExtractionOutput output = extractor.extract(new ExtractionRequest(schema(), document()));

        assertThat(output.schemaId()).isEqualTo("bank");
        assertThat(output.schemaVersion()).isEqualTo("1.0");
        assertThat(output.extractor()).isEqualTo("spring-ai");
        assertThat(output.model()).isEqualTo("deepseek-chat");
        assertThat(output.usage().inputTokens()).isEqualTo(120);
        assertThat(output.usage().outputTokens()).isEqualTo(30);
        assertThat(output.usage().totalTokens()).isEqualTo(150);
        assertThat(output.latencyMs()).isGreaterThanOrEqualTo(0);
        assertThat(output.fields()).hasSize(2);
        ExtractedField bank = output.findField("bankName").orElseThrow();
        assertThat(bank.value()).isEqualTo("招商银行");
        assertThat(bank.provenance()).isEqualTo("招商银行");
        assertThat(bank.confidence()).isEqualTo(0.98);
        assertThat(output.findField("openingBalance").orElseThrow().value()).isEqualTo("1000.00");
        verify(spec).templateRenderer(any(NoOpTemplateRenderer.class));

        ArgumentCaptor<String> systemCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> userCaptor = ArgumentCaptor.forClass(String.class);
        verify(spec).system(systemCaptor.capture());
        verify(spec).user(userCaptor.capture());
        assertThat(systemCaptor.getValue()).contains("openingBalance", "openingBalance", "maxScale");
        assertThat(userCaptor.getValue()).contains("<<<DOCUMENT id=\"doc-1\">>>", "招商银行 期初余额 1000.00");
    }

    @Test
    void extract_acceptsBareValuesAndNaturalNumbers() {
        respond("""
                {"fields":{"bankName":"招商银行","openingBalance":1234.50}}
                """, "deepseek-chat");

        ExtractionOutput output = extractor.extract(new ExtractionRequest(schema(), document()));

        ExtractedField opening = output.findField("openingBalance").orElseThrow();
        assertThat((BigDecimal) opening.value()).isEqualByComparingTo("1234.50");
        assertThat(opening.provenance()).isEmpty();
        assertThat(opening.confidence()).isNull();
        assertThat(output.findField("bankName").orElseThrow().value()).isEqualTo("招商银行");
    }

    @Test
    void repair_sendsTargetsAndFiltersNonTargetFields() {
        respond("""
                {"fields":{
                  "bankName":{"value":"被改了但不该合并","provenance":"x","confidence":0.5},
                  "openingBalance":{"value":"1000.00","provenance":"1000.00","confidence":0.99}
                }}
                """, "deepseek-reasoner");
        Issue issue = new Issue("AMOUNT_MISMATCH", Severity.BLOCKING, "R1", List.of("openingBalance"),
                "金额不一致", new BigDecimal("1000.00"), new BigDecimal("999.00"));
        RepairRequest request = new RepairRequest(
                schema(), document(), List.of("openingBalance"),
                Map.of("openingBalance", "999.00", "bankName", "招商银行"), List.of(issue), 2);

        ExtractionOutput output = extractor.repair(request);

        assertThat(output.fields()).extracting(ExtractedField::path).containsExactly("openingBalance");
        assertThat(output.findField("openingBalance").orElseThrow().value()).isEqualTo("1000.00");
        assertThat(output.model()).isEqualTo("deepseek-reasoner");

        ArgumentCaptor<String> systemCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> userCaptor = ArgumentCaptor.forClass(String.class);
        verify(spec).system(systemCaptor.capture());
        verify(spec).user(userCaptor.capture());
        assertThat(systemCaptor.getValue()).contains("第 2 轮", "openingBalance");
        assertThat(userCaptor.getValue())
                .contains("openingBalance", "AMOUNT_MISMATCH", "金额不一致", "999.00", "<<<DOCUMENT");
    }

    @Test
    void extract_rejectsBlankOrMalformedOutput() {
        respond("   ", "deepseek-chat");
        assertThatThrownBy(() -> extractor.extract(new ExtractionRequest(schema(), document())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("模型返回为空");

        respond("这不是 JSON", "deepseek-chat");
        assertThatThrownBy(() -> extractor.extract(new ExtractionRequest(schema(), document())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("不是合法 JSON");

        respond("{bad json}", "deepseek-chat");
        assertThatThrownBy(() -> extractor.extract(new ExtractionRequest(schema(), document())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("不是合法 JSON");
    }

    @Test
    void extract_rejectsMissingFieldsObject() {
        respond("{\"bankName\":\"招商银行\"}", "deepseek-chat");
        assertThatThrownBy(() -> extractor.extract(new ExtractionRequest(schema(), document())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("缺少 fields 对象");
    }
}
