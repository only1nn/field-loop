package io.github.only1nn.fieldloop.web;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;

/**
 * 描述：field-loop 演示应用入口；首参为 extract/eval 时走纯 Java CLI，不启动 Web 容器。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
@SpringBootApplication(exclude = DataSourceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class FieldLoopWebApplication {

    public static void main(String[] args) {
        if (args.length > 0 && ("extract".equals(args[0]) || "eval".equals(args[0]))) {
            int code = new io.github.only1nn.fieldloop.web.cli.CliRunner().run(args);
            System.exit(code);
        }
        SpringApplication.run(FieldLoopWebApplication.class, args);
    }
}
