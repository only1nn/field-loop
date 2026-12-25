package io.github.only1nn.fieldloop.web.persistence;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class SchemaContractTest {

    @Test
    void schemaSqlOnlyCreatesProjectTablesWithFPrefix() throws Exception {
        String sql;
        try (var input = new ClassPathResource("schema.sql").getInputStream()) {
            sql = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }

        List<String> tables = new ArrayList<>();
        Matcher matcher = Pattern.compile("(?i)CREATE\\s+TABLE\\s+IF\\s+NOT\\s+EXISTS\\s+([a-zA-Z0-9_]+)").matcher(sql);
        while (matcher.find()) {
            tables.add(matcher.group(1));
        }

        assertThat(tables).containsExactly("f_document", "f_extraction_run");
        assertThat(tables).allMatch(name -> name.startsWith("f_"));
        assertThat(Pattern.compile("(?i)\\b(n_[a-z_]+|credit_ease_bookkeeper)\\b").matcher(sql).find()).isFalse();
        assertThat(sql).doesNotContain("DROP TABLE", "TRUNCATE", "DELETE FROM");
    }
}
