package dev.orderflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:sales_api;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password="
})
@AutoConfigureMockMvc
class SalesApiTest {
    private static final String HEADER = "order_id,line_id,sku,quantity,unit_price,unit_cost,fee,currency,sold_on\n";
    private static final String ROW = "A1,1,MUG,3,19.95,10.00,1.05,USD,2026-06-01\n";
    private static final String BASE = "/api/sellers/{seller}";
    @Autowired MockMvc http;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;

    private ResultActions upload(String seller, String csv) throws Exception {
        return http.perform(post(BASE + "/imports", seller).contentType("text/csv").content(csv));
    }

    @Test void failureWritingTheReceiptRollsBackAllSalesAndAllowsReplay() throws Exception {
        String csv = HEADER + ROW + ROW.replace("A1", "A2");
        // Force the last SQL statement of the chunk to fail in this isolated test database.
        db.execute("ALTER TABLE import_receipt ADD CONSTRAINT simulate_failure CHECK (seller_id <> 'ROLLBACK')");
        try {
            upload("ROLLBACK", csv).andExpect(status().isInternalServerError());
            http.perform(get(BASE + "/report", "ROLLBACK")).andExpect(jsonPath("$.units").value(0));
            assertEquals(0, db.queryForObject(
                "SELECT COUNT(*) FROM import_receipt WHERE seller_id = 'ROLLBACK'", Integer.class));
        } finally {
            db.execute("ALTER TABLE import_receipt DROP CONSTRAINT simulate_failure");
        }
        upload("ROLLBACK", csv).andExpect(status().isCreated()).andExpect(jsonPath("$.inserted").value(2));
        http.perform(get(BASE + "/report", "ROLLBACK")).andExpect(jsonPath("$.units").value(6));
    }

    @Test void invalidUtf8RejectsTheFileBeforeAnyWrites() throws Exception {
        var bytes = (HEADER + ROW + "X").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        bytes[bytes.length - 1] = (byte) 0xff;
        http.perform(post(BASE + "/imports", "UTF8").contentType("text/csv").content(bytes))
            .andExpect(status().isBadRequest());
        http.perform(get(BASE + "/report", "UTF8")).andExpect(jsonPath("$.units").value(0));
    }

