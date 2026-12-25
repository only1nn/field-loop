package io.github.only1nn.fieldloop.web.bank;

import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.FieldDefinition;

import java.util.List;

/**
 * 描述：银行对账单演示 Schema：账户信息、期间、期初期末余额与有符号交易明细。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class BankStatementSchema {

    public static final String SCHEMA_ID = "bank-statement";
    public static final String SCHEMA_VERSION = "1.0";

    private static final String JSON_SCHEMA = """
            {
              "type": "object",
              "additionalProperties": false,
              "properties": {
                "bankName": {"type": "string", "description": "开户银行名称"},
                "accountName": {"type": "string", "description": "户名"},
                "accountNumber": {"type": "string", "description": "账号"},
                "currency": {"type": "string", "enum": ["CNY", "USD", "EUR"], "description": "币种代码"},
                "periodStart": {"type": "string", "format": "date", "description": "对账期间开始日期"},
                "periodEnd": {"type": "string", "format": "date", "description": "对账期间结束日期"},
                "openingBalance": {"type": "number", "description": "期初余额"},
                "closingBalance": {"type": "number", "description": "期末余额"},
                "transactions": {
                  "type": "array",
                  "description": "按发生顺序排列的交易明细；收入为正、支出为负",
                  "items": {
                    "type": "object",
                    "properties": {
                      "date": {"type": "string", "format": "date"},
                      "description": {"type": "string"},
                      "amount": {"type": "number", "description": "有符号金额：收入正数、支出负数"},
                      "balance": {"type": "number", "description": "本笔交易后的账户余额"}
                    },
                    "required": ["date", "description", "amount", "balance"]
                  }
                }
              },
              "required": ["bankName", "accountName", "accountNumber", "currency", "periodStart", "periodEnd",
                "openingBalance", "closingBalance", "transactions"]
            }
            """;

    private final ExtractionSchema schema;

    public BankStatementSchema() {
        List<FieldDefinition> itemFields = List.of(
                FieldDefinition.date("date", true, "交易日期"),
                FieldDefinition.string("description", true, "交易摘要"),
                FieldDefinition.decimal("amount", true, "有符号交易金额：收入为正、支出为负", 2),
                FieldDefinition.decimal("balance", true, "本笔交易后的账户余额", 2));
        this.schema = new ExtractionSchema(SCHEMA_ID, SCHEMA_VERSION, JSON_SCHEMA, List.of(
                FieldDefinition.string("bankName", true, "开户银行名称"),
                FieldDefinition.string("accountName", true, "户名"),
                FieldDefinition.string("accountNumber", true, "账号"),
                FieldDefinition.enumString("currency", true, "币种代码", List.of("CNY", "USD", "EUR")),
                FieldDefinition.date("periodStart", true, "对账期间开始日期"),
                FieldDefinition.date("periodEnd", true, "对账期间结束日期"),
                FieldDefinition.decimal("openingBalance", true, "期初余额", 2),
                FieldDefinition.decimal("closingBalance", true, "期末余额", 2),
                FieldDefinition.list("transactions", true, "按发生顺序排列的交易明细；收入为正、支出为负", itemFields)));
    }

    public ExtractionSchema schema() {
        return schema;
    }
}