    @Test void replaysDoNotDoubleRevenueOrMultiplyLineFeesByQuantity() throws Exception {
        upload("REPLAY", HEADER + ROW + ROW)
            .andExpect(status().isCreated()).andExpect(jsonPath("$.inserted").value(1))
            .andExpect(jsonPath("$.duplicates").value(1));
        upload("REPLAY", HEADER + ROW).andExpect(status().isCreated())
            .andExpect(jsonPath("$.inserted").value(0)).andExpect(jsonPath("$.duplicates").value(1));
        http.perform(get(BASE + "/report", "REPLAY"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.grossCents").value(5985))
            .andExpect(jsonPath("$.profitCents").value(2880)).andExpect(jsonPath("$.units").value(3))
            .andExpect(jsonPath("$.products[0].feeCents").value(105))
            .andExpect(jsonPath("$.daily[0].profitCents").value(2880));
    }

    @Test void conflictsPreserveTheOriginalAndTheReportUsesPhysicalLineNumbers() throws Exception {
        String bad = ROW.replace("19.95", "99.95") + "missing,cells\n" + ROW.replace(",3,", ",0,");
        var response = upload("CHECK", HEADER + ROW + bad).andExpect(status().isCreated())
            .andExpect(jsonPath("$.inserted").value(1)).andExpect(jsonPath("$.rejected").value(3))
            .andExpect(jsonPath("$.issues[0].line").value(3))
            .andExpect(jsonPath("$.issues[0].code").value("KEY_CONFLICT"))
            .andExpect(jsonPath("$.issues[1].code").value("COLUMN_COUNT"))
            .andExpect(jsonPath("$.issues[2].code").value("QUANTITY"))
            .andReturn().getResponse().getContentAsString();
        String id = json.readTree(response).path("id").asText();
        http.perform(get(BASE + "/imports/{id}", "CHECK", id)).andExpect(status().isOk())
            .andExpect(content().json(response));
        http.perform(get(BASE + "/imports/{id}", "OTHER", id)).andExpect(status().isNotFound());
        http.perform(get(BASE + "/report", "CHECK")).andExpect(jsonPath("$.grossCents").value(5985));
    }

    @Test void acceptsBomCrLfAndQuotedFieldsWithoutCollapsingTwoLinesInTheSameOrder() throws Exception {
        String csv = "\uFEFF" + HEADER + ROW + ROW.replace("A1,1,MUG", "A1,2,\"MUG\"");
        upload("QUOTED", csv.replace("\n", "\r\n")).andExpect(status().isCreated())
            .andExpect(jsonPath("$.inserted").value(2));
    }

    @Test void sellerAndCurrencyAreSeparateBoundaries() throws Exception {
        String pesos = ROW.replace("USD", "MXN").replace("A1", "A2");
        upload("EAST", HEADER + ROW + pesos).andExpect(status().isCreated());
        upload("WEST", HEADER + ROW).andExpect(jsonPath("$.inserted").value(1));
        http.perform(get(BASE + "/report?currency=MXN", "WEST"))
            .andExpect(jsonPath("$.grossCents").value(0)).andExpect(jsonPath("$.products").isEmpty());
        http.perform(get(BASE + "/report?currency=USD", "EAST"))
            .andExpect(jsonPath("$.grossCents").value(5985));
        http.perform(get(BASE + "/report?currency=XXX", "EAST")).andExpect(status().isBadRequest());
        http.perform(get(BASE + "/report", "wrong case")).andExpect(status().isBadRequest());
    }

    @Test void keepsNegativeContributionAndOrdersDaysChronologically() throws Exception {
        String loss = "A2,1,LOSS,2,0.10,0.15,0.01,USD,2026-05-01\n";
        upload("LOSS", HEADER + ROW + loss).andExpect(status().isCreated());
        http.perform(get(BASE + "/report", "LOSS")).andExpect(jsonPath("$.profitCents").value(2869))
            .andExpect(jsonPath("$.daily[0].date").value("2026-05-01"))
            .andExpect(jsonPath("$.daily[0].profitCents").value(-11));
    }

    @ParameterizedTest
    @ValueSource(strings={"0.001","-0.01","NaN","1e2","", "999999999999.99"})
    void invalidPricesAreNotSilentlyRounded(String price) throws Exception {
        upload("BADPRICE", HEADER + ROW.replace("19.95", price))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.inserted").value(0))
            .andExpect(jsonPath("$.issues[0].code").value("MONEY"));
    }

    @Test void rejectsBadDatesAndTruncatedQuotedCellsWithoutLosingAdjacentRows() throws Exception {
        String csv = HEADER + ROW.replace("06-01","02-30") + "\"unterminated\n" + ROW;
        upload("BADROW", csv).andExpect(status().isCreated())
            .andExpect(jsonPath("$.issues[0].code").value("DATE"))
            .andExpect(jsonPath("$.issues[1].code").value("MALFORMED_CSV"))
            .andExpect(jsonPath("$.inserted").value(1));
    }

    @Test void refusesWrongHeadersEmptyFilesAndExcessiveInputsBeforeWriting() throws Exception {
        upload("LIMIT", "wrong\n" + ROW).andExpect(status().isBadRequest());
        upload("LIMIT", HEADER).andExpect(status().isBadRequest());
        upload("LIMIT", HEADER + ROW.repeat(1001)).andExpect(status().isPayloadTooLarge());
        upload("LIMIT", "x".repeat(1048577)).andExpect(status().isPayloadTooLarge());
        http.perform(get(BASE + "/report", "LIMIT")).andExpect(jsonPath("$.units").value(0));
    }
}
